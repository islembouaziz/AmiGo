package common.dto;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Profil partage et transmis au service distant d'inscription. */
public final class Profile implements Serializable {
    private static final long serialVersionUID = 1L;
    private final String userId;
    private final String nickname;
    private final String firstName;
    private final String lastName;
    private final List<String> tags;

    public Profile(String nickname, String firstName, String lastName, List<String> tags) {
        this(null, nickname, firstName, lastName, tags);
    }

    public Profile(String userId, String nickname, String firstName,
                   String lastName, List<String> tags) {
        this.userId = userId;
        this.nickname = nickname;
        this.firstName = firstName;
        this.lastName = lastName;
        List<String> copy = tags == null ? new ArrayList<String>() : new ArrayList<String>(tags);
        this.tags = Collections.unmodifiableList(copy);
    }

    public String getUserId() { return userId; }
    public String getNickname() { return nickname; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public List<String> getTags() { return tags; }
}
