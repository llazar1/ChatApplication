package rs.raf.pds.v4.z5.messages;

import com.esotericsoftware.kryo.Kryo;
import com.esotericsoftware.kryonet.rmi.ObjectSpace;

public class KryoUtil {
    public static void registerKryoClasses(Kryo kryo) {

        ObjectSpace.registerClasses(kryo);

        kryo.register(rs.raf.pds.v4.z5.rpc.ChatRoomService.class);

        kryo.register(String.class);
        kryo.register(String[].class);

        kryo.register(Login.class);
        kryo.register(ChatMessage.class);
        kryo.register(WhoRequest.class);
        kryo.register(ListUsers.class);
        kryo.register(InfoMessage.class);

        kryo.register(java.util.ArrayList.class);
        kryo.register(java.util.Collections.emptyList().getClass());

        kryo.register(PrivateMessage.class);
        kryo.register(MulticastMessage.class);

        kryo.register(MessageRecord.class);
        kryo.register(RoomChatMessage.class);

        kryo.register(ReplyScope.class);
        kryo.register(ReplyMeta.class);

        kryo.register(EditRoomRequest.class);
        kryo.register(EditMessageRequest.class);
        kryo.register(EditMessageRequest.MType.class);
    }
}