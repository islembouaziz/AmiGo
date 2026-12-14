package common.dto;

import java.io.Serializable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Profil minimal transmis au service distant de matchmaking. */
public final class MatchRequest implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String userId;
    private final Map<String, String> attributes;

    public MatchRequest(String userId, Map<String, String> attributes) {
        this.userId = userId;
        Map<String, String> copy = attributes == null
                ? new HashMap<String, String>()
                : new HashMap<String, String>(attributes);
        this.attributes = Collections.unmodifiableMap(copy);
    }

    public String getUserId() {
        return userId;
    }

    public Map<String, String> getAttributes() {
        return attributes;
    }
}