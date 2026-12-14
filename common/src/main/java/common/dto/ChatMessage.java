package common.dto;

import java.io.Serializable;

/** Message partage entre TCP, JMS et la persistance. */
public final class ChatMessage implements Serializable {
    private static final long serialVersionUID = 1L;
    private final String id;
    private final String senderUserId;
    private final String recipientUserId;
    private final MessageScope scope;
    private final String text;
    private final long createdAtEpochMillis;

    public ChatMessage(String id, String senderUserId, String recipientUserId,
                       MessageScope scope, String text, long createdAtEpochMillis) {
        this.id = id;
        this.senderUserId = senderUserId;
        this.recipientUserId = recipientUserId;
        this.scope = scope;
        this.text = text;
        this.createdAtEpochMillis = createdAtEpochMillis;
    }

    public String getId() { return id; }
    public String getSenderUserId() { return senderUserId; }
    public String getRecipientUserId() { return recipientUserId; }
    public MessageScope getScope() { return scope; }
    public String getText() { return text; }
    public long getCreatedAtEpochMillis() { return createdAtEpochMillis; }
}
