package rs.raf.pds.v4.z5.messages;

public class EditRoomRequest {
    private String room;
    private long messageId;
    private String newText;

    public EditRoomRequest() { }

    public EditRoomRequest(String room, long messageId, String newText) {
        this.room = room;
        this.messageId = messageId;
        this.newText = newText;
    }

    public String getRoom() { return room; }
    public long getMessageId() { return messageId; }
    public String getNewText() { return newText; }

    public void setRoom(String room) { this.room = room; }
    public void setMessageId(long messageId) { this.messageId = messageId; }
    public void setNewText(String newText) { this.newText = newText; }
}