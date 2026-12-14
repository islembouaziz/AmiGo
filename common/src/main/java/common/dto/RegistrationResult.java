package common.dto;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Resultat serveur de l'inscription et suggestions de pseudo en cas de conflit. */
public final class RegistrationResult implements Serializable {
    private static final long serialVersionUID = 1L;
    public enum Status { CREATED, NICKNAME_TAKEN }

    private final Status status;
    private final String userId;
    private final String token;
    private final List<String> suggestions;

    private RegistrationResult(Status status, String userId, String token, List<String> suggestions) {
        this.status = status;
        this.userId = userId;
        this.token = token;
        List<String> copy = suggestions == null
                ? new ArrayList<String>() : new ArrayList<String>(suggestions);
        this.suggestions = Collections.unmodifiableList(copy);
    }

    public static RegistrationResult created(String userId, String token) {
        return new RegistrationResult(Status.CREATED, userId, token, null);
    }

    public static RegistrationResult nicknameTaken(List<String> suggestions) {
        return new RegistrationResult(Status.NICKNAME_TAKEN, null, null, suggestions);
    }

    public Status getStatus() { return status; }
    public String getUserId() { return userId; }
    public String getToken() { return token; }
    public List<String> getSuggestions() { return suggestions; }
}
