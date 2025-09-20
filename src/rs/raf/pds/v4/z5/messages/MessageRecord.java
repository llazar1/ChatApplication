package rs.raf.pds.v4.z5.messages;

public class MessageRecord {
    private long id;
    private String room;
    private String from;
    private String text;
    private long timestamp;

    public MessageRecord() { }

    public MessageRecord(long id, String room, String from, String text, long timestamp) {
        this.id = id;
        this.room = room;
        this.from = from;
        this.text = text;
        this.timestamp = timestamp;
    }

    public long getId() { return id; }
    public String getRoom() { return room; }
    public String getFrom() { return from; }
    public String getText() { return text; }
    public long getTimestamp() { return timestamp; }
}