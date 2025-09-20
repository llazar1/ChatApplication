package rs.raf.pds.v4.z5;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentMap;

import com.esotericsoftware.kryonet.Connection;

import rs.raf.pds.v4.z5.messages.InfoMessage;
import rs.raf.pds.v4.z5.messages.MessageRecord;
import rs.raf.pds.v4.z5.rpc.ChatRoomService;

class ChatRoomServiceImpl implements ChatRoomService {

    private final ChatServer server;

    ChatRoomServiceImpl(ChatServer server) {
        this.server = server;
    }

    @Override
    public void createRoom(String room, String creator) {
        server.rooms.computeIfAbsent(room, name -> new Room(name, creator));
        System.out.println("[RPC] createRoom room=" + room + " creator=" + creator);
    }

    @Override
    public List<String> listRooms() {
        List<String> out = new ArrayList<>(server.rooms.keySet());
        System.out.println("[RPC] listRooms -> " + out.size());
        return out;
    }

    @Override
    public List<MessageRecord> joinRoom(String room, String username, int lastN) {
        Room r = server.rooms.get(room);
        if (r == null) {
            // soba ne postoji
            Connection c = server.userConnectionMap.get(username);
            if (c != null) c.sendTCP(new InfoMessage("Room #" + room + " does not exist."));
            System.out.println("[RPC] joinRoom denied (no room) room=" + room + " user=" + username);
            return new ArrayList<>();
        }
        synchronized (r) {
            if (r.isOwner(username) || r.isInvited(username) || r.isMember(username)) {
                r.addMember(username);
                List<MessageRecord> out = r.lastN(lastN);
                System.out.println("[RPC] joinRoom OK room=" + room + " user=" + username + " -> " + out.size());
                return out;
            } else {
                // nije pozvan
                Connection c = server.userConnectionMap.get(username);
                if (c != null) c.sendTCP(new InfoMessage("You are not invited to #" + room + ". Wait for an invite from the owner."));
                System.out.println("[RPC] joinRoom denied (not invited) room=" + room + " user=" + username);
                return new ArrayList<>();
            }
        }
    }

    @Override
    public List<MessageRecord> fetchBefore(String room, long beforeMessageId, int limit) {
        Room r = server.rooms.get(room);
        List<MessageRecord> out;
        if (r == null) {
            out = new ArrayList<>();
        } else {
            out = r.before(beforeMessageId, limit);
        }
        System.out.println("[RPC] fetchBefore room=" + room + " before=" + beforeMessageId + " limit=" + limit + " -> " + out.size());
        return out;
    }

    @Override
    public void invite(String room, List<String> users, String inviter) {
        System.out.println("[RPC] invite room=" + room + " inviter=" + inviter + " users=" + (users==null?0:users.size()));
        if (users == null || users.isEmpty()) return;
        Room r = server.rooms.get(room);
        Connection inviterConn = server.userConnectionMap.get(inviter);
        if (r == null) {
            if (inviterConn != null) inviterConn.sendTCP(new InfoMessage("Room #" + room + " does not exist."));
            return;
        }
        synchronized (r) {
            if (!r.isOwner(inviter)) {
                if (inviterConn != null) inviterConn.sendTCP(new InfoMessage("Only the room owner (" + r.owner + ") can invite users to #" + room + "."));
                System.out.println("[RPC] invite denied (not owner) room=" + room + " inviter=" + inviter);
                return;
            }
            // snimi pozivnice i obavesti online korisnike
            for (String u : users) {
                String uname = (u != null && u.startsWith("@")) ? u.substring(1) : u;
                if (r.isMember(uname)) continue; // već član
                r.invite(uname);
                Connection c = server.userConnectionMap.get(uname);
                if (c != null && c.isConnected()) {
                    c.sendTCP(new InfoMessage("Invite: user '" + inviter + "' invites you to join room #" + room + ". Use /room join " + room));
                }
            }
            if (inviterConn != null) inviterConn.sendTCP(new InfoMessage("Invites recorded for #" + room + "."));
        }
    }
}