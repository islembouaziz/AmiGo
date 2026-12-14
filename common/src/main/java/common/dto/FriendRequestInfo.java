package common.dto;

import java.io.Serializable;

/** Demande d'ami avec echeance calculee et maintenue par le serveur. */
public final class FriendRequestInfo implements Serializable {
    private static final long serialVersionUID = 1L;
    public enum Status { PENDING, ACCEPTED, REJECTED, EXPIRED }

    private final String requestId;
    private final String sessionId;
    private final String fromUserId;
    private final String toUserId;
    private final long expiresAtEpochMillis;
    private final Status status;
    private final boolean paused;

    public FriendRequestInfo(String requestId, String sessionId, String fromUserId,
                             String toUserId, long expiresAtEpochMillis,
                             Status status, boolean paused) {
        this.requestId = requestId;
        this.sessionId = sessionId;
        this.fromUserId = fromUserId;
        this.toUserId = toUserId;
        this.expiresAtEpochMillis = expiresAtEpochMillis;
        this.status = status;
        this.paused = paused;
    }

    public String getRequestId() { return requestId; }
    public String getSessionId() { return sessionId; }
    public String getFromUserId() { return fromUserId; }
    public String getToUserId() { return toUserId; }
    public long getExpiresAtEpochMillis() { return expiresAtEpochMillis; }
    public Status getStatus() { return status; }
    public boolean isPaused() { return paused; }
}
