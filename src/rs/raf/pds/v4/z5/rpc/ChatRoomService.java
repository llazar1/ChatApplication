package rs.raf.pds.v4.z5.rpc;

import java.util.List;
import rs.raf.pds.v4.z5.messages.MessageRecord;

public interface ChatRoomService {
    short OBJECT_ID = 1001;

    void createRoom(String room, String creator);

    List<String> listRooms();

    List<MessageRecord> joinRoom(String room, String username, int lastN);

    List<MessageRecord> fetchBefore(String room, long beforeMessageId, int limit);

    void invite(String room, List<String> users, String inviter);
}