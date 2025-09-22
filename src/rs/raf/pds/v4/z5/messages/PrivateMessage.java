package rs.raf.pds.v4.z5.messages;

public class PrivateMessage {
    private String from;
    private String to;
    private String txt;
    private long timestamp;
    private long id; // dodeljuje server
    private ReplyMeta reply; // NOVO

    protected PrivateMessage() {
    }

    public PrivateMessage(String from, String to, String txt) {
        this.from = from;
        this.to = to;
        this.txt = txt;
        this.timestamp = System.currentTimeMillis();
    }

    public String getFrom() {
        return from;
    }

    public String getTo() {
        return to;
    }

    public String getTxt() {
        return txt;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public ReplyMeta getReply() { return reply; }
    public void setReply(ReplyMeta reply) { this.reply = reply; }
}