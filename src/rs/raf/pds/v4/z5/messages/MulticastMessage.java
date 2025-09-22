package rs.raf.pds.v4.z5.messages;

import java.util.ArrayList;
import java.util.List;

public class MulticastMessage {
    private String from;
    private List<String> to = new ArrayList<>();
    private String txt;
    private long timestamp;
    private long id; // dodeljuje server
    private ReplyMeta reply; // NOVO

    protected MulticastMessage() {
    }

    public MulticastMessage(String from, List<String> to, String txt) {
        this.from = from;
        this.to = to;
        this.txt = txt;
        this.timestamp = System.currentTimeMillis();
    }

    public String getFrom() {
        return from;
    }

    public List<String> getTo() {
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