package common.dto;

import java.io.Serializable;

/** Résultat sérialisable d'une recherche de partenaire. */
public final class MatchResponse implements Serializable {
    private static final long serialVersionUID = 1L;

    public enum Status { WAITING, MATCHED }

    private final Status status;
    private final String userId;
    private final String matchedUserId;
    private final int compatibilityScore;

    private MatchResponse(Status status, String userId, String matchedUserId, int compatibilityScore) {
        this.status = status;
        this.userId = userId;
        this.matchedUserId = matchedUserId;
        this.compatibilityScore = compatibilityScore;
    }

    public static MatchResponse waiting(String userId) {
        return new MatchResponse(Status.WAITING, userId, null, 0);
    }

    public static MatchResponse matched(String userId, String matchedUserId, int score) {
        return new MatchResponse(Status.MATCHED, userId, matchedUserId, score);
    }

    public Status getStatus() {
        return status;
    }

    public String getUserId() {
        return userId;
    }

    public String getMatchedUserId() {
        return matchedUserId;
    }

    public int getCompatibilityScore() {
        return compatibilityScore;
    }
}