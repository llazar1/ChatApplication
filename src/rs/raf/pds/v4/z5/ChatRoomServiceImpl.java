package rs.raf.pds.v4.z5;

import java.util.ArrayList;
import java.util.List;

import com.esotericsoftware.kryonet.Connection;

import rs.raf.pds.v4.z5.messages.InfoMessage;
import rs.raf.pds.v4.z5.messages.MessageRecord;
import rs.raf.pds.v4.z5.messages.ReplyMeta;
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
            Connection c = server.userConnectionMap.get(username);
            if (c != null) c.sendTCP(new InfoMessage("Soba " + room + " ne postoji."));
            System.out.println("[RPC] joinRoom denied (no room) room=" + room + " user=" + username);
            return null;
        }
        List<MessageRecord> out;
        synchronized (r) {
            if (r.isOwner(username) || r.isInvited(username) || r.isMember(username)) {
                r.addMember(username);
                out = r.lastN(lastN);
            } else {
                Connection c = server.userConnectionMap.get(username);
                if (c != null) c.sendTCP(new InfoMessage("Niste pozvani u sobu " + room + ". Čekajte poziv od vlasnika."));
                System.out.println("[RPC] joinRoom denied (not invited) room=" + room + " user=" + username);
                return null;
            }
        }
        refreshReplyExcerpts(out, r);
        System.out.println("[RPC] joinRoom OK room=" + room + " user=" + username + " -> " + out.size());
        return out;
    }

    @Override
    public List<MessageRecord> fetchBefore(String room, long beforeMessageId, int limit) {
        Room r = server.rooms.get(room);
        List<MessageRecord> out;
        if (r == null) {
            out = new ArrayList<>();
        } else {
            out = r.before(beforeMessageId, limit);
            refreshReplyExcerpts(out, r);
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
            if (inviterConn != null) inviterConn.sendTCP(new InfoMessage("Soba " + room + "  ne postoji."));
            return;
        }
        synchronized (r) {
            if (!r.isOwner(inviter)) {
                if (inviterConn != null) inviterConn.sendTCP(new InfoMessage("Samo vlasnik sobe (" + r.owner + ") može pozivati korisnike u sobu " + room + "."));
                System.out.println("[RPC] invite denied (not owner) room=" + room + " inviter=" + inviter);
                return;
            }
            for (String u : users) {
                String uname = (u != null && u.startsWith("@")) ? u.substring(1) : u;
                if (r.isMember(uname)) continue;
                r.invite(uname);
                Connection c = server.userConnectionMap.get(uname);
                if (c != null && c.isConnected()) {
                    c.sendTCP(new InfoMessage("Pozivnica: korisnik '" + inviter + "' vas poziva da se pridružite sobi " + room + ". Koristite room join " + room));
                }
            }
            if (inviterConn != null) inviterConn.sendTCP(new InfoMessage("Pozivnice zabeležene za sobu " + room + "."));
        }
    }

    private void refreshReplyExcerpts(List<MessageRecord> list, Room room) {
        if (list == null || list.isEmpty() || room == null) return;
        for (MessageRecord mr : list) {
            ReplyMeta rm = mr.getReply();
            if (rm == null) continue;
            Long origId = rm.getReplyToMessageId();
            if (origId == null) continue;

            MessageRecord orig = room.findById(origId);
            if (orig == null) continue;

            String from = orig.getFrom();
            String ex = sanitize(orig.getText());
            if (ex.length() > 160) ex = ex.substring(0, 160) + "…";

            rm.setOriginalFrom(from);
            rm.setOriginalExcerpt(ex);
        }
    }

    private String sanitize(String s) {
        if (s == null) return "";
        String t = s.trim();
        t = t.replaceFirst("\\s*\\(edited\\)\\s*$", "").trim();
        return t;
    }
}