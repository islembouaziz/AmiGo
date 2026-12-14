package common.dto;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Etat de recherche ou informations sur le partenaire choisi par le serveur. */
public final class MatchResult implements Serializable {
    private static final long serialVersionUID = 1L;
    public enum Status { WAITING, MATCHED }

    private final Status status;
    private final String userId;
    private final String sessionId;
    private final String alias;
    private final String hue;
    private final List<String> tags;
    private final String iceBreaker;
    private final MatchMode mode;
    private final int compatibilityScore;

    private MatchResult(Status status, String userId, String sessionId, String alias,
                        String hue, List<String> tags, String iceBreaker,
                        MatchMode mode, int compatibilityScore) {
        this.status = status;
        this.userId = userId;
        this.sessionId = sessionId;
        this.alias = alias;
        this.hue = hue;
        List<String> copy = tags == null ? new ArrayList<String>() : new ArrayList<String>(tags);
        this.tags = Collections.unmodifiableList(copy);
        this.iceBreaker = iceBreaker;
        this.mode = mode;
        this.compatibilityScore = compatibilityScore;
    }

    public static MatchResult waiting(String userId) {
        return new MatchResult(Status.WAITING, userId, null, null, null, null, null, null, 0);
    }

    public static MatchResult matched(String userId, String sessionId, String alias,
                                      String hue, List<String> tags, String iceBreaker,
                                      MatchMode mode, int score) {
        return new MatchResult(Status.MATCHED, userId, sessionId, alias, hue,
                tags, iceBreaker, mode, score);
    }

    public Status getStatus() { return status; }
    public String getUserId() { return userId; }
    public String getSessionId() { return sessionId; }
    public String getAlias() { return alias; }
    public String getHue() { return hue; }
    public List<String> getTags() { return tags; }
    public String getIceBreaker() { return iceBreaker; }
    public MatchMode getMode() { return mode; }
    public int getCompatibilityScore() { return compatibilityScore; }
}
