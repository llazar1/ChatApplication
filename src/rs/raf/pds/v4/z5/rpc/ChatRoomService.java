package rs.raf.pds.v4.z5.rpc;

import java.util.List;
import rs.raf.pds.v4.z5.messages.MessageRecord;

public interface ChatRoomService {
    short OBJECT_ID = 1001;

    // kreator postaje automatski član
    void createRoom(String room, String creator);

    List<String> listRooms();

    // pokušaj pridruživanja: uspeva samo ako je kreator ili pozvan
    List<MessageRecord> joinRoom(String room, String username, int lastN);

    // istorija pre datog id-a
    List<MessageRecord> fetchBefore(String room, long beforeMessageId, int limit);

    // samo vlasnik može da pozove
    void invite(String room, List<String> users, String inviter);
}