package rs.raf.pds.v4.z5.messages;

import java.io.Serializable;

public class ReplyMeta implements Serializable {
    private ReplyScope scope;        
    private String room;              
    private Long replyToMessageId;    
    private String originalFrom;     
    private String originalExcerpt;  
    private Long originalTimestamp;   

    public ReplyMeta() { }

    public ReplyMeta(ReplyScope scope, String room, Long replyToMessageId,
                     String originalFrom, String originalExcerpt, Long originalTimestamp) {
        this.scope = scope;
        this.room = room;
        this.replyToMessageId = replyToMessageId;
        this.originalFrom = originalFrom;
        this.originalExcerpt = originalExcerpt;
        this.originalTimestamp = originalTimestamp;
    }

    public ReplyScope getScope() { return scope; }
    public String getRoom() { return room; }
    public Long getReplyToMessageId() { return replyToMessageId; }
    public String getOriginalFrom() { return originalFrom; }
    public String getOriginalExcerpt() { return originalExcerpt; }
    public Long getOriginalTimestamp() { return originalTimestamp; }

    public void setScope(ReplyScope scope) { this.scope = scope; }
    public void setRoom(String room) { this.room = room; }
    public void setReplyToMessageId(Long replyToMessageId) { this.replyToMessageId = replyToMessageId; }
    public void setOriginalFrom(String originalFrom) { this.originalFrom = originalFrom; }
    public void setOriginalExcerpt(String originalExcerpt) { this.originalExcerpt = originalExcerpt; }
    public void setOriginalTimestamp(Long originalTimestamp) { this.originalTimestamp = originalTimestamp; }
}