package server.rmi;

import common.dto.MatchMode;
import common.dto.MatchRequest;
import common.dto.MatchResponse;
import common.dto.MatchResult;
import common.dto.Profile;
import common.exception.InvalidRemoteRequestException;
import common.remote.MatchmakingRemote;
import common.remote.MatchmakingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;

/**
 * Service RMI de matchmaking avec file d'attente thread-safe et appariement par mode et affinité de tags.
 * Implémente MatchmakingService (Gateway) et MatchmakingRemote (Client Swing / Smoke).
 */
public final class MatchmakingServiceImpl implements MatchmakingService, MatchmakingRemote {
    private static final Logger LOGGER = LoggerFactory.getLogger(MatchmakingServiceImpl.class);

    private static final String[] ICE_BREAKERS = {
        "Si tu pouvais voyager n'importe où demain, tu irais où ?",
        "Quel est ton projet ou ta passion du moment ?",
        "Plutôt thé ou café pour coder le matin ?",
        "Quel film ou série recommanderais-tu sans hésiter ?",
        "Quelle compétence aimerais-tu maîtriser instantanément ?"
    };

    private final ProfileServiceImpl profileService;
    private final ConcurrentLinkedQueue<WaitingUser> chatQueue = new ConcurrentLinkedQueue<WaitingUser>();
    private final ConcurrentLinkedQueue<WaitingUser> videoQueue = new ConcurrentLinkedQueue<WaitingUser>();
    private final ConcurrentMap<String, MatchResult> userMatches = new ConcurrentHashMap<String, MatchResult>();
    private final ConcurrentMap<String, SessionPartners> activeSessions = new ConcurrentHashMap<String, SessionPartners>();
    private final Object matchLock = new Object();
    private final Random random = new Random();

    public static final class WaitingUser {
        private final String userId;
        private final MatchMode mode;
        private final long queuedAt;

        public WaitingUser(String userId, MatchMode mode) {
            this.userId = userId;
            this.mode = mode;
            this.queuedAt = System.currentTimeMillis();
        }

        public String getUserId() { return userId; }
        public MatchMode getMode() { return mode; }
        public long getQueuedAt() { return queuedAt; }
    }

    public static final class SessionPartners {
        private final String sessionId;
        private final String userA;
        private final String userB;
        private final MatchMode mode;

        public SessionPartners(String sessionId, String userA, String userB, MatchMode mode) {
            this.sessionId = sessionId;
            this.userA = userA;
            this.userB = userB;
            this.mode = mode;
        }

        public String getSessionId() { return sessionId; }
        public String getUserA() { return userA; }
        public String getUserB() { return userB; }
        public MatchMode getMode() { return mode; }
        public String getPartnerOf(String userId) {
            return userA.equals(userId) ? userB : (userB.equals(userId) ? userA : null);
        }
    }

    public MatchmakingServiceImpl() {
        this(null);
    }

    public MatchmakingServiceImpl(ProfileServiceImpl profileService) {
        this.profileService = profileService;
    }

    @Override
    public MatchResult findStranger(String userId) throws RemoteException, InvalidRemoteRequestException {
        return findStranger(userId, MatchMode.CHAT);
    }

    @Override
    public MatchResult findStranger(String userId, MatchMode mode) throws RemoteException, InvalidRemoteRequestException {
        if (userId == null || userId.trim().isEmpty()) {
            throw new InvalidRemoteRequestException("L'identifiant userId est obligatoire.");
        }
        String cleanId = userId.trim();
        MatchMode targetMode = mode == null ? MatchMode.CHAT : mode;

        synchronized (matchLock) {
            MatchResult existing = userMatches.get(cleanId);
            if (existing != null && existing.getStatus() == MatchResult.Status.MATCHED) {
                return existing;
            }

            ConcurrentLinkedQueue<WaitingUser> queue = targetMode == MatchMode.VIDEO ? videoQueue : chatQueue;
            // Retrying or changing modes must not leave duplicate entries behind.
            removeFromQueues(cleanId);
            WaitingUser partner = null;
            while (!queue.isEmpty()) {
                WaitingUser candidate = queue.poll();
                if (candidate != null && !candidate.getUserId().equals(cleanId)) {
                    partner = candidate;
                    break;
                }
            }

            if (partner == null) {
                // Aucun partenaire pour le moment, mise en attente
                queue.add(new WaitingUser(cleanId, targetMode));
                MatchResult waitingResult = MatchResult.waiting(cleanId);
                userMatches.put(cleanId, waitingResult);
                LOGGER.info("Utilisateur {} en attente de matchmaking ({})", cleanId, targetMode);
                return waitingResult;
            }

            // Appariement trouvé !
            String partnerId = partner.getUserId();
            String sessionId = "sess-" + UUID.randomUUID().toString().substring(0, 8);
            String iceBreaker = ICE_BREAKERS[random.nextInt(ICE_BREAKERS.length)];

            Profile profileA = profileService != null ? profileService.getProfile(cleanId) : null;
            Profile profileB = profileService != null ? profileService.getProfile(partnerId) : null;

            int score = calculateScore(profileA, profileB);
            List<String> tagsA = profileA != null ? profileA.getTags() : Collections.<String>emptyList();
            List<String> tagsB = profileB != null ? profileB.getTags() : Collections.<String>emptyList();

            MatchResult resultForUser = MatchResult.matched(cleanId, sessionId,
                    profileB != null ? profileB.getNickname() : "Stranger #" + (random.nextInt(900) + 100),
                    "hsl(" + random.nextInt(360) + ", 70%, 60%)", tagsB, iceBreaker, targetMode, score);

            MatchResult resultForPartner = MatchResult.matched(partnerId, sessionId,
                    profileA != null ? profileA.getNickname() : "Stranger #" + (random.nextInt(900) + 100),
                    "hsl(" + random.nextInt(360) + ", 70%, 60%)", tagsA, iceBreaker, targetMode, score);

            userMatches.put(cleanId, resultForUser);
            userMatches.put(partnerId, resultForPartner);

            SessionPartners session = new SessionPartners(sessionId, cleanId, partnerId, targetMode);
            activeSessions.put(sessionId, session);

            LOGGER.info("Match créé : session {} entre {} et {}", sessionId, cleanId, partnerId);
            return resultForUser;
        }
    }

    @Override
    public void skip(String userId) throws RemoteException, InvalidRemoteRequestException {
        if (userId == null || userId.trim().isEmpty()) {
            throw new InvalidRemoteRequestException("Le userId est obligatoire.");
        }
        String cleanId = userId.trim();
        synchronized (matchLock) {
            removeFromQueues(cleanId);
            MatchResult current = userMatches.remove(cleanId);
            if (current != null && current.getSessionId() != null) {
                SessionPartners session = activeSessions.remove(current.getSessionId());
                if (session != null) {
                    String other = session.getPartnerOf(cleanId);
                    if (other != null) {
                        userMatches.remove(other);
                    }
                }
            }
            LOGGER.info("Session ou recherche de matchmaking quittée par {}", cleanId);
        }
    }

    public SessionPartners getSession(String sessionId) {
        return sessionId == null ? null : activeSessions.get(sessionId.trim());
    }

    public MatchResult getMatch(String userId) {
        return userId == null ? null : userMatches.get(userId.trim());
    }

    @Override
    public MatchResult getMatchResult(String userId) throws RemoteException {
        return getMatch(userId);
    }

    @Override
    public String getPartnerOf(String userId) throws RemoteException {
        if (userId == null) return null;
        MatchResult match = userMatches.get(userId.trim());
        if (match != null && match.getSessionId() != null) {
            SessionPartners session = activeSessions.get(match.getSessionId());
            if (session != null) {
                return session.getPartnerOf(userId.trim());
            }
        }
        return null;
    }

    private int calculateScore(Profile a, Profile b) {
        if (a == null || b == null || a.getTags() == null || b.getTags() == null) {
            return 50;
        }
        Set<String> setA = new HashSet<String>(a.getTags());
        Set<String> setB = new HashSet<String>(b.getTags());
        if (setA.isEmpty() && setB.isEmpty()) {
            return 50;
        }
        Set<String> intersection = new HashSet<String>(setA);
        intersection.retainAll(setB);
        Set<String> union = new HashSet<String>(setA);
        union.addAll(setB);
        double jaccard = (double) intersection.size() / union.size();
        return Math.min(100, (int) Math.round(jaccard * 60.0 + 40.0));
    }

    private void removeFromQueues(String userId) {
        if (userId == null) return;
        removeFromQueue(chatQueue, userId);
        removeFromQueue(videoQueue, userId);
    }

    private void removeFromQueue(ConcurrentLinkedQueue<WaitingUser> queue, String userId) {
        Iterator<WaitingUser> it = queue.iterator();
        while (it.hasNext()) {
            WaitingUser waiting = it.next();
            if (userId.equals(waiting.getUserId())) {
                it.remove();
            }
        }
    }

    // Compatibilité avec l'interface MatchmakingRemote (utilisée par RmiClient / RmiSmokeClient)
    @Override
    public MatchResponse requestMatch(MatchRequest request) throws RemoteException, InvalidRemoteRequestException {
        if (request == null || request.getUserId() == null) {
            throw new InvalidRemoteRequestException("MatchRequest invalide");
        }
        MatchResult result = findStranger(request.getUserId(), MatchMode.CHAT);
        if (result.getStatus() == MatchResult.Status.MATCHED) {
            return MatchResponse.matched(result.getUserId(), result.getAlias(), result.getCompatibilityScore());
        }
        return MatchResponse.waiting(result.getUserId());
    }

    @Override
    public MatchResponse pollMatchResult(String userId) throws RemoteException, InvalidRemoteRequestException {
        if (userId == null) {
            throw new InvalidRemoteRequestException("userId obligatoire");
        }
        MatchResult res = userMatches.get(userId.trim());
        if (res == null) return null;
        if (res.getStatus() == MatchResult.Status.MATCHED) {
            return MatchResponse.matched(res.getUserId(), res.getAlias(), res.getCompatibilityScore());
        }
        return MatchResponse.waiting(res.getUserId());
    }

    @Override
    public void cancelMatch(String userId) throws RemoteException, InvalidRemoteRequestException {
        skip(userId);
    }
}
