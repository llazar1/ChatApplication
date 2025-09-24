package rs.raf.pds.v4.z5.messages;

import java.io.Serializable;

public class EditMessageRequest implements Serializable {

    public enum MType { PUBLIC, PM, MC, ROOM }

    private MType type;
    private long id;
    private String newText;
    private String room;      

    private String otherUser; 

    public EditMessageRequest() {}

    public EditMessageRequest(MType type, long id, String newText) {
        this.type = type;
        this.id = id;
        this.newText = newText;
    }

    public EditMessageRequest(MType type, long id, String newText, String room) {
        this(type, id, newText);
        this.room = room;
    }

    public EditMessageRequest(MType type, long id, String newText, String room, String otherUser) {
        this(type, id, newText, room);
        this.otherUser = otherUser;
    }

    public MType getType() { return type; }
    public long getId() { return id; }
    public String getNewText() { return newText; }
    public String getRoom() { return room; }
    public String getOtherUser() { return otherUser; }

    public void setType(MType type) { this.type = type; }
    public void setId(long id) { this.id = id; }
    public void setNewText(String newText) { this.newText = newText; }
    public void setRoom(String room) { this.room = room; }
    public void setOtherUser(String otherUser) { this.otherUser = otherUser; }
}