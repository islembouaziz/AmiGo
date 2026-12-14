package common.net;

import java.io.Serializable;

/** Enveloppe objet serialisee pour le relais TCP. */
public final class Packet implements Serializable {
    private static final long serialVersionUID = 1L;
    private final PacketType type;
    private final String senderUserId;
    private final String targetUserId;
    private final String sessionId;
    private final String text;
    private final String signalKind;
    private final String signalDataJson;
    private final long sentAtEpochMillis;

    public Packet(PacketType type, String senderUserId, String targetUserId,
                  String sessionId, String text, String signalKind,
                  String signalDataJson, long sentAtEpochMillis) {
        this.type = type;
        this.senderUserId = senderUserId;
        this.targetUserId = targetUserId;
        this.sessionId = sessionId;
        this.text = text;
        this.signalKind = signalKind;
        this.signalDataJson = signalDataJson;
        this.sentAtEpochMillis = sentAtEpochMillis;
    }

    public PacketType getType() { return type; }
    public String getSenderUserId() { return senderUserId; }
    public String getTargetUserId() { return targetUserId; }
    public String getSessionId() { return sessionId; }
    public String getText() { return text; }
    public String getSignalKind() { return signalKind; }
    public String getSignalDataJson() { return signalDataJson; }
    public long getSentAtEpochMillis() { return sentAtEpochMillis; }
}
