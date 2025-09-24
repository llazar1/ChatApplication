package rs.raf.pds.v4.z5.messages;

import java.io.Serializable;

public class ChatMessage implements Serializable {

    private String user;
    private String txt;
    private ReplyMeta reply;     

    private Long id;             
    private boolean edited;      

    protected ChatMessage() { }

    public ChatMessage(String user, String txt) {
        this.user = user;
        this.txt = txt;
    }

    public String getUser() { return user; }
    public String getTxt() { return txt; }
    public ReplyMeta getReply() { return reply; }

    public void setUser(String user) { this.user = user; }
    public void setTxt(String txt) { this.txt = txt; }
    public void setReply(ReplyMeta reply) { this.reply = reply; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public boolean isEdited() { return edited; }
    public void setEdited(boolean edited) { this.edited = edited; }
}