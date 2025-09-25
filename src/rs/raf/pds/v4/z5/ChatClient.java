package rs.raf.pds.v4.z5;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.*;
import java.util.stream.Collectors;

import com.esotericsoftware.kryonet.Client;
import com.esotericsoftware.kryonet.Connection;
import com.esotericsoftware.kryonet.Listener;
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
import rs.raf.pds.v4.z5.messages.ReplyMeta;
import rs.raf.pds.v4.z5.messages.ReplyScope;
import rs.raf.pds.v4.z5.messages.RoomChatMessage;
import rs.raf.pds.v4.z5.messages.WhoRequest;
import rs.raf.pds.v4.z5.rpc.ChatRoomService;


public class ChatClient implements Runnable {

    public static int DEFAULT_CLIENT_READ_BUFFER_SIZE = 1000000;
    public static int DEFAULT_CLIENT_WRITE_BUFFER_SIZE = 1000000;

    private volatile Thread thread = null;
    volatile boolean running = false;

    final Client client;
    final String hostName;
    final int portNumber;
    final String userName;

    private ChatRoomService chatRoomRpc;
    private final Map<String, Long> oldestShownPerRoom = new HashMap<>();

    public ChatClient(String hostName, int portNumber, String userName) {
        this.client = new Client(DEFAULT_CLIENT_WRITE_BUFFER_SIZE, DEFAULT_CLIENT_READ_BUFFER_SIZE);
        this.hostName = hostName;
        this.portNumber = portNumber;
        this.userName = userName;
        KryoUtil.registerKryoClasses(client.getKryo());
        registerListener();
    }

    private void registerListener() {
        client.addListener(new Listener() {
            @Override
            public void connected(Connection connection) {
                chatRoomRpc = ObjectSpace.getRemoteObject(client, ChatRoomService.OBJECT_ID, ChatRoomService.class);
                client.sendTCP(new Login(userName));
            }

            @Override
            public void received(Connection connection, Object object) {
                if (object instanceof ChatMessage) {
                    showChatMessage((ChatMessage) object);
                    return;
                }
                if (object instanceof PrivateMessage) {
                    showPrivateMessage((PrivateMessage) object);
                    return;
                }
                if (object instanceof MulticastMessage) {
                    showMulticastMessage((MulticastMessage) object);
                    return;
                }
                if (object instanceof RoomChatMessage) {
                    showRoomMessage((RoomChatMessage) object);
                    return;
                }
                if (object instanceof ListUsers) {
                    showOnlineUsers(((ListUsers) object).getUsers());
                    return;
                }
                if (object instanceof InfoMessage) {
                    showMessage("Server:" + ((InfoMessage) object).getTxt());
                }
            }

            @Override
            public void disconnected(Connection connection) {
                showMessage("Prekinuta veza sa serverom.");
            }
        });
    }

    private void printReplyPrefix(ReplyMeta r) {
        if (r == null) return;
        String who = r.getOriginalFrom() != null ? r.getOriginalFrom() : "?";
        String ex = r.getOriginalExcerpt() != null ? r.getOriginalExcerpt() : "";
        switch (r.getScope()) {
            case ROOM:
                String idStr = (r.getReplyToMessageId() != null) ? (" id=" + r.getReplyToMessageId()) : "";
                System.out.println("↪︎ reply to #" + r.getRoom() + idStr + " from " + who + (ex.isEmpty() ? "" : (" — \"" + ex + "\"")));
                break;
            case PM:
                System.out.println("↪︎ reply to @" + who + (ex.isEmpty() ? "" : (" — \"" + ex + "\"")));
                break;
            case MC:
                System.out.println("↪︎ reply to [group]" + (ex.isEmpty() ? "" : (" — \"" + ex + "\"")));
                break;
            case PUBLIC:
            default:
                System.out.println("↪︎ reply" + (ex.isEmpty() ? "" : (": \"" + ex + "\"")));
                break;
        }
    }

    private void showChatMessage(ChatMessage chatMessage) {
        printReplyPrefix(chatMessage.getReply());
        String editedTag = chatMessage.isEdited() ? " [edited]" : "";
        System.out.println(chatMessage.getUser() + ": " + chatMessage.getTxt() + " (id=" + chatMessage.getId() + ")" + editedTag);
    }

    private void showPrivateMessage(PrivateMessage pm) {
        printReplyPrefix(pm.getReply());
        String editedTag = pm.isEdited() ? " [edited]" : "";
        if (userName.equals(pm.getTo())) {
            System.out.println("[PM] " + pm.getFrom() + " -> you: " + pm.getTxt() + " (id=" + pm.getId() + ")" + editedTag);
        } else if (userName.equals(pm.getFrom())) {
            System.out.println("[PM to " + pm.getTo() + "] " + pm.getTxt() + " (id=" + pm.getId() + ")" + editedTag);
        }
    }

    private void showMulticastMessage(MulticastMessage mm) {
        printReplyPrefix(mm.getReply());
        String editedTag = mm.isEdited() ? " [edited]" : "";
        boolean iAmRecipient = mm.getTo() != null && mm.getTo().contains(userName);
        String idStr = " (id=" + mm.getId() + ")" + editedTag;
        if (iAmRecipient) {
            System.out.println("[MC] " + mm.getFrom() + " -> group: " + mm.getTxt() + idStr);
        } else if (userName.equals(mm.getFrom())) {
            String targets = String.join(",", mm.getTo());
            System.out.println("[MC to " + targets + "] " + mm.getTxt() + idStr);
        }
    }

    private void showRoomMessage(RoomChatMessage rm) {
        printReplyPrefix(rm.getReply());
        String editedTag = rm.isEdited() ? " [edited]" : "";
        System.out.println("[#" + rm.getRoom() + "] " + rm.getFrom() + ": " + rm.getTxt() + " (id=" + rm.getId() + ")" + editedTag);
        oldestShownPerRoom.merge(rm.getRoom(), rm.getId(), Math::min);
    }

    private void showMessage(String txt) {
        System.out.println(txt);
    }

    private void showOnlineUsers(String[] users) {
        System.out.print("Server:");
        for (int i = 0; i < users.length; i++) {
            System.out.print(users[i]);
            System.out.print(i == users.length - 1 ? "\n" : ", ");
        }
    }

    public void start() throws IOException {
        client.start();
        connect();
        if (thread == null) {
            thread = new Thread(this);
            thread.start();
        }
    }

    public void stop() {
        Thread stopThread = thread;
        thread = null;
        running = false;
        if (stopThread != null) stopThread.interrupt();
        client.close();
    }

    public void connect() throws IOException {
        client.connect(10000, hostName, portNumber);
    }

    @Override
    public void run() {
        try (BufferedReader stdIn = new BufferedReader(new InputStreamReader(System.in))) {
            String userInput;
            running = true;
            while (running) {
                userInput = stdIn.readLine();
                if (userInput == null || "BYE".equalsIgnoreCase(userInput)) {
                    running = false;
                } else if ("WHO".equalsIgnoreCase(userInput)) {
                    client.sendTCP(new WhoRequest());
                } else if (userInput.startsWith("/reply ")) {
                    handleReplyCommand(userInput.substring(7).trim());
                } else if (userInput.startsWith("/edit ")) {
                    handleEditCommand(userInput.substring(6).trim());
                } else if (userInput.startsWith("@")) {
                    int sp = userInput.indexOf(' ');
                    if (sp <= 1 || sp == userInput.length() - 1) {
                        showMessage("Format: @korisnik poruka ili @u1,@u2 poruka");
                    } else {
                        String header = userInput.substring(1, sp).trim();
                        String text = userInput.substring(sp + 1);
                        if (header.contains(",")) {
                            List<String> to = Arrays.stream(header.split(","))
                                    .map(String::trim)
                                    .filter(s -> !s.isEmpty())
                                    .collect(Collectors.toList());
                            if (to.isEmpty()) {
                                showMessage("Greška: prazna lista primaoca.");
                            } else {
                                MulticastMessage mm = new MulticastMessage(userName, to, text);
                                client.sendTCP(mm);
                            }
                        } else {
                            PrivateMessage pm = new PrivateMessage(userName, header, text);
                            client.sendTCP(pm);
                        }
                    }
                } else if (userInput.startsWith("#")) {
                    int sp = userInput.indexOf(' ');
                    if (sp <= 1 || sp == userInput.length() - 1) {
                        showMessage("Format: #room tekst");
                    } else {
                        String room = userInput.substring(1, sp).trim();
                        String text = userInput.substring(sp + 1);
                        client.sendTCP(new RoomChatMessage(room, userName, text));
                    }
                } else if (userInput.startsWith("/rooms")) {
                    if (chatRoomRpc == null) { showMessage("RPC not ready."); continue; }
                    List<String> rooms = chatRoomRpc.listRooms();
                    if (rooms.isEmpty()) showMessage("Nema soba.");
                    else showMessage("Sobe: " + String.join(", ", rooms));
                } else if (userInput.startsWith("/room ")) {
                    if (!client.isConnected()) { showMessage("Nisi konektovan na server."); continue; }
                    if (chatRoomRpc == null) { showMessage("RPC not ready."); continue; }
                    handleRoomCommand(userInput.substring(6).trim());
                } else {
                    ChatMessage message = new ChatMessage(userName, userInput);
                    client.sendTCP(message);
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            running = false;
            System.out.println("CLIENT SE DISCONNECTUJE");
            client.close();
        }
    }

    private void handleReplyCommand(String arg) {
        try {
            if (arg.startsWith("pub ")) {
                String rest = arg.substring(4).trim();
                String[] parts = splitExcerptAndMessage(rest);
                ReplyMeta meta = new ReplyMeta(ReplyScope.PUBLIC, null, null, null, parts[0], null);
                ChatMessage cm = new ChatMessage(userName, parts[1]);
                cm.setReply(meta);
                client.sendTCP(cm);
                return;
            }
            if (arg.startsWith("pm ")) {
                String rest = arg.substring(3).trim();
                int sp = rest.indexOf(' ');
                if (sp <= 0) { showMessage("Format: /reply pm @user <excerpt> -- <poruka>"); return; }
                String user = rest.substring(0, sp).trim();
                String payload = rest.substring(sp + 1).trim();
                String[] parts = splitExcerptAndMessage(payload);
                String to = user.startsWith("@") ? user.substring(1) : user;
                ReplyMeta meta = new ReplyMeta(ReplyScope.PM, null, null, to, parts[0], null);
                PrivateMessage pm = new PrivateMessage(userName, to, parts[1]);
                pm.setReply(meta);
                client.sendTCP(pm);
                return;
            }
            if (arg.startsWith("mc ")) {
                String rest = arg.substring(3).trim();
                int sp = rest.indexOf(' ');
                if (sp <= 0) { showMessage("Format: /reply mc u1,u2 <excerpt> -- <poruka>"); return; }
                String usersStr = rest.substring(0, sp).trim();
                String payload = rest.substring(sp + 1).trim();
                String[] parts = splitExcerptAndMessage(payload);
                List<String> to = Arrays.stream(usersStr.split(","))
                        .map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());
                if (to.isEmpty()) { showMessage("Lista primaoca je prazna."); return; }
                ReplyMeta meta = new ReplyMeta(ReplyScope.MC, null, null, null, parts[0], null);
                MulticastMessage mm = new MulticastMessage(userName, to, parts[1]);
                mm.setReply(meta);
                client.sendTCP(mm);
                return;
            }
            if (arg.startsWith("room ")) {
                String rest = arg.substring(5).trim();
                String[] toks = rest.split("\\s+", 3);
                if (toks.length < 3) { showMessage("Format: /reply room <room> <id> <excerpt> -- <poruka>"); return; }
                String room = toks[0];
                Long id;
                try { id = Long.parseLong(toks[1]); } catch (NumberFormatException nfe) { showMessage("Neispravan id."); return; }
                String payload = toks[2];
                String[] parts = splitExcerptAndMessage(payload);
                ReplyMeta meta = new ReplyMeta(ReplyScope.ROOM, room, id, null, parts[0], null);
                RoomChatMessage rcm = new RoomChatMessage(room, this.userName, parts[1]);
                rcm.setReply(meta);
                client.sendTCP(rcm);
                return;
            }
            showMessage("Nepoznata /reply komanda. Dostupno: pub | pm | mc | room");
        } catch (Exception ex) {
            showMessage("Reply error: " + ex.getMessage());
        }
    }

    private void handleEditCommand(String arg) {
        try {
            if (arg.startsWith("public ")) {
                String rest = arg.substring(7).trim();
                int sp = rest.indexOf(' ');
                if (sp <= 0) { showMessage("Format: /edit public <id> <new text>"); return; }
                long id = Long.parseLong(rest.substring(0, sp));
                String newText = rest.substring(sp + 1);
                client.sendTCP(new EditMessageRequest(EditMessageRequest.MType.PUBLIC, id, newText));
                return;
            }
            if (arg.startsWith("pm ")) {
                String rest = arg.substring(3).trim();
                int sp = rest.indexOf(' ');
                if (sp <= 0) { showMessage("Format: /edit pm <id> <new text>"); return; }
                long id = Long.parseLong(rest.substring(0, sp));
                String newText = rest.substring(sp + 1);
                client.sendTCP(new EditMessageRequest(EditMessageRequest.MType.PM, id, newText));
                return;
            }
            if (arg.startsWith("mc ")) {
                String rest = arg.substring(3).trim();
                int sp = rest.indexOf(' ');
                if (sp <= 0) { showMessage("Format: /edit mc <id> <new text>"); return; }
                long id = Long.parseLong(rest.substring(0, sp));
                String newText = rest.substring(sp + 1);
                client.sendTCP(new EditMessageRequest(EditMessageRequest.MType.MC, id, newText));
                return;
            }
            if (arg.startsWith("room ")) {
                String rest = arg.substring(5).trim();
                String[] toks = rest.split("\\s+", 3);
                if (toks.length < 3) { showMessage("Format: /edit room <room> <id> <new text>"); return; }
                String room = toks[0];
                long id = Long.parseLong(toks[1]);
                String newText = toks[2];
                client.sendTCP(new EditMessageRequest(EditMessageRequest.MType.ROOM, id, newText, room));
                return;
            }
            if (arg.startsWith("legacy-room ")) {
                String rest = arg.substring("legacy-room ".length()).trim();
                String[] toks = rest.split("\\s+", 3);
                if (toks.length < 3) { showMessage("Format: /edit legacy-room <room> <id> <new text>"); return; }
                String room = toks[0];
                long id = Long.parseLong(toks[1]);
                String newText = toks[2];
                client.sendTCP(new EditRoomRequest(room, id, newText));
                return;
            }
            showMessage("Nepoznata /edit komanda. Dostupno: public|pm|mc|room");
        } catch (Exception ex) {
            showMessage("Edit error: " + ex.getMessage());
        }
    }

    private String[] splitExcerptAndMessage(String s) {
        String sep = " -- ";
        int i = s.indexOf(sep);
        String excerpt, msg;
        if (i >= 0) {
            excerpt = s.substring(0, i).trim();
            msg = s.substring(i + sep.length()).trim();
        } else {
            excerpt = null;
            msg = s;
        }
        if (excerpt != null && excerpt.length() > 160) excerpt = excerpt.substring(0, 160) + "…";
        return new String[]{excerpt, msg};
    }

    private void handleRoomCommand(String arg) {
        try {
            if (arg.startsWith("create ")) {
                String name = arg.substring("create ".length()).trim();
                chatRoomRpc.createRoom(name, userName);
                showMessage("Kreirana soba #" + name + " (auto-join)");
                return;
            }
            if (arg.startsWith("join ")) {
                String name = arg.substring("join ".length()).trim();
                List<MessageRecord> last = chatRoomRpc.joinRoom(name, userName, 10);
                if (last != null) printHistory(name, last);
                return;
            }
            if (arg.startsWith("invite ")) {
                String rest = arg.substring("invite ".length()).trim();
                int sp = rest.indexOf(' ');
                if (sp <= 0) { showMessage("Format: /room invite <room> user1,user2"); return; }
                String room = rest.substring(0, sp).trim();
                String usersStr = rest.substring(sp + 1).trim();
                List<String> users = Arrays.stream(usersStr.split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .map(s -> s.startsWith("@") ? s.substring(1) : s)
                        .collect(Collectors.toList());
                chatRoomRpc.invite(room, users, userName);
                showMessage("Invite poslati: " + String.join(", ", users));
                return;
            }
            if (arg.startsWith("more ")) {
                String rest = arg.substring("more ".length()).trim();
                String[] parts = rest.split("\\s+");
                if (parts.length < 1) { showMessage("Format: /room more <room> [n]"); return; }
                String room = parts[0];
                int n = 10;
                if (parts.length >= 2) {
                    try { n = Integer.parseInt(parts[1]); } catch (NumberFormatException ignore) {}
                }
                Long before = oldestShownPerRoom.get(room);
                if (before == null) before = Long.MAX_VALUE;
                List<MessageRecord> older = chatRoomRpc.fetchBefore(room, before, n);
                if (older == null || older.isEmpty()) showMessage("Nema starijih poruka za #" + room);
                else printHistory(room, older);
                return;
            }
            if (arg.startsWith("last ")) {
                String rest = arg.substring("last ".length()).trim();
                String[] parts = rest.split("\\s+");
                if (parts.length < 1) { showMessage("Format: /room last <room> [n]"); return; }
                String room = parts[0];
                int n = 10;
                if (parts.length >= 2) {
                    try { n = Integer.parseInt(parts[1]); } catch (NumberFormatException ignore) {}
                }
                List<MessageRecord> last = chatRoomRpc.fetchBefore(room, Long.MAX_VALUE, n);
                if (last == null || last.isEmpty()) showMessage("Nema poruka u #" + room);
                else printHistory(room, last);
                return;
            }
            showMessage("Nepoznata komanda. Dostupno: create|join|invite|more|last");
        } catch (Exception e) {
            showMessage("RPC error: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void printHistory(String room, List<MessageRecord> list) {
        if (list == null || list.isEmpty()) {
            showMessage("Nema poruka za #" + room);
            return;
        }
        long minId = Long.MAX_VALUE;
        for (MessageRecord mr : list) {
            if (mr.getReply() != null) {
                String who = mr.getReply().getOriginalFrom() != null ? mr.getReply().getOriginalFrom() : "";
                String ex = mr.getReply().getOriginalExcerpt() != null ? mr.getReply().getOriginalExcerpt() : "";
                String idStr = mr.getReply().getReplyToMessageId() != null ? (" id=" + mr.getReply().getReplyToMessageId()) : "";
                System.out.println("↪︎ reply to #" + room + idStr + (who.isEmpty() ? "" : (" from " + who)) + (ex.isEmpty() ? "" : (" — \"" + ex + "\"")));
            }
            String editedTag = mr.isEdited() ? " [edited]" : "";
            System.out.println("[#" + room + "] " + mr.getFrom() + ": " + mr.getText() + " (id=" + mr.getId() + ")" + editedTag);
            if (mr.getId() < minId) minId = mr.getId();
        }
        if (minId != Long.MAX_VALUE) oldestShownPerRoom.put(room, minId);
    }

    public static void main(String[] args) {
        if (args.length != 3) {
            System.err.println("Usage: java -cp \"bin;lib\\kryonet-2.21-all.jar\" rs.raf.pds.v4.z5.ChatClient <host> <port> <username>");
            System.out.println("Recommended port number is 54555");
            System.exit(1);
        }
        String hostName = args[0];
        int portNumber = Integer.parseInt(args[1]);
        String userName = args[2];
        try {
            ChatClient chatClient = new ChatClient(hostName, portNumber, userName);
            chatClient.start();
        } catch (IOException e) {
            e.printStackTrace();
            System.err.println("Error:" + e.getMessage());
            System.exit(-1);
        }
    }
}