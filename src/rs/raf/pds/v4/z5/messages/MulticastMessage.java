package rs.raf.pds.v4.z5.messages;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class MulticastMessage implements Serializable {
    private String from;
    private List<String> to = new ArrayList<>();
    private String txt;
    private long timestamp;
    private long id; 
    private ReplyMeta reply;

    private boolean edited;

    protected MulticastMessage() { }

    public MulticastMessage(String from, List<String> to, String txt) {
        this.from = from;
        this.to = to;
        this.txt = txt;
        this.timestamp = System.currentTimeMillis();
    }

    public String getFrom() { return from; }
    public List<String> getTo() { return to; }
    public String getTxt() { return txt; }
    public long getTimestamp() { return timestamp; }
    public long getId() { return id; }
    public ReplyMeta getReply() { return reply; }
    public boolean isEdited() { return edited; }

    public void setFrom(String from) { this.from = from; }
    public void setTo(List<String> to) { this.to = to; }
    public void setTxt(String txt) { this.txt = txt; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
    public void setId(long id) { this.id = id; }
    public void setReply(ReplyMeta reply) { this.reply = reply; }
    public void setEdited(boolean edited) { this.edited = edited; }
}