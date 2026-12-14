package common.dto;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Resume partage d'un ami, incluant les indicateurs necessaires a l'interface. */
public final class FriendProfile implements Serializable {
    private static final long serialVersionUID = 1L;
    private final String userId;
    private final String nickname;
    private final String firstName;
    private final String lastName;
    private final String hue;
    private final List<String> tags;
    private final String presence;
    private final String lastMessage;
    private final long lastMessageAt;
    private final int unreadCount;
    private final boolean pinned;

    public FriendProfile(String userId, String nickname, String firstName, String lastName,
                         String hue, List<String> tags, String presence, String lastMessage,
                         long lastMessageAt, int unreadCount, boolean pinned) {
        this.userId = userId;
        this.nickname = nickname;
        this.firstName = firstName;
        this.lastName = lastName;
        this.hue = hue;
        List<String> copy = tags == null ? new ArrayList<String>() : new ArrayList<String>(tags);
        this.tags = Collections.unmodifiableList(copy);
        this.presence = presence;
        this.lastMessage = lastMessage;
        this.lastMessageAt = lastMessageAt;
        this.unreadCount = unreadCount;
        this.pinned = pinned;
    }

    public String getUserId() { return userId; }
    public String getNickname() { return nickname; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getHue() { return hue; }
    public List<String> getTags() { return tags; }
    public String getPresence() { return presence; }
    public String getLastMessage() { return lastMessage; }
    public long getLastMessageAt() { return lastMessageAt; }
    public int getUnreadCount() { return unreadCount; }
    public boolean isPinned() { return pinned; }
}
