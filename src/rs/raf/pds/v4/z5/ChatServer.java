package rs.raf.pds.v4.z5;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

import com.esotericsoftware.kryonet.Connection;
import com.esotericsoftware.kryonet.Listener;
import com.esotericsoftware.kryonet.Server;
import com.esotericsoftware.kryonet.rmi.ObjectSpace;

import rs.raf.pds.v4.z5.messages.ChatMessage;
import rs.raf.pds.v4.z5.messages.EditMessageRequest;
import rs.raf.pds.v4.z5.messages.EditRoomRequest;
import rs.raf.pds.v4.z5.messages.InfoMessage;
import rs.raf.pds.v4.z5.messages.KryoUtil;
import rs.raf.pds.v4.z5.messages.ListUsers;
import rs.raf.pds.v4.z5.messages.Login;
import rs.raf.pds.v4.z5.messages.MessageRecord;
import rs.raf.pds.v4.z5.messages.MulticastMessage;
import rs.raf.pds.v4.z5.messages.PrivateMessage;
import rs.raf.pds.v4.z5.messages.RoomChatMessage;
import rs.raf.pds.v4.z5.messages.WhoRequest;
import rs.raf.pds.v4.z5.rpc.ChatRoomService;


public class ChatServer implements Runnable {

    private volatile Thread thread = null;
    volatile boolean running = false;

    final Server server;
    final int portNumber;

    final ConcurrentMap<String, Connection> userConnectionMap = new ConcurrentHashMap<>();
    final ConcurrentMap<Connection, String> connectionUserMap = new ConcurrentHashMap<>();

    final ConcurrentMap<String, Room> rooms = new ConcurrentHashMap<>();
    final ConcurrentMap<Connection, ObjectSpace> rmiSpaces = new ConcurrentHashMap<>();

    private final AtomicLong nextId = new AtomicLong(1);

    private final ConcurrentMap<Long, ChatMessage> publicMessages = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, PrivateMessage> privateMessages = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, MulticastMessage> multicastMessages = new ConcurrentHashMap<>();

    private final ChatRoomServiceImpl roomService;

    public ChatServer(int portNumber) {
        this.server = new Server();
        this.portNumber = portNumber;

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { server.stop(); } catch (Exception ignore) {}
        }));

        KryoUtil.registerKryoClasses(server.getKryo());
        this.roomService = new ChatRoomServiceImpl(this);
        registerListener();
    }

    private void registerListener() {
        server.addListener(new Listener() {
            @Override
            public void connected(Connection connection) {
                ObjectSpace os = new ObjectSpace(connection);
                os.register(ChatRoomService.OBJECT_ID, roomService);
                rmiSpaces.put(connection, os);
            }

            @Override
            public void received(Connection connection, Object object) {
                if (object instanceof Login) {
                    Login login = (Login) object;
                    newUserLogged(login, connection);
                    connection.sendTCP(new InfoMessage("Hello " + login.getUserName()));
                    return;
                }
                if (object instanceof ChatMessage) {
                    handlePublicChatMessage(connection, (ChatMessage) object);
                    return;
                }
                if (object instanceof PrivateMessage) {
                    handlePrivateMessage(connection, (PrivateMessage) object);
                    return;
                }
                if (object instanceof MulticastMessage) {
                    handleMulticastMessage(connection, (MulticastMessage) object);
                    return;
                }
                if (object instanceof RoomChatMessage) {
                    handleRoomChatMessage(connection, (RoomChatMessage) object);
                    return;
                }
                if (object instanceof EditRoomRequest) {
                    handleEditRoomRequest(connection, (EditRoomRequest) object);
                    return;
                }
                if (object instanceof EditMessageRequest) {
                    handleGenericEdit(connection, (EditMessageRequest) object);
                    return;
                }
                if (object instanceof WhoRequest) {
                    ListUsers listUsers = new ListUsers(getAllUsers());
                    connection.sendTCP(listUsers);
                    return;
                }
            }

            @Override
            public void disconnected(Connection connection) {
                rmiSpaces.remove(connection);
                String user = connectionUserMap.get(connection);
                if (user != null) {
                    connectionUserMap.remove(connection);
                    userConnectionMap.remove(user);
                    showTextToAll(user + " has disconnected!", connection);
                }
            }
        });
    }
    

    private void handlePublicChatMessage(Connection senderConn, ChatMessage incoming) {
        String from = connectionUserMap.get(senderConn);
        if (from == null) {
            senderConn.sendTCP(new InfoMessage("You are not logged in."));
            return;
        }
        long id = nextId.getAndIncrement();
        ChatMessage deliver = new ChatMessage(from, incoming.getTxt());
        deliver.setId(id);
        deliver.setEdited(false);
        deliver.setReply(incoming.getReply());
        publicMessages.put(id, deliver);

        for (Connection c : userConnectionMap.values()) {
            if (c.isConnected()) c.sendTCP(deliver);
        }
    }

    private void handlePrivateMessage(Connection senderConn, PrivateMessage pm) {
        String to = pm.getTo();
        if (to != null && to.startsWith("@")) to = to.substring(1);
        String from = connectionUserMap.get(senderConn);
        if (from == null) {
            senderConn.sendTCP(new InfoMessage("You are not logged in."));
            return;
        }
        if (to == null || to.trim().isEmpty()) {
            senderConn.sendTCP(new InfoMessage("Private message error: missing recipient."));
            return;
        }
        Connection target = userConnectionMap.get(to);
        if (target == null || !target.isConnected()) {
            senderConn.sendTCP(new InfoMessage("User '" + to + "' is not online."));
            return;
        }
        long id = nextId.getAndIncrement();

        PrivateMessage deliver = new PrivateMessage(from, to, pm.getTxt());
        deliver.setId(id);
        deliver.setReply(pm.getReply());
        deliver.setEdited(false);
        privateMessages.put(id, deliver);

        target.sendTCP(deliver);

        PrivateMessage echo = new PrivateMessage(from, to, pm.getTxt());
        echo.setId(id);
        echo.setReply(pm.getReply());
        echo.setEdited(false);
        senderConn.sendTCP(echo);
    }

    private void handleMulticastMessage(Connection senderConn, MulticastMessage mm) {
        String from = connectionUserMap.get(senderConn);
        if (from == null) {
            senderConn.sendTCP(new InfoMessage("You are not logged in."));
            return;
        }
        List<String> toList = mm.getTo();
        if (toList == null || toList.isEmpty()) {
            senderConn.sendTCP(new InfoMessage("Multicast error: empty recipients list."));
            return;
        }

        long id = nextId.getAndIncrement();
        MulticastMessage stored = new MulticastMessage(from, toList, mm.getTxt());
        stored.setId(id);
        stored.setReply(mm.getReply());
        stored.setEdited(false);
        multicastMessages.put(id, stored);

        List<String> missing = new ArrayList<>();
        for (String u : toList) {
            String uname = (u != null && u.startsWith("@")) ? u.substring(1) : u;
            Connection c = userConnectionMap.get(uname);
            if (c != null && c.isConnected()) {
                c.sendTCP(stored);
            } else {
                missing.add(uname);
            }
        }

        senderConn.sendTCP(stored);

        if (!missing.isEmpty()) {
            senderConn.sendTCP(new InfoMessage("Users not online: " + String.join(", ", missing)));
        }
    }

    private void handleRoomChatMessage(Connection senderConn, RoomChatMessage rcm) {
        String from = connectionUserMap.get(senderConn);
        if (from == null) {
            senderConn.sendTCP(new InfoMessage("You are not logged in."));
            return;
        }
        String roomName = rcm.getRoom();
        if (roomName == null || roomName.isEmpty()) {
            senderConn.sendTCP(new InfoMessage("Room message error: missing room name."));
            return;
        }
        Room room = rooms.get(roomName);
        if (room == null) {
            senderConn.sendTCP(new InfoMessage("Room #" + roomName + " does not exist."));
            return;
        }
        if (!room.isMember(from)) {
            senderConn.sendTCP(new InfoMessage("You are not a member of #" + roomName + ". Use /room join " + roomName));
            return;
        }
        long id = nextId.getAndIncrement();
        long ts = System.currentTimeMillis();
        MessageRecord mr = new MessageRecord(id, roomName, from, rcm.getTxt(), ts, rcm.getReply());
        room.append(mr);

        RoomChatMessage out = new RoomChatMessage(roomName, from, rcm.getTxt());
        out.setId(id);
        out.setTimestamp(ts);
        out.setReply(rcm.getReply());
        out.setEdited(false);

        for (String member : room.members) {
            Connection c = userConnectionMap.get(member);
            if (c != null && c.isConnected()) c.sendTCP(out);
        }
    }

    private void handleEditRoomRequest(Connection conn, EditRoomRequest req) {
        String editor = connectionUserMap.get(conn);
        if (editor == null) {
            conn.sendTCP(new InfoMessage("Edit error: not logged in."));
            return;
        }
        if (req.getRoom() == null || req.getRoom().isEmpty()) {
            conn.sendTCP(new InfoMessage("Edit error: missing room."));
            return;
        }
        Room room = rooms.get(req.getRoom());
        if (room == null) {
            conn.sendTCP(new InfoMessage("Edit error: room #" + req.getRoom() + " does not exist."));
            return;
        }
        if (!room.isMember(editor)) {
            conn.sendTCP(new InfoMessage("Edit error: you are not a member of #" + req.getRoom() + "."));
            return;
        }
        MessageRecord updated = room.editMessage(req.getMessageId(), editor, req.getNewText());
        if (updated == null) {
            conn.sendTCP(new InfoMessage("Edit error: message not found or not owned by you."));
            return;
        }
        RoomChatMessage editedOut = new RoomChatMessage(updated.getRoom(), updated.getFrom(), updated.getText());
        editedOut.setId(updated.getId());
        editedOut.setTimestamp(System.currentTimeMillis());
        editedOut.setReply(updated.getReply());
        editedOut.setEdited(true);

        for (String member : room.members) {
            Connection c = userConnectionMap.get(member);
            if (c != null && c.isConnected()) c.sendTCP(editedOut);
        }
        conn.sendTCP(new InfoMessage("Edited message id=" + updated.getId() + " in #" + updated.getRoom()));
    }

    private void handleGenericEdit(Connection conn, EditMessageRequest req) {
        String editor = connectionUserMap.get(conn);
        if (editor == null) {
            conn.sendTCP(new InfoMessage("Edit error: not logged in."));
            return;
        }
        switch (req.getType()) {
            case PUBLIC: {
                ChatMessage cm = publicMessages.get(req.getId());
                if (cm == null) {
                    conn.sendTCP(new InfoMessage("Edit error: public message not found."));
                    return;
                }
                if (!cm.getUser().equals(editor)) {
                    conn.sendTCP(new InfoMessage("Edit error: not owner of this public message."));
                    return;
                }
                cm.setTxt(req.getNewText());
                cm.setEdited(true);
                for (Connection c : userConnectionMap.values()) {
                    if (c.isConnected()) c.sendTCP(cm);
                }
                break;
            }
            case PM: {
                PrivateMessage pm = privateMessages.get(req.getId());
                if (pm == null) {
                    conn.sendTCP(new InfoMessage("Edit error: private message not found."));
                    return;
                }
                if (!pm.getFrom().equals(editor)) {
                    conn.sendTCP(new InfoMessage("Edit error: not owner of this private message."));
                    return;
                }
                pm.setTxt(req.getNewText());
                pm.setEdited(true);
                Connection toConn = userConnectionMap.get(pm.getTo());
                Connection fromConn = userConnectionMap.get(pm.getFrom());
                if (toConn != null && toConn.isConnected()) toConn.sendTCP(pm);
                if (fromConn != null && fromConn.isConnected()) fromConn.sendTCP(pm);
                break;
            }
            case MC: {
                MulticastMessage mm = multicastMessages.get(req.getId());
                if (mm == null) {
                    conn.sendTCP(new InfoMessage("Edit error: multicast message not found."));
                    return;
                }
                if (!mm.getFrom().equals(editor)) {
                    conn.sendTCP(new InfoMessage("Edit error: not owner of this multicast message."));
                    return;
                }

                String targetUser = req.getOtherUser();
                if (targetUser != null && !targetUser.trim().isEmpty()) {
                    java.util.List<String> single = new java.util.ArrayList<>();
                    single.add(targetUser);

                    MulticastMessage copy = new MulticastMessage(mm.getFrom(), single, req.getNewText());
                    copy.setId(mm.getId());
                    copy.setReply(mm.getReply());
                    copy.setEdited(true);

                    Connection targetConn = userConnectionMap.get(targetUser);
                    Connection fromConn = userConnectionMap.get(mm.getFrom());

                    if (targetConn != null && targetConn.isConnected()) targetConn.sendTCP(copy);
                    if (fromConn != null && fromConn.isConnected()) fromConn.sendTCP(copy);

                } else {
                    mm.setTxt(req.getNewText());
                    mm.setEdited(true);
                    java.util.Set<String> targets = new java.util.HashSet<>(mm.getTo());
                    targets.add(mm.getFrom());
                    for (String u : targets) {
                        Connection c2 = userConnectionMap.get(u);
                        if (c2 != null && c2.isConnected()) c2.sendTCP(mm);
                    }
                }
                break;
            }
            case ROOM: {
                String roomName = req.getRoom();
                if (roomName == null || roomName.isEmpty()) {
                    conn.sendTCP(new InfoMessage("Edit error: missing room."));
                    return;
                }
                Room room = rooms.get(roomName);
                if (room == null) {
                    conn.sendTCP(new InfoMessage("Edit error: room #" + roomName + " does not exist."));
                    return;
                }
                if (!room.isMember(editor)) {
                    conn.sendTCP(new InfoMessage("Edit error: not member of #" + roomName));
                    return;
                }
                MessageRecord rec = room.editMessage(req.getId(), editor, req.getNewText());
                if (rec == null) {
                    conn.sendTCP(new InfoMessage("Edit error: message not found or not owned by you."));
                    return;
                }
                RoomChatMessage editedOut = new RoomChatMessage(rec.getRoom(), rec.getFrom(), rec.getText());
                editedOut.setId(rec.getId());
                editedOut.setTimestamp(System.currentTimeMillis());
                editedOut.setReply(rec.getReply());
                editedOut.setEdited(true);
                for (String member : room.members) {
                    Connection c = userConnectionMap.get(member);
                    if (c != null && c.isConnected()) c.sendTCP(editedOut);
                }
                break;
            }
        }
    }


    String[] getAllUsers() {
        return userConnectionMap.keySet().toArray(new String[0]);
    }

    void newUserLogged(Login loginMessage, Connection conn) {
        userConnectionMap.put(loginMessage.getUserName(), conn);
        connectionUserMap.put(conn, loginMessage.getUserName());
        showTextToAll("User " + loginMessage.getUserName() + " has connected!", conn);
    }

    private void showTextToAll(String txt, Connection exception) {
        System.out.println(txt);
        for (Connection conn : userConnectionMap.values()) {
            if (conn.isConnected() && conn != exception)
                conn.sendTCP(new InfoMessage(txt));
        }
    }

    public void start() throws IOException {
        server.start();
        server.bind(portNumber);
        if (thread == null) {
            thread = new Thread(this);
            thread.start();
        }
    }

    public void stop() {
        running = false;
        Thread stopThread = thread;
        thread = null;
        try { server.stop(); } catch (Exception ignore) {}
        if (stopThread != null) stopThread.interrupt();
    }

    @Override
    public void run() {
        running = true;
        while (running) {
            try { Thread.sleep(5000); } catch (InterruptedException e) { /* ignore */ }
        }
    }

    public static void main(String[] args) {
        if (args.length != 1) {
            System.err.println("Usage: java -cp \"bin;lib\\kryonet-2.21-all.jar\" rs.raf.pds.v4.z5.ChatServer <port>");
            System.out.println("Recommended port number is 54555");
            System.exit(1);
        }
        int portNumber = Integer.parseInt(args[0]);
        try {
            ChatServer chatServer = new ChatServer(portNumber);
            chatServer.start();
            chatServer.thread.join();
        } catch (InterruptedException | IOException e) {
            e.printStackTrace();
        }
    }
}