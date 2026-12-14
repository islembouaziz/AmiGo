package gateway.moderation;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.eclipse.jetty.websocket.api.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import spark.Request;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.regex.Pattern;

/**
 * Phase 1 moderation service:
 * 1. Fast local text filter for dirty talk / abusive language (with obfuscation normalization).
 * 2. Escalating IP ban system: 5 min -> 10 min -> +5 min per repeat offense.
 */
public final class ModerationService {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModerationService.class);
    private static final Gson GSON = new Gson();
    private static final long ONE_MINUTE_MS = 60_000L;
    private static final String DEFAULT_HF_MODEL = "facebook/bart-large-mnli";
    private static final double HF_TOXIC_THRESHOLD = 0.60;
    private static final int HF_TIMEOUT_MS = 3500;

    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9\\s]");
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s+");
    private static final Pattern REPEATED_CHARS = Pattern.compile("(.)\\1+");

    private static final Set<String> SHORT_ABBREVIATIONS = new HashSet<String>(Arrays.asList(
            "fk", "fck", "fuk", "fuq", "sht", "btch", "bch", "cnt", "dck", "psy",
            "ntm", "fdp", "tg", "pd", "sex", "cum", "ass"
    ));

    private static final Set<String> COLLAPSED_ROOTS = new HashSet<String>(Arrays.asList(
            "fuk", "fuck", "shit", "bitch", "asshole", "dick", "cock", "pussy",
            "cunt", "whore", "slut", "nude", "horny", "porn", "sexy", "sexting",
            "putain", "pute", "salope", "connard", "encule", "nique", "bite", "chatte"
    ));

    private static final ConcurrentMap<String, BanRecord> IP_RECORDS = new ConcurrentHashMap<String, BanRecord>();

    private ModerationService() {}

    public static final class BanRecord {
        private int strikes;
        private long banUntilMs;

        public synchronized int recordOffense(long nowMs) {
            strikes++;
            int minutes = calculateBanMinutes(strikes);
            banUntilMs = nowMs + (minutes * ONE_MINUTE_MS);
            return minutes;
        }

        public synchronized long remainingBanSeconds(long nowMs) {
            if (banUntilMs <= nowMs) {
                return 0L;
            }
            return (banUntilMs - nowMs + 999L) / 1000L;
        }

        public synchronized int getStrikes() {
            return strikes;
        }
    }

    /**
     * Escalation rule:
     * 1st offense -> 5 min
     * 2nd offense -> 10 min
     * 3rd+ offense -> 10 + 5 * (strikes - 2) min (15, 20, 25...)
     */
    public static int calculateBanMinutes(int strikes) {
        if (strikes <= 1) return 5;
        if (strikes == 2) return 10;
        return 10 + 5 * (strikes - 2);
    }

    /**
     * Checks if the message is dirty or abusive using:
     * 1. Fast similarity/obfuscation check (e.g. "fk", "fck", "fuuuuuuuuuuuuck").
     * 2. Hugging Face zero-shot LLM classification for sexual/dirty talk & harassment.
     */
    public static boolean isDirtyOrAbusive(String text) {
        if (text == null || text.trim().isEmpty()) {
            return false;
        }
        if (hasSimilarProfanity(text)) {
            return true;
        }
        return checkHuggingFace(text);
    }

    private static boolean hasSimilarProfanity(String input) {
        String s = input.toLowerCase(Locale.ROOT)
                .replace('@', 'a')
                .replace('4', 'a')
                .replace('3', 'e')
                .replace('1', 'i')
                .replace('!', 'i')
                .replace('0', 'o')
                .replace('$', 's')
                .replace('5', 's')
                .replace('7', 't')
                .replace('*', ' ');
        s = NON_ALNUM.matcher(s).replaceAll(" ");
        s = MULTI_SPACE.matcher(s).replaceAll(" ").trim();
        if (s.isEmpty()) return false;

        for (String token : s.split("\\s+")) {
            String squeezed = REPEATED_CHARS.matcher(token).replaceAll("$1");
            if (SHORT_ABBREVIATIONS.contains(squeezed) || COLLAPSED_ROOTS.contains(squeezed)) {
                return true;
            }
            for (String root : COLLAPSED_ROOTS) {
                String rootSqueezed = REPEATED_CHARS.matcher(root).replaceAll("$1");
                if (squeezed.contains(rootSqueezed)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean checkHuggingFace(String text) {
        String token = System.getenv("HF_API_TOKEN");
        if (token == null || token.trim().isEmpty()) {
            LOGGER.warn("HF_API_TOKEN is not set; LLM moderation is disabled.");
            return false;
        }
        String model = System.getenv("HF_MODERATION_MODEL");
        if (model == null || model.trim().isEmpty()) {
            model = DEFAULT_HF_MODEL;
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL("https://router.huggingface.co/hf-inference/models/" + model.trim());
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(HF_TIMEOUT_MS);
            conn.setReadTimeout(HF_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Authorization", "Bearer " + token.trim());
            conn.setRequestProperty("Content-Type", "application/json");

            java.util.Map<String, Object> payload = new java.util.HashMap<String, Object>();
            payload.put("inputs", text);
            payload.put("parameters", java.util.Collections.singletonMap(
                    "candidate_labels",
                    Arrays.asList("sexual or dirty talk", "harassment or insult", "normal friendly conversation")
            ));
            String body = GSON.toJson(payload);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }

            if (conn.getResponseCode() != 200) {
                LOGGER.warn("Hugging Face API returned status {}", conn.getResponseCode());
                return false;
            }

            StringBuilder response = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    response.append(line);
                }
            }

            JsonElement parsed = JsonParser.parseString(response.toString());
            if (!parsed.isJsonObject()) return false;
            JsonObject obj = parsed.getAsJsonObject();
            if (!obj.has("labels") || !obj.has("scores")) return false;
            JsonArray labels = obj.getAsJsonArray("labels");
            JsonArray scores = obj.getAsJsonArray("scores");
            for (int i = 0; i < labels.size() && i < scores.size(); i++) {
                String label = labels.get(i).getAsString().toLowerCase(Locale.ROOT);
                double score = scores.get(i).getAsDouble();
                if ((label.contains("sexual") || label.contains("harassment")) && score >= HF_TOXIC_THRESHOLD) {
                    return true;
                }
            }
        } catch (Exception e) {
            LOGGER.debug("Hugging Face moderation check skipped/failed: {}", e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
        return false;
    }

    /**
     * Records an offense for the given IP and returns the ban duration in minutes.
     */
    public static int recordOffense(String ip) {
        if (ip == null || ip.isEmpty()) {
            return 5;
        }
        BanRecord record = IP_RECORDS.computeIfAbsent(ip, k -> new BanRecord());
        return record.recordOffense(System.currentTimeMillis());
    }

    /**
     * Returns remaining ban time in seconds, or 0 if not currently banned.
     */
    public static long getRemainingBanSeconds(String ip) {
        if (ip == null || ip.isEmpty()) {
            return 0L;
        }
        BanRecord record = IP_RECORDS.get(ip);
        if (record == null) {
            return 0L;
        }
        return record.remainingBanSeconds(System.currentTimeMillis());
    }

    public static boolean isBanned(String ip) {
        return getRemainingBanSeconds(ip) > 0L;
    }

    public static String extractIp(Request req) {
        if (req == null) return "";
        String forwarded = req.headers("X-Forwarded-For");
        if (forwarded != null && !forwarded.trim().isEmpty()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = req.headers("X-Real-IP");
        if (realIp != null && !realIp.trim().isEmpty()) {
            return realIp.trim();
        }
        return req.ip() != null ? req.ip() : "";
    }

    public static String extractIp(Session socket) {
        if (socket == null) return "";
        try {
            String forwarded = socket.getUpgradeRequest().getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.trim().isEmpty()) {
                return forwarded.split(",")[0].trim();
            }
            String realIp = socket.getUpgradeRequest().getHeader("X-Real-IP");
            if (realIp != null && !realIp.trim().isEmpty()) {
                return realIp.trim();
            }
            InetSocketAddress addr = socket.getRemoteAddress();
            if (addr != null && addr.getAddress() != null) {
                return addr.getAddress().getHostAddress();
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    /** Visible for testing. */
    static void clearAll() {
        IP_RECORDS.clear();
    }
}

