package rs.raf.pds.v4.z5.messages;

public class RoomChatMessage {
    private String room;
    private String from;
    private String txt;
    private long id;
    private long timestamp;
    private ReplyMeta reply; // NOVO
    private boolean edited;  // NOVO

    public RoomChatMessage() { }

    public RoomChatMessage(String room, String from, String txt) {
        this.room = room;
        this.from = from;
        this.txt = txt;
        this.timestamp = System.currentTimeMillis();
    }

    public String getRoom() { return room; }
    public String getFrom() { return from; }
    public String getTxt() { return txt; }
    public long getId() { return id; }
    public long getTimestamp() { return timestamp; }
    public ReplyMeta getReply() { return reply; }
    public boolean isEdited() { return edited; }

    public void setId(long id) { this.id = id; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
    public void setReply(ReplyMeta reply) { this.reply = reply; }
    public void setEdited(boolean edited) { this.edited = edited; }
}