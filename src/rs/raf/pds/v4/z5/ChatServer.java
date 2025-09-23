package rs.raf.pds.v4.z5;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

import com.esotericsoftware.kryonet.Connection;
import com.esotericsoftware.kryonet.Listener;
import com.esotericsoftware.kryonet.Server;
import com.esotericsoftware.kryonet.rmi.ObjectSpace;

import rs.raf.pds.v4.z5.messages.ChatMessage;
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

public class ChatServer implements Runnable{

    private volatile Thread thread = null;
    volatile boolean running = false;

    final Server server;
    final int portNumber;

    final ConcurrentMap<String, Connection> userConnectionMap = new ConcurrentHashMap<>();
    final ConcurrentMap<Connection, String> connectionUserMap = new ConcurrentHashMap<>();

    // Sobe i istorija poruka u sobama
    final ConcurrentMap<String, Room> rooms = new ConcurrentHashMap<>();

    // Držimo RMI ObjectSpace per-connection da ga ne pokupi GC
    final ConcurrentMap<Connection, ObjectSpace> rmiSpaces = new ConcurrentHashMap<>();

    // globalni ID poruka
    private final AtomicLong nextId = new AtomicLong(1);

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
            public void received (Connection connection, Object object) {
                if (object instanceof Login) {
                    Login login = (Login)object;
                    newUserLogged(login, connection);
                    connection.sendTCP(new InfoMessage("Hello "+login.getUserName()));
                    return;
                }
                
                if (object instanceof ChatMessage) {
                    ChatMessage chatMessage = (ChatMessage)object;
                    System.out.println(chatMessage.getUser()+":"+chatMessage.getTxt());
                    broadcastChatMessage(chatMessage, connection); 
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

                // NOVO: edit poruke u sobi
                if (object instanceof EditRoomRequest) {
                    handleEditRoomRequest(connection, (EditRoomRequest) object);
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
                    showTextToAll(user+" has disconnected!", connection);
                }
            }
        });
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
            senderConn.sendTCP(new InfoMessage("User '"+to+"' is not online."));
            return;
        }
        long id = nextId.getAndIncrement();
        PrivateMessage deliver = new PrivateMessage(from, to, pm.getTxt());
        deliver.setId(id);
        deliver.setReply(pm.getReply()); // PROPAGATE REPLY

        target.sendTCP(deliver);

        PrivateMessage echo = new PrivateMessage(from, to, pm.getTxt());
        echo.setId(id);
        echo.setReply(pm.getReply()); // PROPAGATE REPLY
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
        List<String> missing = new ArrayList<>();
        for (String u : toList) {
            String uname = (u != null && u.startsWith("@")) ? u.substring(1) : u;
            Connection c = userConnectionMap.get(uname);
            if (c != null && c.isConnected()) {
                MulticastMessage deliver = new MulticastMessage(from, toList, mm.getTxt());
                deliver.setId(id);
                deliver.setReply(mm.getReply()); // PROPAGATE REPLY
                c.sendTCP(deliver);
            } else {
                missing.add(uname);
            }
        }
        MulticastMessage echo = new MulticastMessage(from, toList, mm.getTxt());
        echo.setId(id);
        echo.setReply(mm.getReply()); // PROPAGATE REPLY
        senderConn.sendTCP(echo);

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
            if (c != null && c.isConnected()) {
                c.sendTCP(out);
            }
        }
    }

    // NOVO: Edit u sobi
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

        // Emituj svima novi sadržaj sa edited flag-om
        RoomChatMessage editedOut = new RoomChatMessage(updated.getRoom(), updated.getFrom(), updated.getText());
        editedOut.setId(updated.getId());
        editedOut.setTimestamp(System.currentTimeMillis()); // ili updated.getEditedAt()
        editedOut.setReply(updated.getReply());
        editedOut.setEdited(true);

        for (String member : room.members) {
            Connection c = userConnectionMap.get(member);
            if (c != null && c.isConnected()) {
                c.sendTCP(editedOut);
            }
        }
        conn.sendTCP(new InfoMessage("Edited message id=" + updated.getId() + " in #" + updated.getRoom()));
    }

    String[] getAllUsers() {
        String[] users = new String[userConnectionMap.size()];
        int i=0;
        for (String user: userConnectionMap.keySet()) {
            users[i] = user;
            i++;
        }
        return users;
    }

    void newUserLogged(Login loginMessage, Connection conn) {
        userConnectionMap.put(loginMessage.getUserName(), conn);
        connectionUserMap.put(conn, loginMessage.getUserName());
        showTextToAll("User "+loginMessage.getUserName()+" has connected!", conn);
    }

    private void broadcastChatMessage(ChatMessage message, Connection exception) {
        for (Connection conn: userConnectionMap.values()) {
            if (conn.isConnected() && conn != exception)
                conn.sendTCP(message);
        }
    }

    private void showTextToAll(String txt, Connection exception) {
        System.out.println(txt);
        for (Connection conn: userConnectionMap.values()) {
            if (conn.isConnected() && conn != exception)
                conn.sendTCP(new InfoMessage(txt));
        }
    }

    public void start() throws IOException {
        server.start();
        server.bind(portNumber); // TCP only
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
        while(running) {
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) { /* ignore */ }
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
        } catch (InterruptedException e) {
            e.printStackTrace();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}