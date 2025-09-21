package rs.raf.pds.v4.z5;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

import javax.swing.*;

import com.esotericsoftware.kryonet.Client;
import com.esotericsoftware.kryonet.Connection;
import com.esotericsoftware.kryonet.Listener;
import com.esotericsoftware.kryonet.rmi.ObjectSpace;

import rs.raf.pds.v4.z5.messages.ChatMessage;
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

public class ChatClientGUI extends JFrame {

    // UI
    // "All" tab area
    private final JTextArea logArea = new JTextArea();

    // Tabovi za razgovore
    private final JTabbedPane chatsTabbed = new JTabbedPane();
    // Mapiranje ključ->text area za svaki razgovor/tab
    private final Map<String, JTextArea> tabAreas = new LinkedHashMap<>();

    private final JTextField inputField = new JTextField();
    private final JButton sendBtn = new JButton("Send");

    private final JTextField hostField = new JTextField("localhost");
    private final JTextField portField = new JTextField("54555");
    private final JTextField userField = new JTextField("user");

    private final JButton connectBtn = new JButton("Connect");
    private final JButton disconnectBtn = new JButton("Disconnect");
    private final JButton whoBtn = new JButton("WHO");
    private final JButton roomsBtn = new JButton("/rooms");

    private final JTextField roomField = new JTextField();          // za create/join/last/more
    private final JButton createRoomBtn = new JButton("/room create");
    private final JButton joinRoomBtn = new JButton("/room join");
    private final JButton lastBtn = new JButton("/room last");
    private final JButton moreBtn = new JButton("/room more");

    private final JTextField inviteUsersField = new JTextField();   // "pera,mika"
    private final JButton inviteBtn = new JButton("/room invite");

    private final DefaultListModel<String> onlineModel = new DefaultListModel<>();
    private final JList<String> onlineList = new JList<>(onlineModel);

    // Message mode (Public, Private, Multicast, Room)
    private final JComboBox<String> modeCombo = new JComboBox<>(new String[] { "Public", "Private", "Multicast", "Room" });
    private final JPanel modeCardPanel = new JPanel();
    private final CardLayout modeCards = new CardLayout();

    // Mode-specific input fields
    private final JTextField pmToField = new JTextField();       // Private
    private final JTextField mcToField = new JTextField();       // Multicast (comma-separated)
    private final JTextField roomSendField = new JTextField();   // Room (for sending messages)

    // Networking
    private Client client;
    private ChatRoomService chatRoomRpc;
    private final Map<String, Long> oldestShownPerRoom = new HashMap<>();

    // Tab keys
    private static final String TAB_ALL = "ALL";
    private static final String TAB_PUBLIC = "PUBLIC";

    public ChatClientGUI() {
        super("Chat Client GUI");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1100, 740));
        buildUI();
        wireActions();
        setLocationRelativeTo(null);
    }

    private String roomKey(String room) {
        return "ROOM:" + room;
    }
    private String roomTitle(String room) {
        return "Room #" + room;
    }
    private String pmKey(String other) {
        return "PM:" + other;
    }
    private String pmTitle(String other) {
        return "PM @" + other;
    }
    private String mcKey(Collection<String> users) {
        // Normalizuj listu korisnika da ključ bude stabilan
        List<String> sorted = new ArrayList<>(users);
        sorted.replaceAll(String::trim);
        sorted.removeIf(String::isEmpty);
        Collections.sort(sorted, String.CASE_INSENSITIVE_ORDER);
        return "MC:" + String.join(",", sorted);
    }
    private String mcTitle(Collection<String> users) {
        List<String> sorted = new ArrayList<>(users);
        sorted.replaceAll(String::trim);
        sorted.removeIf(String::isEmpty);
        Collections.sort(sorted, String.CASE_INSENSITIVE_ORDER);
        return "MC [" + String.join(",", sorted) + "]";
    }

    private void buildUI() {
        // Top bar: host/port/user + connect controls
        JPanel top = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4, 4, 4, 4);
        gc.gridy = 0;

        gc.gridx = 0; top.add(new JLabel("Host:"), gc);
        gc.gridx = 1; hostField.setColumns(12); top.add(hostField, gc);

        gc.gridx = 2; top.add(new JLabel("Port:"), gc);
        gc.gridx = 3; portField.setColumns(6); top.add(portField, gc);

        gc.gridx = 4; top.add(new JLabel("User:"), gc);
        gc.gridx = 5; userField.setColumns(10); top.add(userField, gc);

        gc.gridx = 6; top.add(connectBtn, gc);
        gc.gridx = 7; top.add(disconnectBtn, gc);

        // Desno: online users
        JPanel right = new JPanel(new BorderLayout(4, 4));
        right.add(new JLabel("Online users"), BorderLayout.NORTH);
        right.add(new JScrollPane(onlineList), BorderLayout.CENTER);
        right.setPreferredSize(new Dimension(220, 480));

        // Komande: WHO, /rooms
        JPanel cmds1 = new JPanel(new GridBagLayout());
        GridBagConstraints c1 = new GridBagConstraints();
        c1.insets = new Insets(4, 4, 4, 4);
        c1.gridy = 0;
        c1.gridx = 0; cmds1.add(whoBtn, c1);
        c1.gridx = 1; cmds1.add(roomsBtn, c1);

        // Rooms controls: room name + create/join/last/more
        JPanel cmds2 = new JPanel(new GridBagLayout());
        GridBagConstraints c2 = new GridBagConstraints();
        c2.insets = new Insets(4, 4, 4, 4);
        c2.gridy = 0;
        c2.gridx = 0; cmds2.add(new JLabel("Room:"), c2);
        c2.gridx = 1; roomField.setColumns(12); cmds2.add(roomField, c2);
        c2.gridx = 2; cmds2.add(createRoomBtn, c2);
        c2.gridx = 3; cmds2.add(joinRoomBtn, c2);
        c2.gridx = 4; cmds2.add(lastBtn, c2);
        c2.gridx = 5; cmds2.add(moreBtn, c2);

        // Invite controls
        JPanel cmds3 = new JPanel(new GridBagLayout());
        GridBagConstraints c3 = new GridBagConstraints();
        c3.insets = new Insets(4, 4, 4, 4);
        c3.gridy = 0;
        c3.gridx = 0; cmds3.add(new JLabel("Invite users (comma):"), c3);
        c3.gridx = 1; inviteUsersField.setColumns(16); cmds3.add(inviteUsersField, c3);
        c3.gridx = 2; cmds3.add(inviteBtn, c3);

        // Mode panel (za slanje)
        JPanel modePanel = new JPanel(new BorderLayout(6, 6));
        JPanel modeHeader = new JPanel(new GridBagLayout());
        GridBagConstraints mh = new GridBagConstraints();
        mh.insets = new Insets(4, 4, 4, 4);
        mh.gridy = 0;
        mh.gridx = 0; modeHeader.add(new JLabel("Message mode:"), mh);
        mh.gridx = 1; modeHeader.add(modeCombo, mh);

        modeCardPanel.setLayout(modeCards);

        // Public card
        JPanel publicCard = new JPanel(new BorderLayout());
        publicCard.add(new JLabel("Public: no extra fields"), BorderLayout.WEST);

        // Private card
        JPanel privateCard = new JPanel(new GridBagLayout());
        GridBagConstraints pc = new GridBagConstraints();
        pc.insets = new Insets(4, 4, 4, 4);
        pc.gridy = 0;
        pc.gridx = 0; privateCard.add(new JLabel("To user:"), pc);
        pc.gridx = 1; pmToField.setColumns(12); privateCard.add(pmToField, pc);

        // Multicast card
        JPanel multicastCard = new JPanel(new GridBagLayout());
        GridBagConstraints mc = new GridBagConstraints();
        mc.insets = new Insets(4, 4, 4, 4);
        mc.gridy = 0;
        mc.gridx = 0; multicastCard.add(new JLabel("To users (comma):"), mc);
        mc.gridx = 1; mcToField.setColumns(20); multicastCard.add(mcToField, mc);

        // Room card (for sending)
        JPanel roomCard = new JPanel(new GridBagLayout());
        GridBagConstraints rc = new GridBagConstraints();
        rc.insets = new Insets(4, 4, 4, 4);
        rc.gridy = 0;
        rc.gridx = 0; roomCard.add(new JLabel("Room:"), rc);
        rc.gridx = 1; roomSendField.setColumns(12); roomCard.add(roomSendField, rc);

        modeCardPanel.add(publicCard, "Public");
        modeCardPanel.add(privateCard, "Private");
        modeCardPanel.add(multicastCard, "Multicast");
        modeCardPanel.add(roomCard, "Room");

        // Prikaži početnu karticu
        modeCards.show(modeCardPanel, "Public");

        modePanel.add(modeHeader, BorderLayout.NORTH);
        modePanel.add(modeCardPanel, BorderLayout.CENTER);

        // Tabovi: inicijalni "All" i "Public"
        logArea.setEditable(false);
        tabAreas.put(TAB_ALL, logArea);
        chatsTabbed.addTab("All", new JScrollPane(logArea));

        JTextArea publicArea = new JTextArea(); publicArea.setEditable(false);
        tabAreas.put(TAB_PUBLIC, publicArea);
        chatsTabbed.addTab("Public", new JScrollPane(publicArea));

        // Sredina: tabs + online users desno
        JPanel mid = new JPanel(new BorderLayout(4, 4));
        mid.add(chatsTabbed, BorderLayout.CENTER);
        mid.add(right, BorderLayout.EAST);

        // Bottom: mode panel + input + send
        JPanel bottom = new JPanel(new BorderLayout(6, 6));
        bottom.add(modePanel, BorderLayout.NORTH);

        JPanel inputRow = new JPanel(new BorderLayout(6, 6));
        inputRow.add(new JLabel("Message:"), BorderLayout.WEST);
        inputRow.add(inputField, BorderLayout.CENTER);
        inputRow.add(sendBtn, BorderLayout.EAST);

        bottom.add(inputRow, BorderLayout.CENTER);

        JPanel left = new JPanel(new BorderLayout(4, 4));
        left.add(cmds1, BorderLayout.NORTH);
        JPanel cmds12 = new JPanel(new BorderLayout(4, 4));
        cmds12.add(cmds2, BorderLayout.NORTH);
        cmds12.add(cmds3, BorderLayout.SOUTH);
        left.add(cmds12, BorderLayout.CENTER);

        getContentPane().setLayout(new BorderLayout(6, 6));
        getContentPane().add(top, BorderLayout.NORTH);
        getContentPane().add(mid, BorderLayout.CENTER);
        getContentPane().add(left, BorderLayout.WEST);
        getContentPane().add(bottom, BorderLayout.SOUTH);
    }

    private void wireActions() {
        connectBtn.addActionListener(e -> connect());
        disconnectBtn.addActionListener(e -> disconnect());

        whoBtn.addActionListener(e -> {
            if (ensureConnected()) client.sendTCP(new WhoRequest());
        });

        roomsBtn.addActionListener(e -> {
            if (!ensureRpc()) return;
            try {
                List<String> rooms = chatRoomRpc.listRooms();
                if (rooms.isEmpty()) {
                    appendLine("Nema soba.");
                } else {
                    appendLine("Sobe: " + String.join(", ", rooms));
                }
            } catch (Exception ex) {
                appendError("RPC /rooms: " + ex.getMessage());
            }
        });

        createRoomBtn.addActionListener(e -> {
            if (!ensureRpc()) return;
            String room = roomField.getText().trim();
            if (room.isEmpty()) { appendLine("Unesi naziv sobe."); return; }
            try {
                appendLine("Šaljem zahtev za kreiranje sobe #" + room + " ...");
                chatRoomRpc.createRoom(room, userField.getText().trim());
            } catch (Exception ex) {
                appendError("RPC create: " + ex.getMessage());
            }
        });

        joinRoomBtn.addActionListener(e -> joinRoomAction(false));
        lastBtn.addActionListener(e -> historyAction(true));
        moreBtn.addActionListener(e -> historyAction(false));

        inviteBtn.addActionListener(e -> {
            if (!ensureRpc()) return;
            String room = roomField.getText().trim();
            if (room.isEmpty()) { appendLine("Unesi naziv sobe."); return; }
            String usersStr = inviteUsersField.getText().trim();
            if (usersStr.isEmpty()) { appendLine("Unesi korisnike (zarezom)."); return; }
            List<String> users = Arrays.stream(usersStr.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(s -> s.startsWith("@") ? s.substring(1) : s)
                    .collect(Collectors.toList());
            try {
                appendLine("Šaljem invite za: " + String.join(", ", users));
                chatRoomRpc.invite(room, users, userField.getText().trim());
            } catch (Exception ex) {
                appendError("RPC invite: " + ex.getMessage());
            }
        });

        // Slanje: Enter ili Send
        inputField.addActionListener(e -> sendFromInput());
        sendBtn.addActionListener(e -> sendFromInput());

        // Menjanje kartica po modu
        modeCombo.addActionListener(e -> {
            String mode = (String) modeCombo.getSelectedItem();
            if (mode != null) modeCards.show(modeCardPanel, mode);
        });

        // Sinhronizuj aktivni tab sa message mode-om
        chatsTabbed.addChangeListener(e -> {
            int idx = chatsTabbed.getSelectedIndex();
            if (idx < 0) return;
            String title = chatsTabbed.getTitleAt(idx);
            if (title.equals("Public")) {
                modeCombo.setSelectedItem("Public");
                modeCards.show(modeCardPanel, "Public");
            } else if (title.startsWith("Room #")) {
                modeCombo.setSelectedItem("Room");
                modeCards.show(modeCardPanel, "Room");
                roomSendField.setText(title.substring("Room #".length()));
            } else if (title.startsWith("PM @")) {
                modeCombo.setSelectedItem("Private");
                modeCards.show(modeCardPanel, "Private");
                pmToField.setText(title.substring("PM @".length()));
            } else if (title.startsWith("MC [") && title.endsWith("]")) {
                modeCombo.setSelectedItem("Multicast");
                modeCards.show(modeCardPanel, "Multicast");
                String inside = title.substring(4, title.length()-1);
                mcToField.setText(inside);
            }
        });
    }

    private void connect() {
        if (client != null && client.isConnected()) {
            appendLine("Već si povezan.");
            return;
        }
        String host = hostField.getText().trim();
        int port;
        try { port = Integer.parseInt(portField.getText().trim()); }
        catch (NumberFormatException ex) { appendLine("Neispravan port."); return; }

        connectBtn.setEnabled(false);

        new Thread(() -> {
            try {
                client = new Client(ChatClient.DEFAULT_CLIENT_WRITE_BUFFER_SIZE, ChatClient.DEFAULT_CLIENT_READ_BUFFER_SIZE);
                KryoUtil.registerKryoClasses(client.getKryo());
                registerListener();
                client.start();
                appendLine(String.format("Connecting to %s:%d ...", host, port));
                client.connect(10000, host, port);
            } catch (IOException ex) {
                appendError("Connect failed: " + ex.getMessage());
                EventQueue.invokeLater(() -> connectBtn.setEnabled(true));
            }
        }, "connector").start();
    }

    private void disconnect() {
        if (client != null) {
            try { client.close(); } catch (Exception ignore) {}
            client.stop();
            client = null;
            chatRoomRpc = null;
            onlineModel.clear();
            appendLine("Disconnected.");
        }
        connectBtn.setEnabled(true);
    }

    private void registerListener() {
        client.addListener(new Listener() {
            @Override
            public void connected(Connection connection) {
                // RMI proxy i login
                chatRoomRpc = ObjectSpace.getRemoteObject(client, ChatRoomService.OBJECT_ID, ChatRoomService.class);
                client.sendTCP(new Login(userField.getText().trim()));
                EventQueue.invokeLater(() -> connectBtn.setEnabled(false));
            }

            @Override
            public void received(Connection connection, Object object) {
                if (object instanceof InfoMessage) {
                    InfoMessage m = (InfoMessage) object;
                    appendToTab(TAB_ALL, "All", "Server:" + m.getTxt());
                    return;
                }
                if (object instanceof ChatMessage) {
                    ChatMessage m = (ChatMessage) object;
                    String me = userField.getText().trim();
                    if (me.equals(m.getUser())) {
                        // Već lokalno ispisano (da izbegnemo duplikat u Public kod pošiljaoca)
                        return;
                    }
                    String line = m.getUser() + ":" + m.getTxt();
                    appendToTab(TAB_ALL, "All", line);
                    appendToTab(TAB_PUBLIC, "Public", line);
                    return;
                }
                if (object instanceof PrivateMessage) {
                    PrivateMessage pm = (PrivateMessage) object;
                    String me = userField.getText().trim();
                    boolean incoming = me.equals(pm.getTo());
                    String other = incoming ? pm.getFrom() : pm.getTo();
                    String key = pmKey(other);
                    String title = pmTitle(other);
                    String line = incoming
                            ? "[PM] " + pm.getFrom() + " -> you: " + pm.getTxt()
                            : "[PM to " + pm.getTo() + "] " + pm.getTxt();
                    appendToTab(TAB_ALL, "All", line);
                    appendToTab(key, title, line);
                    return;
                }
                if (object instanceof MulticastMessage) {
                    MulticastMessage mm = (MulticastMessage) object;
                    String me = userField.getText().trim();
                    boolean iAmRecipient = mm.getTo() != null && mm.getTo().contains(me);
                    String line;
                    if (iAmRecipient) {
                        line = "[MC] " + mm.getFrom() + " -> group: " + mm.getTxt();
                    } else if (me.equals(mm.getFrom())) {
                        String targets = String.join(",", mm.getTo());
                        line = "[MC to " + targets + "] " + mm.getTxt();
                    } else {
                        String targets = (mm.getTo() == null ? "" : String.join(",", mm.getTo()));
                        line = "[MC " + mm.getFrom() + " -> " + targets + "] " + mm.getTxt();
                    }
                    Collection<String> group = (mm.getTo() == null ? Collections.emptyList() : mm.getTo());
                    String key = mcKey(group);
                    String title = mcTitle(group);
                    appendToTab(TAB_ALL, "All", line);
                    appendToTab(key, title, line);
                    return;
                }
                if (object instanceof RoomChatMessage) {
                    RoomChatMessage rm = (RoomChatMessage) object;
                    String line = "[#" + rm.getRoom() + "] " + rm.getFrom() + ": " + rm.getTxt();
                    oldestShownPerRoom.merge(rm.getRoom(), rm.getId(), Math::min);
                    String key = roomKey(rm.getRoom());
                    String title = roomTitle(rm.getRoom());
                    appendToTab(TAB_ALL, "All", line);
                    appendToTab(key, title, line);
                    return;
                }
                if (object instanceof ListUsers) {
                    ListUsers lu = (ListUsers) object;
                    EventQueue.invokeLater(() -> {
                        onlineModel.clear();
                        for (String u : lu.getUsers()) onlineModel.addElement(u);
                    });
                    return;
                }
            }

            @Override
            public void disconnected(Connection connection) {
                appendLine("Disconnected from server.");
                EventQueue.invokeLater(() -> connectBtn.setEnabled(true));
            }
        });
    }

    private void sendFromInput() {
        if (!ensureConnected()) return;
        String text = inputField.getText().trim();
        if (text.isEmpty()) return;

        // Dozvoli komande i dalje kroz isto polje (prioritet)
        if (text.equalsIgnoreCase("WHO")) {
            client.sendTCP(new WhoRequest());
            inputField.setText("");
            return;
        }
        if (text.startsWith("/")) {
            // Prosledi na parser komandi
            try {
                if (!ensureRpc()) return;
                if (text.startsWith("/rooms")) {
                    List<String> rooms = chatRoomRpc.listRooms();
                    appendLine(rooms.isEmpty() ? "Nema soba." : "Sobe: " + String.join(", ", rooms));
                } else if (text.startsWith("/room ")) {
                    handleRoomCommand(text.substring(6).trim());
                } else {
                    appendLine("Nepoznata komanda.");
                }
            } catch (Exception ex) {
                appendError("Send error: " + ex.getMessage());
            } finally {
                inputField.setText("");
            }
            return;
        }

        // Inače, šalji po izabranom “Message mode”
        String me = userField.getText().trim();
        String mode = (String) modeCombo.getSelectedItem();
        try {
            if ("Public".equals(mode)) {
                client.sendTCP(new ChatMessage(me, text));
                String line = me + ":" + text;
                appendToTab(TAB_PUBLIC, "Public", line);
                appendToTab(TAB_ALL, "All", line);
            } else if ("Private".equals(mode)) {
                String to = pmToField.getText().trim();
                if (to.isEmpty()) {
                    int idx = chatsTabbed.getSelectedIndex();
                    if (idx >= 0) {
                        String title = chatsTabbed.getTitleAt(idx);
                        if (title.startsWith("PM @")) {
                            to = title.substring("PM @".length());
                        }
                    }
                }
                if (to.isEmpty()) { appendLine("Unesi primaoca (To user)."); return; }
                client.sendTCP(new PrivateMessage(me, to, text));
            } else if ("Multicast".equals(mode)) {
                String usersStr = mcToField.getText().trim();
                if (usersStr.isEmpty()) {
                    int idx = chatsTabbed.getSelectedIndex();
                    if (idx >= 0) {
                        String title = chatsTabbed.getTitleAt(idx);
                        if (title.startsWith("MC [") && title.endsWith("]")) {
                            usersStr = title.substring(4, title.length()-1);
                        }
                    }
                }
                if (usersStr.isEmpty()) { appendLine("Unesi korisnike (comma)."); return; }
                List<String> to = Arrays.stream(usersStr.split(","))
                        .map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());
                if (to.isEmpty()) { appendLine("Lista primaoca je prazna."); return; }
                client.sendTCP(new MulticastMessage(me, to, text));
            } else if ("Room".equals(mode)) {
                String room = roomSendField.getText().trim();
                if (room.isEmpty()) {
                    int idx = chatsTabbed.getSelectedIndex();
                    if (idx >= 0) {
                        String title = chatsTabbed.getTitleAt(idx);
                        if (title.startsWith("Room #")) {
                            room = title.substring("Room #".length());
                        }
                    }
                }
                if (room.isEmpty()) { appendLine("Unesi naziv sobe (Room)."); return; }
                client.sendTCP(new RoomChatMessage(room, me, text));
            } else {
                client.sendTCP(new ChatMessage(me, text));
            }
        } catch (Exception ex) {
            appendError("Send error: " + ex.getMessage());
        } finally {
            inputField.setText("");
        }
    }

    private void handleRoomCommand(String arg) {
        if (!ensureRpc()) return;
        try {
            if (arg.startsWith("create ")) {
                String name = arg.substring("create ".length()).trim();
                chatRoomRpc.createRoom(name, userField.getText().trim());
                return;
            }
            if (arg.startsWith("join ")) {
                String name = arg.substring("join ".length()).trim();
                List<MessageRecord> last = chatRoomRpc.joinRoom(name, userField.getText().trim(), 10);
                // Otvori tab za sobu čim se pridruži (čak i bez istorije)
                openRoomTab(name);
                if (last != null && !last.isEmpty()) printHistory(name, last);
                else if (last != null) appendToRoom(name, "Nema poruka za #" + name);
                return;
            }
            if (arg.startsWith("invite ")) {
                String rest = arg.substring("invite ".length()).trim();
                int sp = rest.indexOf(' ');
                if (sp <= 0) { appendLine("Format: /room invite <room> user1,user2"); return; }
                String room = rest.substring(0, sp).trim();
                String usersStr = rest.substring(sp + 1).trim();
                List<String> users = Arrays.stream(usersStr.split(","))
                        .map(String::trim).filter(s -> !s.isEmpty())
                        .map(s -> s.startsWith("@") ? s.substring(1) : s)
                        .collect(Collectors.toList());
                chatRoomRpc.invite(room, users, userField.getText().trim());
                return;
            }
            if (arg.startsWith("last ")) {
                String rest = arg.substring("last ".length()).trim();
                String[] parts = rest.split("\\s+");
                if (parts.length < 1) { appendLine("Format: /room last <room> [n]"); return; }
                String room = parts[0];
                int n = (parts.length >= 2) ? parseIntOr(parts[1], 10) : 10;
                List<MessageRecord> last = chatRoomRpc.fetchBefore(room, Long.MAX_VALUE, n);
                openRoomTab(room);
                if (last == null || last.isEmpty()) appendToRoom(room, "Nema poruka u #" + room);
                else printHistory(room, last);
                return;
            }
            if (arg.startsWith("more ")) {
                String rest = arg.substring("more ".length()).trim();
                String[] parts = rest.split("\\s+");
                if (parts.length < 1) { appendLine("Format: /room more <room> [n]"); return; }
                String room = parts[0];
                int n = (parts.length >= 2) ? parseIntOr(parts[1], 10) : 10;
                Long before = oldestShownPerRoom.get(room);
                if (before == null) before = Long.MAX_VALUE;
                List<MessageRecord> older = chatRoomRpc.fetchBefore(room, before, n);
                openRoomTab(room);
                if (older == null || older.isEmpty()) appendToRoom(room, "Nema starijih poruka za #" + room);
                else printHistory(room, older);
                return;
            }
            appendLine("Nepoznata /room komanda. Dostupno: create|join|invite|more|last");
        } catch (Exception ex) {
            appendError("RPC error: " + ex.getMessage());
            ex.printStackTrace();
        }
    }

    // Dugmad join/last/more koriste ove pomoćne metode
    private void joinRoomAction(boolean ignored) {
        if (!ensureRpc()) return;
        String name = roomField.getText().trim();
        if (name.isEmpty()) { appendLine("Unesi naziv sobe."); return; }
        try {
            List<MessageRecord> last = chatRoomRpc.joinRoom(name, userField.getText().trim(), 10);
            openRoomTab(name);
            if (last != null && !last.isEmpty()) printHistory(name, last);
            else if (last != null) appendToRoom(name, "Nema poruka za #" + name);
        } catch (Exception ex) {
            appendError("RPC join: " + ex.getMessage());
        }
    }

    private void historyAction(boolean last) {
        if (!ensureRpc()) return;
        String room = roomField.getText().trim();
        if (room.isEmpty()) { appendLine("Unesi naziv sobe."); return; }
        int n = 10;
        try {
            openRoomTab(room);
            if (last) {
                List<MessageRecord> msgs = chatRoomRpc.fetchBefore(room, Long.MAX_VALUE, n);
                if (msgs == null || msgs.isEmpty()) appendToRoom(room, "Nema poruka u #" + room);
                else printHistory(room, msgs);
            } else {
                Long before = oldestShownPerRoom.get(room);
                if (before == null) before = Long.MAX_VALUE;
                List<MessageRecord> older = chatRoomRpc.fetchBefore(room, before, n);
                if (older == null || older.isEmpty()) appendToRoom(room, "Nema starijih poruka za #" + room);
                else printHistory(room, older);
            }
        } catch (Exception ex) {
            appendError("RPC history: " + ex.getMessage());
        }
    }

    private int parseIntOr(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Exception ignore) { return def; }
    }

    private void printHistory(String room, List<MessageRecord> list) {
        if (list == null || list.isEmpty()) return;
        long minId = Long.MAX_VALUE;
        for (MessageRecord mr : list) {
            String line = "[#" + room + "] " + mr.getFrom() + ": " + mr.getText() + " (id=" + mr.getId() + ")";
            appendToRoom(room, line);
            if (mr.getId() < minId) minId = mr.getId();
        }
        if (minId != Long.MAX_VALUE) oldestShownPerRoom.put(room, minId);
    }

    private boolean ensureConnected() {
        if (client == null || !client.isConnected()) {
            appendLine("Nisi konektovan.");
            return false;
        }
        return true;
    }

    private boolean ensureRpc() {
        if (!ensureConnected()) return false;
        if (chatRoomRpc == null) {
            appendLine("RPC not ready.");
            return false;
        }
        return true;
    }

    // Append helpers

    private void appendLine(String s) {
        appendToTab(TAB_ALL, "All", s);
    }

    private void appendError(String s) {
        appendLine("[ERROR] " + s);
    }

    private void appendToRoom(String room, String line) {
        String key = roomKey(room);
        String title = roomTitle(room);
        appendToTab(key, title, line);
    }

    private void openRoomTab(String room) {
        String key = roomKey(room);
        String title = roomTitle(room);
        ensureTab(key, title);
    }

    private void appendToTab(String key, String title, String line) {
        EventQueue.invokeLater(() -> {
            JTextArea area = ensureTab(key, title);
            area.append(line + "\n");
            area.setCaretPosition(area.getDocument().getLength());
        });
    }

    private JTextArea ensureTab(String key, String title) {
        JTextArea area = tabAreas.get(key);
        if (area != null) return area;
        area = new JTextArea();
        area.setEditable(false);
        tabAreas.put(key, area);
        chatsTabbed.addTab(title, new JScrollPane(area));
        return area;
    }

    public static void main(String[] args) {
        EventQueue.invokeLater(() -> {
            new ChatClientGUI().setVisible(true);
        });
    }
}