package common.dto;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Disponibilite et suggestions calculees par le serveur. */
public final class NicknameAvailabilityResult implements Serializable {
    private static final long serialVersionUID = 1L;
    private final boolean available;
    private final List<String> suggestions;

    public NicknameAvailabilityResult(boolean available, List<String> suggestions) {
        this.available = available;
        List<String> copy = suggestions == null
                ? new ArrayList<String>() : new ArrayList<String>(suggestions);
        this.suggestions = Collections.unmodifiableList(copy);
    }

    public boolean isAvailable() { return available; }
    public List<String> getSuggestions() { return suggestions; }
}
