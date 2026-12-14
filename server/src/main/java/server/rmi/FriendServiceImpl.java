package server.rmi;

import common.dto.ChatMessage;
import common.dto.FriendProfile;
import common.dto.FriendRequestInfo;
import common.dto.Profile;
import common.exception.InvalidRemoteRequestException;
import common.exception.RequestExpiredException;
import common.remote.FriendService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Implémentation RMI thread-safe du service des amis, de la messagerie et des demandes d'amis.
 * Conforme Java 8 strict, avec gestion de l'expiration à 30 secondes et mise en pause.
 */
public final class FriendServiceImpl implements FriendService {
    private static final Logger LOGGER = LoggerFactory.getLogger(FriendServiceImpl.class);
    private static final long EXPIRATION_MILLIS = 30000L;

    private final ProfileServiceImpl profileService;
    private final MatchmakingServiceImpl matchmakingService;
    private final ConcurrentMap<String, Set<String>> userFriends = new ConcurrentHashMap<String, Set<String>>();
    private final ConcurrentMap<String, Set<String>> userPinned = new ConcurrentHashMap<String, Set<String>>();
    private final ConcurrentMap<String, List<ChatMessage>> messagesByPair = new ConcurrentHashMap<String, List<ChatMessage>>();
    private final ConcurrentMap<String, FriendRequestInfo> activeRequests = new ConcurrentHashMap<String, FriendRequestInfo>();
    private final ConcurrentMap<String, ScheduledFuture<?>> requestTimers = new ConcurrentHashMap<String, ScheduledFuture<?>>();
    private final ConcurrentMap<String, Long> requestRemainingTimes = new ConcurrentHashMap<String, Long>();
    private final ConcurrentMap<String, Integer> readPositions = new ConcurrentHashMap<String, Integer>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "friend-request-expiry"); thread.setDaemon(true); return thread;
    });

    public FriendServiceImpl() {
        this(null, null);
    }

    public FriendServiceImpl(ProfileServiceImpl profileService, MatchmakingServiceImpl matchmakingService) {
        this.profileService = profileService;
        this.matchmakingService = matchmakingService;
    }

    @Override
    public synchronized List<FriendProfile> getFriends(String userId) throws RemoteException, InvalidRemoteRequestException {
        if (userId == null || userId.trim().isEmpty()) {
            throw new InvalidRemoteRequestException("Le userId est obligatoire.");
        }
        String cleanId = userId.trim();
        Set<String> friendIds = userFriends.get(cleanId);
        if (friendIds == null || friendIds.isEmpty()) {
            return Collections.emptyList();
        }

        Set<String> pinned = userPinned.get(cleanId);
        List<FriendProfile> list = new ArrayList<FriendProfile>();
        for (String fId : friendIds) {
            Profile prof = profileService != null ? profileService.getProfile(fId) : null;
            String nick = prof != null ? prof.getNickname() : "Ami-" + fId.substring(0, Math.min(5, fId.length()));
            String first = prof != null ? prof.getFirstName() : "";
            String last = prof != null ? prof.getLastName() : "";
            List<String> tags = prof != null ? prof.getTags() : Collections.<String>emptyList();

            List<ChatMessage> conv = messagesByPair.get(pairKey(cleanId, fId));
            String lastMsg = "";
            long lastMsgAt = 0;
            if (conv != null && !conv.isEmpty()) {
                ChatMessage lastOne = conv.get(conv.size() - 1);
                lastMsg = lastOne.getText();
                lastMsgAt = lastOne.getCreatedAtEpochMillis();
            }

            boolean isPinned = pinned != null && pinned.contains(fId);
            int unread = 0;
            int read = readPositions.getOrDefault(cleanId + ":" + fId, 0);
            if (conv != null) for (int i = read; i < conv.size(); i++) {
                if (cleanId.equals(conv.get(i).getRecipientUserId())) unread++;
            }
            list.add(new FriendProfile(fId, nick, first, last, "hsl(210, 80%, 65%)",
                    tags, "offline", lastMsg, lastMsgAt, unread, isPinned));
        }
        return list;
    }

    @Override
    public synchronized List<ChatMessage> getMessages(String userId, String friendUserId)
            throws RemoteException, InvalidRemoteRequestException {
        if (userId == null || friendUserId == null) {
            throw new InvalidRemoteRequestException("Identifiants obligatoires.");
        }
        requireFriend(userId, friendUserId);
        List<ChatMessage> list = messagesByPair.get(pairKey(userId.trim(), friendUserId.trim()));
        if (list == null) {
            return Collections.emptyList();
        }
        List<ChatMessage> snapshot = new ArrayList<ChatMessage>(list);
        readPositions.put(userId.trim() + ":" + friendUserId.trim(), snapshot.size());
        return snapshot;
    }

    @Override
    public synchronized FriendRequestInfo sendFriendRequest(String userId, String sessionId)
            throws RemoteException, InvalidRemoteRequestException {
        if (userId == null || sessionId == null) {
            throw new InvalidRemoteRequestException("userId et sessionId obligatoires.");
        }
        String cleanUser = userId.trim();
        MatchmakingServiceImpl.SessionPartners session = matchmakingService != null
                ? matchmakingService.getSession(sessionId) : null;

        String recipientId = session != null ? session.getPartnerOf(cleanUser) : null;
        if (recipientId == null) {
            throw new InvalidRemoteRequestException("Aucun partenaire trouvé pour la session " + sessionId);
        }

        if (userFriends.getOrDefault(cleanUser, Collections.emptySet()).contains(recipientId))
            throw new InvalidRemoteRequestException("Vous êtes déjà amis.");
        for (FriendRequestInfo existing : activeRequests.values()) {
            if (sessionId.equals(existing.getSessionId()) && existing.getStatus() == FriendRequestInfo.Status.PENDING
                    && (existing.isPaused() || existing.getExpiresAtEpochMillis() > System.currentTimeMillis()))
                throw new InvalidRemoteRequestException("Une demande est déjà en attente pour cette conversation.");
        }
        String requestId = "req-" + UUID.randomUUID().toString();
        long expiresAt = System.currentTimeMillis() + EXPIRATION_MILLIS;
        FriendRequestInfo req = new FriendRequestInfo(requestId, sessionId, cleanUser, recipientId,
                expiresAt, FriendRequestInfo.Status.PENDING, false);

        activeRequests.put(requestId, req);
        scheduleExpiration(requestId, EXPIRATION_MILLIS);

        LOGGER.info("Demande d'ami {} envoyée de {} vers {} (expire dans 30s)", requestId, cleanUser, recipientId);
        return req;
    }

    @Override
    public synchronized FriendRequestInfo respondFriendRequest(String userId, String requestId, boolean accept)
            throws RemoteException, InvalidRemoteRequestException, RequestExpiredException {
        if (userId == null || requestId == null) {
            throw new InvalidRemoteRequestException("Paramètres obligatoires.");
        }
        FriendRequestInfo req = activeRequests.get(requestId.trim());
        if (req == null) {
            throw new InvalidRemoteRequestException("Demande introuvable : " + requestId);
        }
        if (!req.getToUserId().equals(userId.trim())) throw new InvalidRemoteRequestException("Seul le destinataire peut répondre.");
        if (req.getStatus() == FriendRequestInfo.Status.EXPIRED || (!req.isPaused() && System.currentTimeMillis() >= req.getExpiresAtEpochMillis())) {
            throw new RequestExpiredException("La demande d'ami a expiré.");
        }
        if (req.getStatus() != FriendRequestInfo.Status.PENDING) throw new InvalidRemoteRequestException("Cette demande a déjà été traitée.");

        cancelExpiration(requestId);
        requestRemainingTimes.remove(requestId);

        FriendRequestInfo.Status newStatus = accept ? FriendRequestInfo.Status.ACCEPTED : FriendRequestInfo.Status.REJECTED;
        FriendRequestInfo updated = new FriendRequestInfo(req.getRequestId(), req.getSessionId(),
                req.getFromUserId(), req.getToUserId(), req.getExpiresAtEpochMillis(), newStatus, false);

        activeRequests.put(requestId, updated);

        if (accept) {
            getOrCreateSet(userFriends, req.getFromUserId()).add(req.getToUserId());
            getOrCreateSet(userFriends, req.getToUserId()).add(req.getFromUserId());
            LOGGER.info("Amitié créée entre {} et {}", req.getFromUserId(), req.getToUserId());
        }

        return updated;
    }

    @Override
    public synchronized void setRequestPaused(String userId, String requestId, boolean paused)
            throws RemoteException, InvalidRemoteRequestException {
        FriendRequestInfo req = activeRequests.get(requestId);
        if (req == null || req.getStatus() != FriendRequestInfo.Status.PENDING) {
            return;
        }
        if (!req.getToUserId().equals(userId)) throw new InvalidRemoteRequestException("Seul le destinataire peut modifier cette demande.");
        if (req.isPaused() == paused) return;
        if (!req.isPaused() && req.getExpiresAtEpochMillis() <= System.currentTimeMillis())
            throw new InvalidRemoteRequestException("Cette demande a expiré.");
        if (paused) {
            long remaining = Math.max(0, req.getExpiresAtEpochMillis() - System.currentTimeMillis());
            cancelExpiration(requestId);
            requestRemainingTimes.put(requestId, remaining);
            activeRequests.put(requestId, new FriendRequestInfo(req.getRequestId(), req.getSessionId(),
                    req.getFromUserId(), req.getToUserId(), req.getExpiresAtEpochMillis(), req.getStatus(), true));
        } else {
            Long remaining = requestRemainingTimes.remove(requestId);
            long delay = remaining != null ? remaining : 5000L;
            long newExpires = System.currentTimeMillis() + delay;
            scheduleExpiration(requestId, delay);
            activeRequests.put(requestId, new FriendRequestInfo(req.getRequestId(), req.getSessionId(),
                    req.getFromUserId(), req.getToUserId(), newExpires, req.getStatus(), false));
        }
    }

    @Override
    public synchronized void removeFriend(String userId, String friendUserId)
            throws RemoteException, InvalidRemoteRequestException {
        if (userId == null || friendUserId == null) return;
        Set<String> setA = userFriends.get(userId.trim());
        if (setA != null) setA.remove(friendUserId.trim());
        Set<String> setB = userFriends.get(friendUserId.trim());
        if (setB != null) setB.remove(userId.trim());
        getOrCreateSet(userPinned, userId.trim()).remove(friendUserId.trim());
        getOrCreateSet(userPinned, friendUserId.trim()).remove(userId.trim());
        LOGGER.info("Amitié retirée entre {} et {}", userId, friendUserId);
    }

    @Override
    public synchronized void setPinned(String userId, String friendUserId, boolean pinned)
            throws RemoteException, InvalidRemoteRequestException {
        if (userId == null || friendUserId == null) return;
        requireFriend(userId, friendUserId);
        Set<String> pinSet = getOrCreateSet(userPinned, userId.trim());
        if (pinned) {
            pinSet.add(friendUserId.trim());
        } else {
            pinSet.remove(friendUserId.trim());
        }
    }

    @Override
    public synchronized void sendMessage(ChatMessage message) throws RemoteException, InvalidRemoteRequestException {
        if (message == null || message.getSenderUserId() == null || message.getRecipientUserId() == null) {
            throw new InvalidRemoteRequestException("Message invalide.");
        }
        requireFriend(message.getSenderUserId(), message.getRecipientUserId());
        if (message.getText() == null || message.getText().trim().isEmpty() || message.getText().length() > 2000)
            throw new InvalidRemoteRequestException("Un message doit contenir entre 1 et 2 000 caractères.");
        String key = pairKey(message.getSenderUserId(), message.getRecipientUserId());
        getOrCreateMessages(key).add(message);
        LOGGER.info("Message sauvegardé de {} à {}", message.getSenderUserId(), message.getRecipientUserId());
    }

    public FriendRequestInfo getRequest(String requestId) {
        return requestId == null ? null : activeRequests.get(requestId);
    }

    private void requireFriend(String userId, String friendId) throws InvalidRemoteRequestException {
        if (userId == null || friendId == null || !userFriends.getOrDefault(userId.trim(), Collections.emptySet()).contains(friendId.trim()))
            throw new InvalidRemoteRequestException("Cette personne ne fait pas partie de tes amis.");
    }

    private Set<String> getOrCreateSet(ConcurrentMap<String, Set<String>> map, String key) {
        Set<String> set = map.get(key);
        if (set == null) {
            Set<String> newSet = ConcurrentHashMap.<String>newKeySet();
            Set<String> existing = map.putIfAbsent(key, newSet);
            set = existing != null ? existing : newSet;
        }
        return set;
    }

    private List<ChatMessage> getOrCreateMessages(String key) {
        List<ChatMessage> list = messagesByPair.get(key);
        if (list == null) {
            List<ChatMessage> newList = new CopyOnWriteArrayList<ChatMessage>();
            List<ChatMessage> existing = messagesByPair.putIfAbsent(key, newList);
            list = existing != null ? existing : newList;
        }
        return list;
    }

    private void scheduleExpiration(final String requestId, long delay) {
        ScheduledFuture<?> future = scheduler.schedule(new Runnable() {
            @Override
            public void run() {
                synchronized (FriendServiceImpl.this) {
                FriendRequestInfo current = activeRequests.get(requestId);
                if (current != null && current.getStatus() == FriendRequestInfo.Status.PENDING && !current.isPaused()
                        && current.getExpiresAtEpochMillis() <= System.currentTimeMillis()) {
                    activeRequests.put(requestId, new FriendRequestInfo(current.getRequestId(),
                            current.getSessionId(), current.getFromUserId(), current.getToUserId(),
                            current.getExpiresAtEpochMillis(), FriendRequestInfo.Status.EXPIRED, false));
                    LOGGER.info("Demande d'ami {} marquée EXPIRED par le serveur", requestId);
                }
                requestTimers.remove(requestId);
                }
            }
        }, delay, TimeUnit.MILLISECONDS);
        requestTimers.put(requestId, future);
    }

    private void cancelExpiration(String requestId) {
        ScheduledFuture<?> f = requestTimers.remove(requestId);
        if (f != null) {
            f.cancel(false);
        }
    }

    private static String pairKey(String a, String b) {
        return a.compareTo(b) < 0 ? a + ":" + b : b + ":" + a;
    }
}
