package rs.raf.pds.v4.z5.messages;

public class MessageRecord {
    private long id;
    private String room;
    private String from;
    private String text;
    private long timestamp;
    private ReplyMeta reply; // NOVO
    private boolean edited;  // NOVO
    private long editedAt;   // NOVO

    public MessageRecord() { }

    public MessageRecord(long id, String room, String from, String text, long timestamp) {
        this(id, room, from, text, timestamp, null);
    }

    public MessageRecord(long id, String room, String from, String text, long timestamp, ReplyMeta reply) {
        this.id = id;
        this.room = room;
        this.from = from;
        this.text = text;
        this.timestamp = timestamp;
        this.reply = reply;
        this.edited = false;
        this.editedAt = 0L;
    }

    public long getId() { return id; }
    public String getRoom() { return room; }
    public String getFrom() { return from; }
    public String getText() { return text; }
    public long getTimestamp() { return timestamp; }
    public ReplyMeta getReply() { return reply; }
    public boolean isEdited() { return edited; }
    public long getEditedAt() { return editedAt; }

    // Setteri za edit
    public void setText(String newText) { this.text = newText; }
    public void setEdited(boolean edited) { this.edited = edited; }
    public void setEditedAt(long editedAt) { this.editedAt = editedAt; }
}