package gateway.rest;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import common.dto.ChatMessage;
import common.dto.FriendProfile;
import common.dto.FriendRequestInfo;
import common.dto.MatchMode;
import common.dto.MatchResult;
import common.dto.NicknameAvailabilityResult;
import common.dto.Profile;
import common.dto.RegistrationResult;
import common.exception.RequestExpiredException;
import common.exception.InvalidRemoteRequestException;
import gateway.moderation.ModerationService;
import gateway.net.ApiClientRmi;
import gateway.ws.GatewayWebSocket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import spark.Request;
import spark.Spark;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Définition des routes REST exposées par la passerelle avec Spark Java.
 * Transforme les requêtes HTTP/JSON en appels RMI synchrones et notifie le WebSocket.
 */
public final class ApiRoutes {
    private static final Logger LOGGER = LoggerFactory.getLogger(ApiRoutes.class);
    private static final Gson GSON = new Gson();

    private final ApiClientRmi rmiClient;

    public ApiRoutes(ApiClientRmi rmiClient) {
        this.rmiClient = rmiClient;
    }

    public void registerRoutes() {
        // Configuration globale CORS
        Spark.options("/*", (req, res) -> {
            String headers = req.headers("Access-Control-Request-Headers");
            if (headers != null) {
                res.header("Access-Control-Allow-Headers", headers);
            }
            String method = req.headers("Access-Control-Request-Method");
            if (method != null) {
                res.header("Access-Control-Allow-Methods", method);
            }
            return "OK";
        });

        Spark.before((req, res) -> {
            res.header("Access-Control-Allow-Origin", "*");
            res.header("Access-Control-Allow-Headers", "Content-Type, Authorization, Accept, X-User-Id");
            res.header("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
            res.type("application/json");
            res.header("Cache-Control", "no-store");
            res.header("X-Content-Type-Options", "nosniff");
            if (!"OPTIONS".equals(req.requestMethod())) {
                String ip = ModerationService.extractIp(req);
                long remainingSec = ModerationService.getRemainingBanSeconds(ip);
                if (remainingSec > 0L) {
                    long mins = (remainingSec + 59L) / 60L;
                    Spark.halt(403, GSON.toJson(Collections.singletonMap("message",
                            "Accès temporairement suspendu. Réessaie dans " + mins + " minute(s).")));
                }
            }
            if (req.contentLength() > 16384) Spark.halt(413, GSON.toJson(Collections.singletonMap("message", "Requête trop volumineuse.")));
            boolean publicRoute = ("POST".equals(req.requestMethod()) && "/api/auth/register".equals(req.pathInfo()))
                    || ("GET".equals(req.requestMethod()) && req.pathInfo().startsWith("/api/auth/nickname/"))
                    // WebSocket handshakes authenticate the query token in onConnect.
                    || ("GET".equals(req.requestMethod()) && "/ws".equals(req.pathInfo()));
            if (!"OPTIONS".equals(req.requestMethod()) && !publicRoute) {
                req.attribute("authenticatedUserId", authenticate(req));
            }
        });

        // Vérification de disponibilité de pseudo
        Spark.get("/api/auth/nickname/:nick", (req, res) -> {
            String nick = req.params(":nick");
            NicknameAvailabilityResult result = rmiClient.getProfileService().checkNickname(nick);
            Map<String, Object> map = new HashMap<String, Object>();
            map.put("available", result.isAvailable());
            map.put("suggestions", result.getSuggestions());
            return GSON.toJson(map);
        });

        // Inscription
        Spark.post("/api/auth/register", (req, res) -> {
            JsonObject body = parseJson(req);
            String nick = body.has("nick") ? body.get("nick").getAsString() : "";
            String first = body.has("first") ? body.get("first").getAsString() : "";
            String last = body.has("last") ? body.get("last").getAsString() : "";
            List<String> tags = new ArrayList<String>();
            if (body.has("tags") && body.get("tags").isJsonArray()) {
                for (JsonElement el : body.getAsJsonArray("tags")) {
                    tags.add(el.getAsString());
                }
            }
            Profile profile = new Profile(nick, first, last, tags);
            RegistrationResult reg = rmiClient.getProfileService().register(profile);

            if (reg.getStatus() == RegistrationResult.Status.CREATED) {
                res.status(201);
                Map<String, String> out = new HashMap<String, String>();
                out.put("userId", reg.getUserId());
                out.put("token", reg.getToken());
                return GSON.toJson(out);
            } else {
                res.status(409);
                Map<String, Object> out = new HashMap<String, Object>();
                out.put("message", "Ce pseudo est déjà utilisé.");
                out.put("suggestions", reg.getSuggestions());
                return GSON.toJson(out);
            }
        });

        // Recherche d'un stranger (Matchmaking)
        Spark.post("/api/matchmaking/search", (req, res) -> {
            synchronized (GatewayWebSocket.class) {
            JsonObject body = parseJson(req);
            String userId = extractUserId(req);
            if (!GatewayWebSocket.isOnline(userId)) Spark.halt(409, GSON.toJson(Collections.singletonMap("message", "Attends la connexion avant de lancer une rencontre.")));
            String modeStr = body.has("mode") ? body.get("mode").getAsString() : "chat";
            if (!"chat".equals(modeStr) && !"video".equals(modeStr)) throw new IllegalArgumentException("Mode invalide.");
            MatchMode mode = "video".equalsIgnoreCase(modeStr) ? MatchMode.VIDEO : MatchMode.CHAT;

            MatchResult match = rmiClient.getMatchmakingService().findStranger(userId, mode);
            Map<String, Object> out = new HashMap<String, Object>();
            out.put("status", match.getStatus().name());

            if (match.getStatus() == MatchResult.Status.MATCHED) {
                out.put("sessionId", match.getSessionId());
                out.put("alias", match.getAlias());
                out.put("hue", match.getHue());
                out.put("tags", match.getTags());
                out.put("iceBreaker", match.getIceBreaker());
                out.put("mode", match.getMode().name().toLowerCase());
                out.put("score", match.getCompatibilityScore());
                out.put("initiator", true);

                String partnerId = rmiClient.getMatchmakingService().getPartnerOf(userId);
                if (partnerId != null) {
                    // Enregistrer la session dans le routeur WebSocket
                    GatewayWebSocket.registerSession(match.getSessionId(), userId, partnerId);

                    // Notifier immédiatement l'autre utilisateur en attente !
                    MatchResult partnerMatch = rmiClient.getMatchmakingService().getMatchResult(partnerId);
                    if (partnerMatch != null) {
                        Map<String, Object> partnerOut = new HashMap<String, Object>();
                        partnerOut.put("status", "MATCHED");
                        partnerOut.put("sessionId", partnerMatch.getSessionId());
                        partnerOut.put("alias", partnerMatch.getAlias());
                        partnerOut.put("hue", partnerMatch.getHue());
                        partnerOut.put("tags", partnerMatch.getTags());
                        partnerOut.put("iceBreaker", partnerMatch.getIceBreaker());
                        partnerOut.put("mode", partnerMatch.getMode().name().toLowerCase());
                        partnerOut.put("score", partnerMatch.getCompatibilityScore());
                        partnerOut.put("initiator", false);
                        GatewayWebSocket.sendTo(partnerId, "match.found", partnerOut);
                        LOGGER.info("Notification match.found envoyée au partenaire {}", partnerId);
                    }
                }

                // Notifier l'utilisateur appelant
                GatewayWebSocket.sendTo(userId, "match.found", out);
            }
            return GSON.toJson(out);
            }
        });

        // Skip / Quitter la conversation
        Spark.post("/api/matchmaking/skip", (req, res) -> {
            String userId = extractUserId(req);
            GatewayWebSocket.endMatch(userId);
            return GSON.toJson(Collections.singletonMap("status", "SKIPPED"));
        });

        // Liste des amis
        Spark.get("/api/friends", (req, res) -> {
            String userId = extractUserId(req);
            if (userId == null || userId.trim().isEmpty() || "usr-default".equals(userId)) {
                return GSON.toJson(Collections.emptyList());
            }
            List<FriendProfile> list = rmiClient.getFriendService().getFriends(userId);
            com.google.gson.JsonArray result = new com.google.gson.JsonArray();
            for (FriendProfile friend : list) {
                JsonObject item = GSON.toJsonTree(friend).getAsJsonObject();
                item.addProperty("presence", GatewayWebSocket.isOnline(friend.getUserId()) ? "online" : "offline");
                result.add(item);
            }
            return GSON.toJson(result);
        });

        // Messages avec un ami
        Spark.get("/api/friends/:id/messages", (req, res) -> {
            String friendId = req.params(":id");
            String userId = extractUserId(req);
            if (userId == null || userId.trim().isEmpty() || "usr-default".equals(userId)) {
                return GSON.toJson(Collections.emptyList());
            }
            List<ChatMessage> list = rmiClient.getFriendService().getMessages(userId, friendId);
            return GSON.toJson(list);
        });

        // Demande d'ami
        Spark.post("/api/friends/request", (req, res) -> {
            JsonObject body = parseJson(req);
            String sessionId = body.has("sessionId") ? body.get("sessionId").getAsString() : "";
            String userId = extractUserId(req);

            LOGGER.info("Traitement demande d'ami : userId='{}', sessionId='{}'", userId, sessionId);
            FriendRequestInfo info = rmiClient.getFriendService().sendFriendRequest(userId, sessionId);

            // Notification WebSocket vers le destinataire avec les informations du demandeur
            Map<String, Object> notif = new HashMap<String, Object>();
            notif.put("requestId", info.getRequestId());
            notif.put("sessionId", info.getSessionId());
            notif.put("expiresAt", info.getExpiresAtEpochMillis());
            notif.put("ttl", 30000);

            Map<String, Object> fromMap = new HashMap<String, Object>();
            fromMap.put("userId", userId);
            fromMap.put("nick", "Ton partenaire");
            notif.put("from", fromMap);

            GatewayWebSocket.sendTo(info.getToUserId(), "friend.request", notif);
            return GSON.toJson(info);
        });

        // Réponse à une demande d'ami
        Spark.post("/api/friends/respond", (req, res) -> {
            JsonObject body = parseJson(req);
            String requestId = body.has("requestId") ? body.get("requestId").getAsString() : "";
            boolean accept = body.has("accept") && body.get("accept").getAsBoolean();
            String userId = extractUserId(req);

            try {
                FriendRequestInfo info = rmiClient.getFriendService().respondFriendRequest(userId, requestId, accept);
                if (accept) {
                    Map<String, Object> acceptedEvent = Collections.<String, Object>singletonMap("requestId", requestId);
                    GatewayWebSocket.sendTo(info.getFromUserId(), "friend.accepted", acceptedEvent);
                    GatewayWebSocket.sendTo(info.getToUserId(), "friend.accepted", acceptedEvent);
                }
                return GSON.toJson(info);
            } catch (RequestExpiredException exp) {
                res.status(410);
                return GSON.toJson(Collections.singletonMap("error", "REQUEST_EXPIRED"));
            }
        });

        // Mise en pause / reprise du décompte d'une demande
        Spark.post("/api/friends/request/:id/hold", (req, res) -> {
            String requestId = req.params(":id");
            JsonObject body = parseJson(req);
            boolean paused = body.has("paused") && body.get("paused").getAsBoolean();
            String userId = extractUserId(req);
            rmiClient.getFriendService().setRequestPaused(userId, requestId, paused);
            return GSON.toJson(Collections.singletonMap("success", true));
        });

        // Épingler / désépingler un ami
        Spark.post("/api/friends/:id/pin", (req, res) -> {
            String friendId = req.params(":id");
            JsonObject body = parseJson(req);
            boolean pinned = body.has("pinned") && body.get("pinned").getAsBoolean();
            String userId = extractUserId(req);
            rmiClient.getFriendService().setPinned(userId, friendId, pinned);
            return GSON.toJson(Collections.singletonMap("success", true));
        });

        // Retirer un ami
        Spark.delete("/api/friends/:id", (req, res) -> {
            String friendId = req.params(":id");
            String userId = extractUserId(req);
            rmiClient.getFriendService().removeFriend(userId, friendId);
            GatewayWebSocket.sendTo(friendId, "friends.changed", Collections.emptyMap());
            return GSON.toJson(Collections.singletonMap("success", true));
        });

        // Signalement
        Spark.post("/api/report", (req, res) -> {
            JsonObject body = parseJson(req);
            String sessionId = body.has("sessionId") ? body.get("sessionId").getAsString() : "";
            if (!GatewayWebSocket.isParticipant(extractUserId(req), sessionId))
                Spark.halt(403, GSON.toJson(Collections.singletonMap("message", "Conversation inaccessible.")));
            LOGGER.warn("Conversation signalée : session={}, utilisateur={}", sessionId, extractUserId(req));
            return GSON.toJson(Collections.singletonMap("reported", true));
        });

        // Statistiques utilisateur
        Spark.get("/api/stats", (req, res) -> {
            Map<String, Object> stats = new HashMap<String, Object>();
            stats.put("friends", rmiClient.getFriendService().getFriends(extractUserId(req)).size());
            stats.put("online", GatewayWebSocket.onlineCount());
            return GSON.toJson(stats);
        });

        // Gestionnaire d'exceptions global
        Spark.exception(Exception.class, (exception, req, res) -> {
            LOGGER.error("Erreur REST : {}", exception.getMessage(), exception);
            Throwable cause = exception;
            while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
            boolean invalid = cause instanceof InvalidRemoteRequestException || cause instanceof IllegalArgumentException
                    || cause instanceof com.google.gson.JsonParseException || cause instanceof IllegalStateException;
            res.status(cause instanceof RequestExpiredException ? 410 : invalid ? 400 : 503);
            if (!invalid) rmiClient.disconnect();
            res.type("application/json");
            res.body(GSON.toJson(Collections.singletonMap("message", invalid ? cause.getMessage() : "Le service est momentanément indisponible.")));
        });
    }

    private static JsonObject parseJson(Request req) {
        try {
            JsonElement el = JsonParser.parseString(req.body());
            if (el != null && el.isJsonObject()) return el.getAsJsonObject();
        } catch (Exception e) {
        }
        throw new IllegalArgumentException("Le corps de la requête doit être un objet JSON.");
    }

    private String extractUserId(Request req) {
        return req.attribute("authenticatedUserId");
    }

    private String authenticate(Request req) throws java.rmi.RemoteException {
        String header = req.headers("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7).trim() : null;
        String userId = token == null ? null : rmiClient.getProfileService().getUserIdByToken(token);
        if (userId == null) Spark.halt(401, GSON.toJson(Collections.singletonMap("message", "Session expirée. Crée un nouveau profil pour continuer.")));
        return userId;
    }
}
