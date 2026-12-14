package gateway.ws;

import com.google.gson.*;
import common.dto.ChatMessage;
import common.dto.MessageScope;
import gateway.moderation.ModerationService;
import gateway.net.ApiClientRmi;
import org.eclipse.jetty.websocket.api.Session;
import org.eclipse.jetty.websocket.api.annotations.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URLDecoder;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Authenticated, conversation-scoped real-time transport. */
@WebSocket(maxTextMessageSize = 16384)
public final class GatewayWebSocket {
    private static final Logger LOGGER = LoggerFactory.getLogger(GatewayWebSocket.class);
    private static final Gson GSON = new Gson();
    private static final ConcurrentMap<String, Session> USER_SESSIONS = new ConcurrentHashMap<String, Session>();
    private static final ConcurrentMap<Session, String> SESSION_USERS = new ConcurrentHashMap<Session, String>();
    private static final ConcurrentMap<String, String[]> MATCHES = new ConcurrentHashMap<String, String[]>();
    private static ApiClientRmi rmiClient;

    public static void setRmiClient(ApiClientRmi client) { rmiClient = client; }
    public static boolean isOnline(String userId) {
        Session socket = USER_SESSIONS.get(userId);
        return socket != null && socket.isOpen();
    }
    public static int onlineCount() { return USER_SESSIONS.size(); }
    public static synchronized void registerSession(String id, String a, String b) {
        if (id != null && a != null && b != null) MATCHES.put(id, new String[]{a, b});
    }
    public static boolean isParticipant(String userId, String matchId) {
        String[] pair = matchId == null ? null : MATCHES.get(matchId);
        return pair != null && (pair[0].equals(userId) || pair[1].equals(userId));
    }
    private static String partner(String userId, String matchId) {
        if (!isParticipant(userId, matchId)) throw new IllegalArgumentException("Conversation terminée ou inaccessible.");
        String[] pair = MATCHES.get(matchId);
        if (pair == null) throw new IllegalArgumentException("Conversation terminée.");
        return pair[0].equals(userId) ? pair[1] : pair[0];
    }
    public static synchronized void endMatch(String userId) throws Exception {
        // Remove queue entries and the RMI session before acknowledging cancellation.
        rmiClient.getMatchmakingService().skip(userId);
        for (Map.Entry<String, String[]> entry : MATCHES.entrySet()) {
            String[] pair = entry.getValue();
            if (pair[0].equals(userId) || pair[1].equals(userId)) {
                MATCHES.remove(entry.getKey());
                sendTo(pair[0].equals(userId) ? pair[1] : pair[0], "peer.left",
                        Collections.singletonMap("sessionId", entry.getKey()));
            }
        }
    }

    @OnWebSocketConnect
    public void onConnect(Session socket) {
        try {
            String ip = ModerationService.extractIp(socket);
            long remainingSec = ModerationService.getRemainingBanSeconds(ip);
            if (remainingSec > 0L) {
                long mins = (remainingSec + 59L) / 60L;
                socket.close(4003, "Banni temporairement (" + mins + " min restantes)");
                return;
            }
            URI uri = socket.getUpgradeRequest().getRequestURI();
            String userId = rmiClient.getProfileService().getUserIdByToken(param(uri, "token"));
            String claimedId = param(uri, "userId");
            if (userId == null || (claimedId != null && !userId.equals(claimedId))) {
                socket.close(4001, "Session invalide"); return;
            }
            socket.setIdleTimeout(90000);
            SESSION_USERS.put(socket, userId);
            Session previous = USER_SESSIONS.put(userId, socket);
            if (previous != null && previous != socket) previous.close(4009, "Connecté dans un autre onglet");
            broadcastPresence();
        } catch (Exception failure) {
            LOGGER.warn("Authentification WebSocket indisponible", failure);
            socket.close(1011, "Service indisponible");
        }
    }
    @OnWebSocketClose
    public void onClose(Session socket, int code, String reason) {
        String userId = SESSION_USERS.remove(socket);
        // A replaced socket must never remove its replacement or end its conversation.
        if (userId != null && USER_SESSIONS.remove(userId, socket)) {
            try { endMatch(userId); } catch (Exception failure) { LOGGER.warn("Nettoyage de session impossible", failure); }
            broadcastPresence();
        }
    }
    @OnWebSocketError
    public void onError(Session socket, Throwable failure) { LOGGER.debug("Connexion WebSocket interrompue", failure); }

    @OnWebSocketMessage
    public void onMessage(Session socket, String raw) {
        String sender = SESSION_USERS.get(socket);
        if (sender == null || USER_SESSIONS.get(sender) != socket) { socket.close(4001, "Session invalide"); return; }
        try {
            JsonObject frame = JsonParser.parseString(raw).getAsJsonObject();
            String type = frame.get("type").getAsString();
            JsonObject payload = frame.has("payload") ? frame.getAsJsonObject("payload") : new JsonObject();
            if ("ping".equals(type)) { sendTo(sender, "pong", Collections.emptyMap()); return; }
            if ("video.signal".equals(type)) {
                String recipient = partner(sender, string(payload, "sessionId"));
                sendTo(recipient, type, payload); return;
            }
            if (!"chat.send".equals(type) && !"chat.typing".equals(type)) throw new IllegalArgumentException("Événement inconnu.");
            String scope = string(payload, "scope"), target = string(payload, "targetId");
            boolean friend = "friend".equals(scope);
            if (!friend && !"stranger".equals(scope)) throw new IllegalArgumentException("Conversation invalide.");
            String recipient = friend ? target : partner(sender, target);
            if (friend && !rmiClient.getFriendService().getFriends(sender).stream().anyMatch(item -> target.equals(item.getUserId())))
                throw new IllegalArgumentException("Cette personne ne fait pas partie de tes amis.");
            Map<String, Object> envelope = new HashMap<String, Object>();
            envelope.put("scope", scope);
            envelope.put(friend ? "friendId" : "sessionId", friend ? sender : target);
            if ("chat.typing".equals(type)) {
                sendTo(recipient, type, envelope); return;
            }
            String text = string(payload, "text").trim();
            if (text.isEmpty() || text.length() > 2000) throw new IllegalArgumentException("Un message doit contenir entre 1 et 2 000 caractères.");
            String ip = ModerationService.extractIp(socket);
            if (ModerationService.isDirtyOrAbusive(text)) {
                int banMinutes = ModerationService.recordOffense(ip);
                LOGGER.warn("Message bloqué par la modération (IP={}, ban={} min)", ip, banMinutes);
                Map<String, Object> err = new HashMap<String, Object>();
                err.put("message", "Langage inapproprié détecté. Tu es banni pendant " + banMinutes + " minutes.");
                err.put("banSeconds", banMinutes * 60);
                sendTo(sender, "error", err);
                try { endMatch(sender); } catch (Exception ignored) {}
                socket.close(4003, "Banni pour langage inapproprié (" + banMinutes + " min)");
                return;
            }
            long now = System.currentTimeMillis();
            String id = UUID.randomUUID().toString();
            if (friend) rmiClient.getFriendService().sendMessage(
                    new ChatMessage(id, sender, recipient, MessageScope.FRIEND, text, now));
            Map<String, Object> message = new HashMap<String, Object>();
            message.put("id", id); message.put("text", text); message.put("t", now); message.put("side", "them");
            envelope.put("message", message);
            sendTo(recipient, "chat.message", envelope);
            if (friend) sendTo(recipient, "friend.message", Collections.singletonMap("friendId", sender));
            message.put("side", "me");
            if (friend) envelope.put("friendId", recipient);
            sendTo(sender, "chat.message", envelope);
        } catch (Exception failure) {
            LOGGER.debug("Trame refusée", failure);
            String message = failure instanceof IllegalArgumentException ? failure.getMessage() : "Envoi impossible. Réessaie dans un instant.";
            sendTo(sender, "error", Collections.singletonMap("message", message));
        }
    }
    public static void broadcastPresence() {
        for (String userId : USER_SESSIONS.keySet()) sendTo(userId, "presence.count", Collections.singletonMap("online", onlineCount()));
    }
    public static void sendTo(String userId, String type, Object payload) {
        if (userId == null) return;
        Session socket = USER_SESSIONS.get(userId);
        if (socket == null || !socket.isOpen()) return;
        Map<String, Object> frame = new HashMap<String, Object>();
        frame.put("type", type); frame.put("payload", payload); frame.put("ts", System.currentTimeMillis());
        // Jetty permits only one outstanding synchronous write per connection.
        synchronized (socket) {
            try { if (socket.isOpen()) socket.getRemote().sendString(GSON.toJson(frame)); }
            catch (Exception failure) { LOGGER.debug("Échec d’envoi WebSocket", failure); }
        }
    }
    private static String string(JsonObject body, String key) {
        JsonElement value = body.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Champ invalide : " + key);
        return value.getAsString();
    }
    private static String param(URI uri, String name) throws Exception {
        if (uri == null || uri.getRawQuery() == null) return null;
        for (String pair : uri.getRawQuery().split("&")) {
            String[] parts = pair.split("=", 2);
            if (URLDecoder.decode(parts[0], "UTF-8").equals(name))
                return parts.length == 2 ? URLDecoder.decode(parts[1], "UTF-8") : "";
        }
        return null;
    }
}
