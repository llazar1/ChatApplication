package rs.raf.pds.v4.z5.messages;

import com.esotericsoftware.kryo.Kryo;
import com.esotericsoftware.kryonet.rmi.ObjectSpace;

public class KryoUtil {
    public static void registerKryoClasses(Kryo kryo) {
        // RMI (obavezno za KryoNet RMI)
        ObjectSpace.registerClasses(kryo);

        // RPC interfejs (mora eksplicitno da se registruje)
        kryo.register(rs.raf.pds.v4.z5.rpc.ChatRoomService.class);

        // Osnovne poruke
        kryo.register(String.class);
        kryo.register(String[].class);
        kryo.register(Login.class);
        kryo.register(ChatMessage.class);
        kryo.register(WhoRequest.class);
        kryo.register(ListUsers.class);
        kryo.register(InfoMessage.class);

        // Kolekcije i 1-1/MC
        kryo.register(java.util.ArrayList.class);
        kryo.register(java.util.Collections.emptyList().getClass());

        kryo.register(PrivateMessage.class);
        kryo.register(MulticastMessage.class);

        // Sobe i istorija
        kryo.register(MessageRecord.class);
        kryo.register(RoomChatMessage.class);

        // Reply
        kryo.register(ReplyScope.class);
        kryo.register(ReplyMeta.class);

        // Edit poruke
        kryo.register(EditRoomRequest.class);
    }
}