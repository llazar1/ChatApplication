package rs.raf.pds.v4.z5.messages;

public class ChatMessage {
    String user;
    String txt;
    private ReplyMeta reply; // NOVO

    protected ChatMessage() {
    }

    public ChatMessage(String user, String txt) {
        this.user = user;
        this.txt = txt;
    }

    public String getUser() {
        return user;
    }

    public String getTxt() {
        return txt;
    }

    public ReplyMeta getReply() { return reply; }
    public void setReply(ReplyMeta reply) { this.reply = reply; }
}