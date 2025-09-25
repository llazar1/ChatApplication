package rs.raf.pds.v4.z5;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.FontMetrics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.swing.*;
import javax.swing.text.BadLocationException;
import javax.swing.text.Utilities;
import java.awt.FlowLayout;

import com.esotericsoftware.kryonet.Client;
import com.esotericsoftware.kryonet.Connection;
import com.esotericsoftware.kryonet.Listener;
import com.esotericsoftware.kryonet.rmi.ObjectSpace;

import rs.raf.pds.v4.z5.messages.ChatMessage;
import rs.raf.pds.v4.z5.messages.EditMessageRequest;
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

public class ChatClientGUI extends JFrame {

    private final JTextArea logArea = new JTextArea();
    private final JTabbedPane chatsTabbed = new JTabbedPane();
    private final Map<String, JTextArea> tabAreas = new LinkedHashMap<>();
    private final Map<String, Map<String, Long>> tabLineToId = new HashMap<>();
    private final Map<String, Map<String, Long>> tabReplyPrefixToOrigId = new HashMap<>();
    private final Map<String, Map<Long, EditMessageRequest.MType>> tabIdToMsgType = new HashMap<>();

    private final JTextField inputField = new JTextField();
    private final JButton sendBtn = new JButton("Send");

    private final JTextField hostField = new JTextField("localhost");
    private final JTextField portField = new JTextField("54555");
    private final JTextField userField = new JTextField("user");

    private final JButton connectBtn = new JButton("Connect");
    private final JButton disconnectBtn = new JButton("Disconnect");
    private final JButton roomsBtn = new JButton("rooms");

    private final JTextField roomField = new JTextField();
    private final JButton createRoomBtn = new JButton("room create");
    private final JButton joinRoomBtn = new JButton("room join");
    private final JButton moreBtn = new JButton("room more");

    private final JTextField inviteUsersField = new JTextField();
    private final JButton inviteBtn = new JButton("room invite");

    private final DefaultListModel<String> onlineModel = new DefaultListModel<>();
    private final JList<String> onlineList = new JList<>(onlineModel);

    private final JComboBox<String> modeCombo = new JComboBox<>(new String[]{"Public", "Private", "Multicast", "Room"});
    private final JPanel modeCardPanel = new JPanel();
    private final CardLayout modeCards = new CardLayout();

    private final JTextField pmToField = new JTextField();
    private final JTextField mcToField = new JTextField();
    private final JTextField roomSendField = new JTextField();

    private final JPanel replyBar = new JPanel(new BorderLayout(6,6));
    private final JLabel replyLabel = new JLabel();
    private final JButton cancelReplyBtn = new JButton("x");
    private ReplyContext replyContext = null;

    private Client client;
    private ChatRoomService chatRoomRpc;
    private final Map<String, Long> oldestShownPerRoom = new HashMap<>();

    private static final String TAB_ALL = "ALL";
    private static final String TAB_PUBLIC = "PUBLIC";
    private static final Pattern ID_AT_END = Pattern.compile("\\(id=(\\d+)\\)\\s*$");
    private static final String NO_OLDER_BANNER = "=== Nema starijih poruka ===";

    public ChatClientGUI() {
        super("Chat Client GUI");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(new Dimension(820, 540));
        buildUI();
        wireActions();
        setLocationRelativeTo(null);
    }

    private enum TabKind { ROOM, PUBLIC, PM, MC, OTHER }
    private TabKind detectTabType(String title){
        if (title == null) return TabKind.OTHER;
        if (title.equals("Public")) return TabKind.PUBLIC;
        if (title.startsWith("Room #")) return TabKind.ROOM;
        if (title.startsWith("PM @")) return TabKind.PM;
        if (title.startsWith("MC [") && title.endsWith("]")) return TabKind.MC;
        return TabKind.OTHER;
    }

    private String roomKey(String room){ return "ROOM:" + room; }
    private String roomTitle(String room){ return "Room #" + room; }
    private String pmKey(String other){ return "PM:" + other; }
    private String pmTitle(String other){ return "PM @" + other; }
    private String mcKey(Collection<String> users){
        List<String> sorted = new ArrayList<>(users);
        sorted.replaceAll(String::trim);
        sorted.removeIf(String::isEmpty);
        Collections.sort(sorted, String.CASE_INSENSITIVE_ORDER);
        return "MC:" + String.join(",", sorted);
    }
    private String mcTitle(Collection<String> users){
        List<String> sorted = new ArrayList<>(users);
        sorted.replaceAll(String::trim);
        sorted.removeIf(String::isEmpty);
        Collections.sort(sorted, String.CASE_INSENSITIVE_ORDER);
        return "MC [" + String.join(",", sorted) + "]";
    }

    private void buildUI() {
        JPanel top = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4,4,4,4);
        gc.gridy = 0;
        gc.gridx = 0; top.add(new JLabel("Host:"), gc);
        gc.gridx = 1; hostField.setColumns(12); top.add(hostField, gc);
        gc.gridx = 2; top.add(new JLabel("Port:"), gc);
        gc.gridx = 3; portField.setColumns(6); top.add(portField, gc);
        gc.gridx = 4; top.add(new JLabel("User:"), gc);
        gc.gridx = 5; userField.setColumns(10); top.add(userField, gc);
        gc.gridx = 6; top.add(connectBtn, gc);
        gc.gridx = 7; top.add(disconnectBtn, gc);

        JPanel right = new JPanel(new BorderLayout(4,4));
        right.add(new JLabel("Online users:"), BorderLayout.NORTH);
        right.add(new JScrollPane(onlineList), BorderLayout.CENTER);
        right.setPreferredSize(new Dimension(110, 400));

        JPanel cmds1 = new JPanel(new GridBagLayout());
        GridBagConstraints c1 = new GridBagConstraints();
        c1.insets = new Insets(4,4,4,4);
        c1.gridy = 0;
        c1.gridx = 0; 

        JPanel cmds2 = new JPanel(new GridBagLayout());
        GridBagConstraints c2 = new GridBagConstraints();
        c2.insets = new Insets(4,4,4,4);

        c2.gridy = 0;
        c2.gridx = 0;
        JPanel roomCenterPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
        roomField.setColumns(12);
        roomCenterPanel.add(new JLabel("Room:"));
        roomCenterPanel.add(roomField);
        c2.gridwidth = 4;
        cmds2.add(roomCenterPanel, c2);
        c2.gridwidth = 1;

        c2.gridy = 1;
        c2.gridx = 0; cmds2.add(roomsBtn, c2);
        c2.gridx = 1; cmds2.add(createRoomBtn, c2);
        c2.gridx = 2; cmds2.add(joinRoomBtn, c2);
        c2.gridx = 3; cmds2.add(moreBtn, c2);

        JPanel cmds3 = new JPanel(new GridBagLayout());
        GridBagConstraints c3 = new GridBagConstraints();
        c3.insets = new Insets(4,4,4,4);
        c3.gridy = 0;
        c3.gridx = 0; cmds3.add(new JLabel("Invite users:"), c3);
        c3.gridx = 1; inviteUsersField.setColumns(16); cmds3.add(inviteUsersField, c3);
        c3.gridx = 2; cmds3.add(inviteBtn, c3);

        JPanel modePanel = new JPanel(new BorderLayout(6,6));
        JPanel modeHeader = new JPanel(new GridBagLayout());
        GridBagConstraints mh = new GridBagConstraints();
        mh.insets = new Insets(4,4,4,4);
        mh.gridy = 0;
        mh.gridx = 0; modeHeader.add(new JLabel("Message mode:"), mh);
        mh.gridx = 1; modeHeader.add(modeCombo, mh);

        modeCardPanel.setLayout(modeCards);

        JPanel publicCard = new JPanel(new BorderLayout());
        publicCard.add(new JLabel("Public: no extra fields"), BorderLayout.WEST);

        JPanel privateCard = new JPanel(new GridBagLayout());
        GridBagConstraints pc = new GridBagConstraints();
        pc.insets = new Insets(4,4,4,4);
        pc.gridy = 0;
        pc.gridx = 0; privateCard.add(new JLabel("To user:"), pc);
        pc.gridx = 1; pmToField.setColumns(12); privateCard.add(pmToField, pc);

        JPanel multicastCard = new JPanel(new GridBagLayout());
        GridBagConstraints mc = new GridBagConstraints();
        mc.insets = new Insets(4,4,4,4);
        mc.gridy = 0;
        mc.gridx = 0; multicastCard.add(new JLabel("To users:"), mc);
        mc.gridx = 1; mcToField.setColumns(20); multicastCard.add(mcToField, mc);

        JPanel roomCard = new JPanel(new GridBagLayout());
        GridBagConstraints rc = new GridBagConstraints();
        rc.insets = new Insets(4,4,4,4);
        rc.gridy = 0;
        rc.gridx = 0; roomCard.add(new JLabel("Room:"), rc);
        rc.gridx = 1; roomSendField.setColumns(12); roomCard.add(roomSendField, rc);

        modeCardPanel.add(publicCard, "Public");
        modeCardPanel.add(privateCard, "Private");
        modeCardPanel.add(multicastCard, "Multicast");
        modeCardPanel.add(roomCard, "Room");
        modeCards.show(modeCardPanel, "Public");

        modePanel.add(modeHeader, BorderLayout.NORTH);
        modePanel.add(modeCardPanel, BorderLayout.CENTER);

        replyBar.add(new JLabel("Replying to: "), BorderLayout.WEST);
        replyBar.add(replyLabel, BorderLayout.CENTER);
        replyBar.add(cancelReplyBtn, BorderLayout.EAST);
        replyBar.setVisible(false);

        logArea.setEditable(false);
        tabAreas.put("ALL", logArea);
        chatsTabbed.addTab("Info", new JScrollPane(logArea));

        tabLineToId.putIfAbsent("ALL", new LinkedHashMap<>());
        tabReplyPrefixToOrigId.putIfAbsent("ALL", new LinkedHashMap<>());

        JTextArea publicArea = new JTextArea();
        publicArea.setEditable(false);
        tabAreas.put("PUBLIC", publicArea);
        chatsTabbed.addTab("Public", new JScrollPane(publicArea));

        attachReplyPopup(publicArea, "PUBLIC", "Public");

        tabLineToId.putIfAbsent("PUBLIC", new LinkedHashMap<>());
        tabReplyPrefixToOrigId.putIfAbsent("PUBLIC", new LinkedHashMap<>());

        JPanel mid = new JPanel(new BorderLayout(4,4));
        mid.add(chatsTabbed, BorderLayout.CENTER);
        mid.add(right, BorderLayout.EAST);

        onlineList.setModel(onlineModel);

        JPanel bottom = new JPanel(new BorderLayout(6,6));
        bottom.add(modePanel, BorderLayout.NORTH);
        bottom.add(replyBar, BorderLayout.CENTER);

        JPanel inputRow = new JPanel(new BorderLayout(6,6));
        inputRow.add(new JLabel("Message:"), BorderLayout.WEST);
        inputRow.add(inputField, BorderLayout.CENTER);
        inputRow.add(sendBtn, BorderLayout.EAST);
        bottom.add(inputRow, BorderLayout.SOUTH);

        JPanel left = new JPanel(new BorderLayout(4,4));
        left.add(cmds1, BorderLayout.NORTH);
        JPanel cmds12 = new JPanel(new BorderLayout(4,4));
        cmds12.add(cmds2, BorderLayout.NORTH);
        cmds12.add(cmds3, BorderLayout.SOUTH);
        left.add(cmds12, BorderLayout.CENTER);

        getContentPane().setLayout(new BorderLayout(6,6));
        getContentPane().add(top, BorderLayout.NORTH);
        getContentPane().add(mid, BorderLayout.CENTER);
        getContentPane().add(left, BorderLayout.WEST);
        getContentPane().add(bottom, BorderLayout.SOUTH);
    }

    private void wireActions(){
        connectBtn.addActionListener(e -> connect());
        disconnectBtn.addActionListener(e -> disconnect());

        roomsBtn.addActionListener(e -> {
            if (!ensureRpc()) return;
            try {
                List<String> rooms = chatRoomRpc.listRooms();
                appendLine(rooms.isEmpty() ? "Nema soba." : "Sobe: " + String.join(", ", rooms));
            } catch (Exception ex) {
                appendError("RPC /rooms: " + ex.getMessage());
            }
        });

        createRoomBtn.addActionListener(e -> {
            if (!ensureRpc()) return;
            String room = roomField.getText().trim();
            if (room.isEmpty()) { appendLine("Unesi naziv sobe."); return; }
            String user = userField.getText().trim();
            try {
                appendLine("Šaljem zahtev za kreiranje sobe " + room + " ...");
                chatRoomRpc.createRoom(room, user);
                openRoomTab(room);
            } catch (Exception ex) {
                appendError("RPC create: " + ex.getMessage());
            }
        });

        joinRoomBtn.addActionListener(e -> joinRoomAction(false));
        moreBtn.addActionListener(e -> historyAction(false));

        inviteBtn.addActionListener(e -> {
            if (!ensureRpc()) return;
            String room = roomField.getText().trim();
            if (room.isEmpty()) { appendLine("Unesi naziv sobe."); return; }
            String usersStr = inviteUsersField.getText().trim();
            if (usersStr.isEmpty()) { appendLine("Unesi korisnike (zarezom)."); return; }
            List<String> users = Arrays.stream(usersStr.split(","))
                    .map(String::trim).filter(s -> !s.isEmpty())
                    .map(s -> s.startsWith("@") ? s.substring(1) : s)
                    .collect(Collectors.toList());
            try {
                appendLine("Šaljem invite za: " + String.join(", ", users));
                chatRoomRpc.invite(room, users, userField.getText().trim());
            } catch (Exception ex) { appendError("RPC invite: " + ex.getMessage()); }
        });

        inputField.addActionListener(e -> sendFromInput());
        sendBtn.addActionListener(e -> sendFromInput());

        modeCombo.addActionListener(e -> {
            String mode = (String) modeCombo.getSelectedItem();
            if (mode != null) modeCards.show(modeCardPanel, mode);
        });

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
                mcToField.setText(title.substring(4, title.length()-1));
            }
        });

        cancelReplyBtn.addActionListener(e -> clearReplyContext());
    }

    private void connect(){
        if (client != null && client.isConnected()) { appendLine("Već si povezan."); return; }
        String host = hostField.getText().trim();
        int port;
        try { port = Integer.parseInt(portField.getText().trim()); }
        catch (NumberFormatException ex){ appendLine("Neispravan port."); return; }

        connectBtn.setEnabled(false);
        new Thread(() -> {
            try {
                client = new Client(ChatClient.DEFAULT_CLIENT_WRITE_BUFFER_SIZE, ChatClient.DEFAULT_CLIENT_READ_BUFFER_SIZE);
                KryoUtil.registerKryoClasses(client.getKryo());
                registerListener();
                client.start();
                appendLine("Povezivanje na " + host + ":" + port + " ...");
                client.connect(10000, host, port);
            } catch (IOException ex) {
                appendError("Povezivanje nije uspelo: " + ex.getMessage());
                EventQueue.invokeLater(() -> connectBtn.setEnabled(true));
            }
        }, "connector").start();
    }

    private void disconnect(){
        if (client != null) {
            try { client.close(); } catch (Exception ignore){}
            client.stop();
            client = null;
            chatRoomRpc = null;
            onlineModel.clear();
            appendLine("Veza prekinuta.");
        }
        connectBtn.setEnabled(true);
    }

    private void registerListener(){
        client.addListener(new Listener() {
            @Override
            public void connected(Connection connection) {
                chatRoomRpc = ObjectSpace.getRemoteObject(client, ChatRoomService.OBJECT_ID, ChatRoomService.class);
                client.sendTCP(new Login(userField.getText().trim()));
                client.sendTCP(new WhoRequest());
                EventQueue.invokeLater(() -> connectBtn.setEnabled(false));
            }

            @Override
            public void received(Connection connection, Object object) {
                if (object instanceof InfoMessage) {
                    InfoMessage m = (InfoMessage) object;
                    appendToTab(TAB_ALL, "Info", "Server:" + m.getTxt());
                    return;
                }
                if (object instanceof ChatMessage) { handlePublicInbound((ChatMessage)object); return; }
                if (object instanceof PrivateMessage) { handlePrivateInbound((PrivateMessage)object); return; }
                if (object instanceof MulticastMessage) { handleMulticastInbound((MulticastMessage)object); return; }
                if (object instanceof RoomChatMessage) { handleRoomInbound((RoomChatMessage)object); return; }

                if (object instanceof ListUsers) {
                    ListUsers lu = (ListUsers)object;
                    EventQueue.invokeLater(() -> {
                        onlineModel.clear();
                        for (String u : lu.getUsers()) onlineModel.addElement(u);
                    });
                    return;
                }
            }

            @Override
            public void disconnected(Connection connection) {
                appendLine("Prekinuta veza sa serverom.");
                EventQueue.invokeLater(() -> connectBtn.setEnabled(true));
            }
        });
    }


    private void handlePublicInbound(ChatMessage m){
        String base = "[" + m.getUser() + "] " + m.getTxt() + (m.isEdited() ? " (edited)" : "");
        String line = (m.getReply()!=null) ? "↪︎ " + base : base;

        String key = TAB_PUBLIC;
        String title = "Public";

        if (m.isEdited() && m.getId()!=null){
            EventQueue.invokeLater(() -> {
                ensureTab(key, title);
                forceReplaceLineById(key, title, m.getId(), line);
                updateEditedCrossPrefixes(m.getId(), m.getUser(), m.getTxt());
            });
        } else {
            appendWithReplyAndId(key, title, m.getReply(), line, m.getId());
        }
    }

    private void handlePrivateInbound(PrivateMessage pm){
        String me = userField.getText().trim();
        boolean incoming = me.equals(pm.getTo());
        String other = incoming ? pm.getFrom() : pm.getTo();
        String key = pmKey(other);
        String title = pmTitle(other);

        String base = "[" + pm.getFrom() + "] " + pm.getTxt() + (pm.isEdited() ? " (edited)" : "");
        String line = (pm.getReply()!=null) ? "↪︎ " + base : base;

        ensureTab(key, title);

        if (pm.isEdited()){
            forceReplaceLineById(key, title, pm.getId(), line);
            updateEditedCrossPrefixes(pm.getId(), pm.getFrom(), pm.getTxt());
        } else {
            appendWithReplyAndId(key, title, pm.getReply(), line, pm.getId());
            Map<Long, EditMessageRequest.MType> map = tabIdToMsgType.get(key);
            if (map != null && pm.getId() != 0L) map.put(pm.getId(), EditMessageRequest.MType.PM);
        }
    }

    private void handleMulticastInbound(MulticastMessage mm){
        String me = userField.getText().trim();
        boolean iAmRecipient = mm.getTo()!=null && mm.getTo().contains(me);
        boolean personalized = mm.isEdited() && mm.getTo()!=null && mm.getTo().size()==1;


        if (me.equals(mm.getFrom())) {
            if (personalized) {
                String target = mm.getTo().get(0);
                String key = pmKey(target);
                String title = pmTitle(target);
                ensureTab(key, title);
                String base = "[" + mm.getFrom() + "] " + mm.getTxt() + " (edited)";
                String line = (mm.getReply()!=null) ? "↪︎ " + base : base;
                forceReplaceLineById(key, title, mm.getId(), line);
                updateEditedCrossPrefixesForTabs(mm.getId(), mm.getFrom(), mm.getTxt(), Collections.singleton(key));
            } else {
                if (mm.getTo()!=null) {
                    for (String u : mm.getTo()) {
                        String key = pmKey(u);
                        String title = pmTitle(u);
                        ensureTab(key, title);
                        String base = "[" + mm.getFrom() + "] " + mm.getTxt() + (mm.isEdited() ? " (edited)" : "");
                        String line = (mm.getReply()!=null) ? "↪︎ " + base : base;
                        if (mm.isEdited()) {
                            replaceGenericMessageLine(key, title, mm.getId(), line);
                        } else {
                            appendWithReplyAndId(key, title, mm.getReply(), line, mm.getId());
                            Map<Long, EditMessageRequest.MType> map = tabIdToMsgType.get(key);
                            if (map != null && mm.getId() != 0L) map.put(mm.getId(), EditMessageRequest.MType.MC);
                        }
                    }
                }
            }
        } else if (iAmRecipient) {
            String key = pmKey(mm.getFrom());
            String title = pmTitle(mm.getFrom());
            ensureTab(key, title);
            String base = "[" + mm.getFrom() + "] " + mm.getTxt() + (mm.isEdited() ? " (edited)" : "");
            String line = (mm.getReply()!=null) ? "↪︎ " + base : base;

            if (mm.isEdited()) {
                if (personalized) {
                    forceReplaceLineById(key, title, mm.getId(), line);
                    updateEditedCrossPrefixesForTabs(mm.getId(), mm.getFrom(), mm.getTxt(), Collections.singleton(key));
                } else {
                    replaceGenericMessageLine(key, title, mm.getId(), line);
                    updateEditedCrossPrefixes(mm.getId(), mm.getFrom(), mm.getTxt());
                }
            } else {
                appendWithReplyAndId(key, title, mm.getReply(), line, mm.getId());
                Map<Long, EditMessageRequest.MType> map = tabIdToMsgType.get(key);
                if (map != null && mm.getId() != 0L) map.put(mm.getId(), EditMessageRequest.MType.MC);
            }
        }
    }

    private void handleRoomInbound(RoomChatMessage rm){
        if (rm.isEdited()){
            oldestShownPerRoom.merge(rm.getRoom(), rm.getId(), Math::min);
            updateEditedRoomMessage(rm);
            return;
        }
        oldestShownPerRoom.merge(rm.getRoom(), rm.getId(), Math::min);

        String key = roomKey(rm.getRoom());
        String title = roomTitle(rm.getRoom());

        ensureTab(key, title);
        appendReplyLineIfAny(key, title, rm.getReply());
        String lineRoom = buildRoomGuiLine(rm);
        appendToTabWithId(key, title, lineRoom, rm.getId());
    }


    private void sendFromInput(){
        if (!ensureConnected()) return;
        String text = inputField.getText().trim();
        if (text.isEmpty()) return;

        if (text.equalsIgnoreCase("users")){
            client.sendTCP(new WhoRequest());
            inputField.setText("");
            return;
        }
        if (text.startsWith("/")){
            try {
                if (!ensureRpc()) return;
                if (text.startsWith("/rooms")){
                    List<String> rooms = chatRoomRpc.listRooms();
                    appendLine(rooms.isEmpty() ? "Nema soba." : "Sobe: " + String.join(", ", rooms));
                } else if (text.startsWith("/room ")){
                    handleRoomCommand(text.substring(6).trim());
                } else {
                    appendLine("Nepoznata komanda.");
                }
            } catch (Exception ex){ appendError("Send error: " + ex.getMessage()); }
            finally { inputField.setText(""); }
            return;
        }

        String me = userField.getText().trim();
        String mode = (String) modeCombo.getSelectedItem();
        try {
            if ("Public".equals(mode)) {
                ChatMessage msg = new ChatMessage(me, text);
                ReplyMeta meta = buildReplyMetaForSend(ReplyScope.PUBLIC, null, null);
                if (meta != null) msg.setReply(meta);
                client.sendTCP(msg);
                clearReplyContext();
            } else if ("Private".equals(mode)) {
                String to = pmToField.getText().trim();
                if (to.isEmpty()){
                    int idx = chatsTabbed.getSelectedIndex();
                    if (idx >= 0){
                        String title = chatsTabbed.getTitleAt(idx);
                        if (title.startsWith("PM @")) to = title.substring("PM @".length());
                    }
                }
                if (to.isEmpty()) { appendLine("Unesi primaoca (To user)."); return; }
                PrivateMessage pm = new PrivateMessage(me, to, text);
                ReplyMeta meta = buildReplyMetaForSend(ReplyScope.PM, null, null);
                if (meta != null) pm.setReply(meta);
                client.sendTCP(pm);
                clearReplyContext();
            } else if ("Multicast".equals(mode)){
                String usersStr = mcToField.getText().trim();
                if (usersStr.isEmpty()){
                    int idx = chatsTabbed.getSelectedIndex();
                    if (idx >= 0){
                        String title = chatsTabbed.getTitleAt(idx);
                        if (title.startsWith("MC [") && title.endsWith("]")){
                            usersStr = title.substring(4, title.length()-1);
                        }
                    }
                }
                if (usersStr.isEmpty()) { appendLine("Unesi korisnike (comma)."); return; }
                List<String> to = Arrays.stream(usersStr.split(","))
                        .map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());
                if (to.isEmpty()) { appendLine("Lista primaoca je prazna."); return; }
                MulticastMessage mm = new MulticastMessage(me, to, text);
                ReplyMeta meta = buildReplyMetaForSend(ReplyScope.MC, null, null);
                if (meta != null) mm.setReply(meta);
                client.sendTCP(mm);
                clearReplyContext();
            } else if ("Room".equals(mode)){
                String room = roomSendField.getText().trim();
                if (room.isEmpty()){
                    int idx = chatsTabbed.getSelectedIndex();
                    if (idx >= 0){
                        String title = chatsTabbed.getTitleAt(idx);
                        if (title.startsWith("Room #")){
                            room = title.substring("Room #".length());
                        }
                    }
                }
                if (room.isEmpty()) { appendLine("Unesi naziv sobe (Room)."); return; }
                RoomChatMessage rcm = new RoomChatMessage(room, me, text);
                ReplyMeta meta = buildReplyMetaForSend(ReplyScope.ROOM, room, null);
                if (meta != null) rcm.setReply(meta);
                client.sendTCP(rcm);
                clearReplyContext();
            } else {
                ChatMessage msg = new ChatMessage(me, text);
                client.sendTCP(msg);
            }
        } catch (Exception ex){
            appendError("Send error: " + ex.getMessage());
        } finally { inputField.setText(""); }
    }


    private void handleRoomCommand(String arg){
        if (!ensureRpc()) return;
        try {
            if (arg.startsWith("create ")){
                String name = arg.substring("create ".length()).trim();
                chatRoomRpc.createRoom(name, userField.getText().trim());
                return;
            }
            if (arg.startsWith("join ")){
                String name = arg.substring("join ".length()).trim();
                int requested = 10;
                List<MessageRecord> last = chatRoomRpc.joinRoom(name, userField.getText().trim(), requested);
                openRoomTab(name);
                if (last != null && !last.isEmpty()) {
                    printHistory(name, last);
                    if (last.size() < requested) showNoOlderBanner(name);
                } else if (last != null) {
                    showNoOlderBanner(name);
                }
                return;
            }
            if (arg.startsWith("invite ")){
                String rest = arg.substring("invite ".length()).trim();
                int sp = rest.indexOf(' ');
                if (sp <= 0) { appendLine("Format: /room invite <room> user1,user2"); return; }
                String room = rest.substring(0, sp).trim();
                String usersStr = rest.substring(sp+1).trim();
                List<String> users = Arrays.stream(usersStr.split(","))
                        .map(String::trim).filter(s -> !s.isEmpty())
                        .map(s -> s.startsWith("@") ? s.substring(1) : s)
                        .collect(Collectors.toList());
                chatRoomRpc.invite(room, users, userField.getText().trim());
                return;
            }
            if (arg.startsWith("last ")){
                String rest = arg.substring("last ".length()).trim();
                String[] parts = rest.split("\\s+");
                if (parts.length < 1) { appendLine("Format: /room last <room> [n]"); return; }
                String room = parts[0];
                int n = (parts.length>=2) ? parseIntOr(parts[1],10):10;
                List<MessageRecord> last = chatRoomRpc.fetchBefore(room, Long.MAX_VALUE, n);
                openRoomTab(room);
                if (last == null || last.isEmpty()) {
                    showNoOlderBanner(room);
                } else {
                    printHistory(room, last);
                    if (last.size() < n) showNoOlderBanner(room);
                }
                return;
            }
            if (arg.startsWith("more ")){
                String rest = arg.substring("more ".length()).trim();
                String[] parts = rest.split("\\s+");
                if (parts.length < 1) { appendLine("Format: /room more <room> [n]"); return; }
                String room = parts[0];
                int n = (parts.length>=2) ? parseIntOr(parts[1],10):10;
                Long before = oldestShownPerRoom.get(room);
                if (before == null) before = Long.MAX_VALUE;
                List<MessageRecord> older = chatRoomRpc.fetchBefore(room, before, n);
                openRoomTab(room);
                if (older == null || older.isEmpty()) {
                    showNoOlderBanner(room);
                } else {
                    prependOlderRoomMessages(room, older);
                }
                return;
            }
            appendLine("Nepoznata /room komanda. Dostupno: create|join|invite|more|last");
        } catch (Exception ex){
            appendError("RPC error: " + ex.getMessage());
            ex.printStackTrace();
        }
    }

    private void joinRoomAction(boolean ignored){
        if (!ensureRpc()) return;
        String name = roomField.getText().trim();
        if (name.isEmpty()) { appendLine("Unesi naziv sobe."); return; }
        try {
            int requested = 10;
            List<MessageRecord> last = chatRoomRpc.joinRoom(name, userField.getText().trim(), requested);
            openRoomTab(name);
            if (last != null && !last.isEmpty()) {
                printHistory(name, last);
                if (last.size() < requested) showNoOlderBanner(name);
            } else if (last != null) {
                showNoOlderBanner(name);
            }
        } catch (Exception ex){ appendError("RPC join: " + ex.getMessage()); }
    }

    private void historyAction(boolean last){
        if (!ensureRpc()) return;
        String room = roomField.getText().trim();
        if (room.isEmpty()) { appendLine("Unesi naziv sobe."); return; }
        int n = 10;
        try {
            openRoomTab(room);
            if (last){
                List<MessageRecord> msgs = chatRoomRpc.fetchBefore(room, Long.MAX_VALUE, n);
                if (msgs == null || msgs.isEmpty()) {
                    showNoOlderBanner(room);
                } else {
                    printHistory(room, msgs);
                    if (msgs.size() < n) showNoOlderBanner(room);
                }
            } else {
                Long before = oldestShownPerRoom.get(room);
                if (before == null) before = Long.MAX_VALUE;
                List<MessageRecord> older = chatRoomRpc.fetchBefore(room, before, n);
                if (older == null || older.isEmpty()) {
                    showNoOlderBanner(room);
                } else {
                    prependOlderRoomMessages(room, older);
                }
            }
        } catch (Exception ex){
            appendError("RPC history: " + ex.getMessage());
        }
    }

    private void prependOlderRoomMessages(String room, List<MessageRecord> older) {
        if (older == null || older.isEmpty()) {
            showNoOlderBanner(room);
            return;
        }

        String key = roomKey(room);
        String title = roomTitle(room);
        JTextArea area = ensureTab(key, title);

        Map<String, Long> lineToId = tabLineToId.get(key);
        if (lineToId == null) {
            lineToId = new LinkedHashMap<>();
            tabLineToId.put(key, lineToId);
        }
        Map<String, Long> prefixMap = tabReplyPrefixToOrigId.get(key);
        if (prefixMap == null) {
            prefixMap = new LinkedHashMap<>();
            tabReplyPrefixToOrigId.put(key, prefixMap);
        }

        Set<Long> existingIds = new HashSet<>();
        for (Long v : lineToId.values()) if (v != null) existingIds.add(v);

        Long currentMin = oldestShownPerRoom.get(room);
        if (currentMin == null) currentMin = Long.MAX_VALUE;

        StringBuilder prependBlock = new StringBuilder();
        List<Map.Entry<String, Long>> newEntries = new ArrayList<>();
        List<Map.Entry<String, Long>> newPrefixEntries = new ArrayList<>();

        for (MessageRecord mr : older) {
            if (existingIds.contains(mr.getId())) continue;
            if (mr.getId() < currentMin) currentMin = mr.getId();

            if (mr.getReply() != null) {
                String prefix = formatReplyPrefix(mr.getReply());
                Long origId = mr.getReply().getReplyToMessageId();
                if (prefix != null && !prefix.isEmpty()) {
                    prependBlock.append(prefix).append('\n');
                    if (origId != null) newPrefixEntries.add(new AbstractMap.SimpleEntry<>(prefix, origId));
                }
                String line = "↪︎ [" + mr.getFrom() + "] " + mr.getText() + (mr.isEdited() ? " (edited)" : "");
                prependBlock.append(line).append('\n');
                newEntries.add(new AbstractMap.SimpleEntry<>(line, mr.getId()));
            } else {
                String line = "[" + mr.getFrom() + "] " + mr.getText() + (mr.isEdited() ? " (edited)" : "");
                prependBlock.append(line).append('\n');
                newEntries.add(new AbstractMap.SimpleEntry<>(line, mr.getId()));
            }
        }

        if (prependBlock.length() == 0) {
            showNoOlderBanner(room);
            return;
        }

        JScrollPane scrollPane = null;
        for (int i = 0; i < chatsTabbed.getTabCount(); i++) {
            if (chatsTabbed.getTitleAt(i).equals(title)) {
                java.awt.Component comp = chatsTabbed.getComponentAt(i);
                if (comp instanceof JScrollPane) {
                    scrollPane = (JScrollPane) comp;
                } else if (comp instanceof JViewport) {
                    java.awt.Component parent = comp.getParent();
                    if (parent instanceof JScrollPane) scrollPane = (JScrollPane) parent;
                }
                break;
            }
        }

        int oldViewPosBefore = 0;
        if (scrollPane != null) oldViewPosBefore = scrollPane.getVerticalScrollBar().getValue();

        String oldText = area.getText();
        StringBuilder newFull = new StringBuilder(prependBlock.length() + oldText.length() + 32);
        newFull.append(prependBlock);
        if (!oldText.isEmpty()) newFull.append(oldText);
        area.setText(newFull.toString());

        Map<String, Long> rebuilt = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : newEntries) rebuilt.put(e.getKey(), e.getValue());
        for (Map.Entry<String, Long> e : lineToId.entrySet()) rebuilt.put(e.getKey(), e.getValue());
        tabLineToId.put(key, rebuilt);

        if (!newPrefixEntries.isEmpty()) {
            for (Map.Entry<String, Long> e : newPrefixEntries) prefixMap.put(e.getKey(), e.getValue());
        }

        if (currentMin != Long.MAX_VALUE) oldestShownPerRoom.put(room, currentMin);

        if (scrollPane != null) {
            final JScrollPane spFinal = scrollPane;
            final int prependLines = (int) prependBlock.chars().filter(ch -> ch == '\n').count();
            final int lineHeight = area.getFontMetrics(area.getFont()).getHeight();
            final int targetPos = oldViewPosBefore + prependLines * lineHeight;
            EventQueue.invokeLater(() -> spFinal.getVerticalScrollBar().setValue(targetPos));
        } else {
            area.setCaretPosition(prependBlock.length());
        }
    }

    private void showNoOlderBanner(String room) {
        String key = roomKey(room);
        String title = roomTitle(room);
        JTextArea area = ensureTab(key, title);

        String text = area.getText();
        int firstNl = text.indexOf('\n');
        String firstLine = firstNl >= 0 ? text.substring(0, firstNl).trim() : text.trim();
        if (NO_OLDER_BANNER.equals(firstLine)) return;

        JScrollPane scrollPane = null;
        for (int i = 0; i < chatsTabbed.getTabCount(); i++) {
            if (chatsTabbed.getTitleAt(i).equals(title)) {
                java.awt.Component comp = chatsTabbed.getComponentAt(i);
                if (comp instanceof JScrollPane) {
                    scrollPane = (JScrollPane) comp;
                } else if (comp instanceof JViewport) {
                    java.awt.Component parent = comp.getParent();
                    if (parent instanceof JScrollPane) scrollPane = (JScrollPane) parent;
                }
                break;
            }
        }
        int oldPos = 0;
        if (scrollPane != null) oldPos = scrollPane.getVerticalScrollBar().getValue();

        StringBuilder sb = new StringBuilder(NO_OLDER_BANNER.length() + 1 + text.length());
        sb.append(NO_OLDER_BANNER).append('\n');
        if (!text.isEmpty()) sb.append(text);
        area.setText(sb.toString());

        if (scrollPane != null) {
            final JScrollPane spFinal = scrollPane;
            final int lineHeight = area.getFontMetrics(area.getFont()).getHeight();
            final int newPos = oldPos + lineHeight;
            EventQueue.invokeLater(() -> spFinal.getVerticalScrollBar().setValue(newPos));
        }
    }


    private int parseIntOr(String s, int def){
        try { return Integer.parseInt(s.trim()); } catch (Exception ignore){ return def; }
    }

    private void printHistory(String room, List<MessageRecord> list){
        if (list == null || list.isEmpty()) return;
        Map<Long, MessageRecord> byId = new HashMap<>();
        for (MessageRecord mr : list) byId.put(mr.getId(), mr);

        long minId = Long.MAX_VALUE;
        String key = roomKey(room);
        String title = roomTitle(room);

        for (MessageRecord mr : list){
            if (mr.getReply()!=null){
                Long origId = mr.getReply().getReplyToMessageId();
                String prefix;
                if (origId != null && byId.containsKey(origId)){
                    prefix = buildReplyPrefixFromRecord(byId.get(origId));
                } else {
                    prefix = formatReplyPrefix(mr.getReply());
                }
                if (prefix != null && !prefix.isEmpty()){
                    appendReplyLineWithOrigId(key, title, prefix, origId);
                }
                String line = "↪︎ [" + mr.getFrom() + "] " + mr.getText() + (mr.isEdited() ? " (edited)" : "");
                appendToTabWithId(key, title, line, mr.getId());
            } else {
                String line = "[" + mr.getFrom() + "] " + mr.getText() + (mr.isEdited() ? " (edited)" : "");
                appendToTabWithId(key, title, line, mr.getId());
            }
            if (mr.getId() < minId) minId = mr.getId();
        }
        if (minId != Long.MAX_VALUE) oldestShownPerRoom.put(room, minId);
    }

    private boolean ensureConnected(){
        if (client == null || !client.isConnected()){
            appendLine("Nisi konektovan.");
            return false;
        }
        return true;
    }
    private boolean ensureRpc(){
        if (!ensureConnected()) return false;
        if (chatRoomRpc == null){
            appendLine("RPC not ready.");
            return false;
        }
        return true;
    }

    private void appendLine(String s){ appendToTab(TAB_ALL, "Info", s); }
    private void appendError(String s){ appendLine("[ERROR] " + s); }
    private void appendToRoom(String room, String line){
        String key = roomKey(room);
        String title = roomTitle(room);
        appendToTab(key, title, line);
    }
    private void openRoomTab(String room){
        String key = roomKey(room);
        String title = roomTitle(room);
        ensureTab(key, title);
    }

    private void appendReplyLineIfAny(String key, String title, ReplyMeta reply){
        if (reply == null) return;
        String prefix = formatReplyPrefix(reply); 
        if (prefix == null || prefix.isEmpty()) return;

        EventQueue.invokeLater(() -> {
            JTextArea area = ensureTab(key, title);
            Long origId = reply.getReplyToMessageId();

            String text = area.getText();
            int lastNl = text.lastIndexOf('\n');
            String lastLine = lastNl >= 0 ? text.substring(lastNl+1) : text;
            boolean backToBack = prefix.equals(lastLine != null ? lastLine.trim() : "");
            if (!backToBack) {
                area.append(prefix + "\n");
            }
            area.setCaretPosition(area.getDocument().getLength());

            if (origId != null) {
                Map<String, Long> pref = tabReplyPrefixToOrigId.get(key);
                if (pref == null) {
                    pref = new LinkedHashMap<>();
                    tabReplyPrefixToOrigId.put(key, pref);
                }
                pref.put(prefix, origId);
            }
        });
    }

    private void appendReplyLineWithOrigId(String key, String title, String prefix, Long originalId){
        if (prefix == null || prefix.isEmpty()) return;
        EventQueue.invokeLater(() -> {
            JTextArea area = ensureTab(key, title);
            area.append(prefix + "\n");
            area.setCaretPosition(area.getDocument().getLength());
            if (originalId != null){
                Map<String, Long> map = tabReplyPrefixToOrigId.get(key);
                if (map != null) map.put(prefix, originalId);
            }
        });
    }

    private void appendToTabWithId(String key, String title, String line, Long id){
        EventQueue.invokeLater(() -> {
            JTextArea area = ensureTab(key, title);
            area.append(line + "\n");
            area.setCaretPosition(area.getDocument().getLength());
            if (id != null){
                Map<String, Long> lineToId = tabLineToId.get(key);
                if (lineToId != null) lineToId.put(line, id);
            }
        });
    }

    private void appendToTab(String key, String title, String line){
        EventQueue.invokeLater(() -> {
            JTextArea area = ensureTab(key, title);
            area.append(line + "\n");
            area.setCaretPosition(area.getDocument().getLength());
        });
    }

    private void appendWithReply(String key, String title, ReplyMeta reply, String line){
        EventQueue.invokeLater(() -> {
            JTextArea area = ensureTab(key, title);
            if (reply != null){
                String prefix = formatReplyPrefix(reply);
                if (prefix != null && !prefix.isEmpty()){
                    area.append(prefix + "\n");
                    if (reply.getReplyToMessageId()!=null){
                        Map<String, Long> map = tabReplyPrefixToOrigId.get(key);
                        if (map != null) map.put(prefix, reply.getReplyToMessageId());
                    }
                }
            }
            area.append(line + "\n");
            area.setCaretPosition(area.getDocument().getLength());
        });
    }

    private void appendWithReplyAndId(String key, String title, ReplyMeta reply, String line, Long id){
        EventQueue.invokeLater(() -> {
            JTextArea area = ensureTab(key, title);

            Map<String, Long> lineToId = tabLineToId.get(key);
            if (lineToId == null) {
                lineToId = new LinkedHashMap<>();
                tabLineToId.put(key, lineToId);
            }

            if (id != null) {
                Long ex = lineToId.get(line);
                if (ex != null && ex.equals(id)) {
                    return;
                }
            }

            if (id != null) {
                String toRemove = null;
                for (Map.Entry<String, Long> e : lineToId.entrySet()) {
                    if (e.getValue()!=null && e.getValue().equals(id)) { toRemove = e.getKey(); break; }
                }
                if (toRemove != null) {
                    String text = area.getText();
                    String[] lines = text.split("\\R", -1);
                    StringBuilder sb = new StringBuilder(text.length());
                    for (String ln : lines) {
                        if (ln.isEmpty()) continue;
                        if (ln.equals(toRemove)) continue; 
                        sb.append(ln).append('\n');
                    }
                    area.setText(sb.toString());
                    lineToId.remove(toRemove);
                }
            }

            if (reply != null){
                String prefix = formatReplyPrefix(reply); 
                if (prefix != null && !prefix.isEmpty()){
                    String text = area.getText();
                    int lastNl = text.lastIndexOf('\n');
                    String lastLine = lastNl >= 0 ? text.substring(lastNl+1) : text;
                    boolean backToBack = prefix.equals(lastLine != null ? lastLine.trim() : "");
                    if (!backToBack) {
                        area.append(prefix + "\n");
                    }

                    Long origId = reply.getReplyToMessageId();
                    if (origId != null){
                        Map<String, Long> pref = tabReplyPrefixToOrigId.get(key);
                        if (pref == null) {
                            pref = new LinkedHashMap<>();
                            tabReplyPrefixToOrigId.put(key, pref);
                        }
                        pref.put(prefix, origId);
                    }
                }
            }

            area.append(line + "\n");
            area.setCaretPosition(area.getDocument().getLength());
            if (id != null){
                lineToId.put(line, id);
            }
        });
    }

    private void replaceGenericMessageLine(String key, String title, Long id, String newLine){
        if (id == null) return;
        EventQueue.invokeLater(() -> {
            JTextArea area = ensureTab(key, title);
            Map<String, Long> lineToId = tabLineToId.get(key);
            if (lineToId == null) return;
            String oldLine = null;
            for (Map.Entry<String, Long> e : lineToId.entrySet()){
                if (e.getValue()!=null && e.getValue().equals(id)){
                    oldLine = e.getKey(); break;
                }
            }
            if (oldLine == null){
                forceReplaceLineById(key, title, id, newLine);
                return;
            }
            String text = area.getText();
            String[] lines = text.split("\\R", -1);
            StringBuilder sb = new StringBuilder(text.length()+32);
            for (String ln : lines){
                if (ln.isEmpty()) continue;
                if (ln.equals(oldLine)) sb.append(newLine).append("\n");
                else sb.append(ln).append("\n");
            }
            area.setText(sb.toString());
            area.setCaretPosition(area.getDocument().getLength());
            lineToId.remove(oldLine);
            lineToId.put(newLine, id);
        });
    }

    private void forceReplaceLineById(String tabKey, String title, Long id, String newLine) {
        if (id == null) return;
        JTextArea area = ensureTab(tabKey, title);
        Map<String, Long> lineToId = tabLineToId.get(tabKey);
        if (lineToId == null) {
            lineToId = new LinkedHashMap<>();
            tabLineToId.put(tabKey, lineToId);
        }

        boolean replaced = false;
        String text = area.getText();
        if (!text.isEmpty()) {
            String[] lines = text.split("\\R", -1);
            StringBuilder sb = new StringBuilder(text.length() + newLine.length() + 32);
            for (String ln : lines) {
                if (ln.isEmpty()) continue;
                Long mapped = lineToId.get(ln);
                if (mapped != null && mapped.equals(id)) {
                    if (!replaced) {
                        sb.append(newLine).append("\n");
                        replaced = true;
                    }
                } else {
                    sb.append(ln).append("\n");
                }
            }
            if (replaced) {
                area.setText(sb.toString());
            }
        }
        if (!replaced) {
            area.append(newLine + "\n");
        }
        List<String> removeKeys = new ArrayList<>();
        for (Map.Entry<String, Long> e : lineToId.entrySet()) {
            if (e.getValue()!=null && e.getValue().equals(id)) removeKeys.add(e.getKey());
        }
        for (String rk : removeKeys) lineToId.remove(rk);
        lineToId.put(newLine, id);
        area.setCaretPosition(area.getDocument().getLength());
    }

    private String formatReplyPrefix(ReplyMeta r){
        if (r == null) return null;
        String ex = r.getOriginalExcerpt() != null ? r.getOriginalExcerpt() : "";
        String from = r.getOriginalFrom();
        if (ex.isEmpty()) return "";
        if (from == null || from.trim().isEmpty())
            return "Reply to: " + ex;
        return "Reply to: [" + from + "] " + ex;
    }

    private JTextArea ensureTab(String key, String title){
        JTextArea area = tabAreas.get(key);
        if (area != null) return area;
        area = new JTextArea();
        area.setEditable(false);
        tabAreas.put(key, area);
        chatsTabbed.addTab(title, new JScrollPane(area));
        attachReplyPopup(area, key, title);
        tabLineToId.putIfAbsent(key, new LinkedHashMap<>());
        tabReplyPrefixToOrigId.putIfAbsent(key, new LinkedHashMap<>());
        tabIdToMsgType.putIfAbsent(key, new HashMap<>());
        return area;
    }

    private String sanitizeForDisplay(String from, String txt){
        if (txt == null) return "";
        String t = txt.trim();
        if (t.startsWith("↪︎ ")) t = t.substring(2).trim();
        String expected = "[" + from + "] ";
        if (t.startsWith(expected)) t = t.substring(expected.length());
        return t;
    }

    private String buildRoomGuiLine(RoomChatMessage rm){
        String cleanTxt = sanitizeForDisplay(rm.getFrom(), rm.getTxt());
        String base = "[" + rm.getFrom() + "] " + cleanTxt;
        if (rm.isEdited()) base += " (edited)";
        return (rm.getReply()!=null) ? "↪︎ " + base : base;
    }

    private String buildReplyPrefixFrom(RoomChatMessage rm){
        String ex = stripEditedAndIdSuffix(sanitizeForDisplay(rm.getFrom(), rm.getTxt()));
        if (ex.length()>160) ex = ex.substring(0,160) + "…";
        return "Reply to: [" + rm.getFrom() + "] " + ex;
    }

    private String buildReplyPrefixFromRecord(MessageRecord orig){
        String ex = stripEditedAndIdSuffix(orig.getText()==null?"":orig.getText().trim());
        if (ex.length()>160) ex = ex.substring(0,160) + "…";
        return "Reply to: [" + orig.getFrom() + "] " + ex;
    }

    private void replaceRoomLineInArea(JTextArea area, String room, long id, String newLine){
        Map<String, Long> lineToId = null;
        for (Map.Entry<String, Map<String, Long>> e : tabLineToId.entrySet()){
            if (tabAreas.get(e.getKey()) == area){
                lineToId = e.getValue(); break;
            }
        }
        if (lineToId == null) return;
        String oldLine = null;
        for (Map.Entry<String, Long> e : lineToId.entrySet()){
            if (e.getValue()!=null && e.getValue()==id){
                oldLine = e.getKey(); break;
            }
        }
        if (oldLine == null){
            area.append(newLine + "\n");
            lineToId.put(newLine, id);
            return;
        }
        String text = area.getText();
        String[] lines = text.split("\\R", -1);
        StringBuilder sb = new StringBuilder(text.length()+Math.max(newLine.length(),32));
        for (String ln : lines){
            if (ln.equals(oldLine)) sb.append(newLine).append("\n");
            else if (!ln.isEmpty()) sb.append(ln).append("\n");
        }
        area.setText(sb.toString());
        area.setCaretPosition(area.getDocument().getLength());
        lineToId.remove(oldLine);
        lineToId.put(newLine, id);
    }

    private void replaceReplyPrefixesForOriginal(JTextArea area, String tabKey, long originalId, String newPrefix){
        Map<String, Long> prefMap = tabReplyPrefixToOrigId.get(tabKey);
        if (prefMap == null || prefMap.isEmpty()) return;
        List<String> oldLines = new ArrayList<>();
        for (Map.Entry<String, Long> e : prefMap.entrySet()){
            if (e.getValue()!=null && e.getValue()==originalId) oldLines.add(e.getKey());
        }
        if (oldLines.isEmpty()) return;
        String text = area.getText();
        String[] lines = text.split("\\R", -1);
        Set<String> targets = new HashSet<>(oldLines);
        StringBuilder sb = new StringBuilder(text.length()+newPrefix.length()*targets.size());
        for (String ln : lines){
            if (ln.isEmpty()) continue;
            if (targets.contains(ln)) sb.append(newPrefix).append("\n");
            else sb.append(ln).append("\n");
        }
        area.setText(sb.toString());
        area.setCaretPosition(area.getDocument().getLength());
        for (String old : oldLines) prefMap.remove(old);
        prefMap.put(newPrefix, originalId);
    }

    private void updateEditedRoomMessage(RoomChatMessage rm){
        String keyRoom = roomKey(rm.getRoom());
        JTextArea areaRoom = ensureTab(keyRoom, roomTitle(rm.getRoom()));
        String newLine = buildRoomGuiLine(rm);
        String newPrefix = buildReplyPrefixFrom(rm);
        EventQueue.invokeLater(() -> {
            replaceRoomLineInArea(areaRoom, rm.getRoom(), rm.getId(), newLine);
            replaceReplyPrefixesForOriginal(areaRoom, keyRoom, rm.getId(), newPrefix);
        });
    }

    private boolean isEdited(RoomChatMessage rm){
        try { return rm.getClass().getMethod("isEdited").invoke(rm).equals(Boolean.TRUE); }
        catch (Throwable t){ return false; }
    }

    private void updateEditedCrossPrefixes(long id, String from, String newText){
        String excerpt = stripEditedAndIdSuffix(newText == null ? "" : newText.trim());
        if (excerpt.length()>160) excerpt = excerpt.substring(0,160) + "…";
        String newPrefix = "Reply to: [" + from + "] " + excerpt;
        for (Map.Entry<String, JTextArea> e : tabAreas.entrySet()){
            replaceReplyPrefixesForOriginal(e.getValue(), e.getKey(), id, newPrefix);
        }
    }

    private void updateEditedCrossPrefixesForTabs(long id, String from, String newText, Collection<String> tabKeys) {
        String excerpt = stripEditedAndIdSuffix(newText == null ? "" : newText.trim());
        if (excerpt.length() > 160) excerpt = excerpt.substring(0, 160) + "…";
        String newPrefix = "Reply to: [" + from + "] " + excerpt;
        for (String tabKey : tabKeys) {
            JTextArea area = tabAreas.get(tabKey);
            if (area == null) continue;
            replaceReplyPrefixesForOriginal(area, tabKey, id, newPrefix);
        }
    }


    private static class ReplyContext {
        ReplyScope scope;
        String room;
        Long replyToId;
        String excerpt;
        String originalFrom;
        String displayTitle;
        ReplyContext(ReplyScope scope, String room, Long replyToId, String excerpt, String originalFrom, String displayTitle){
            this.scope=scope; this.room=room; this.replyToId=replyToId; this.excerpt=excerpt;
            this.originalFrom=originalFrom; this.displayTitle=displayTitle;
        }
    }

    private void attachReplyPopup(JTextArea area, String tabKey, String tabTitle){
        area.putClientProperty("tabKey", tabKey);
        area.putClientProperty("tabTitle", tabTitle);
        JPopupMenu popup = new JPopupMenu();

        JMenuItem editItem = new JMenuItem("Edit this");
        editItem.addActionListener(ev -> {
            try {
                Point p = area.getMousePosition();
                if (p == null) return;
                int pos = area.viewToModel2D(p);
                String line = getLineAt(area, pos);
                if (line == null || line.isEmpty()) return;
                if (line.startsWith("Reply to:")){
                    appendError("Ne možeš editovati referencu (Reply to:).");
                    return;
                }
                String username = userField.getText().trim();
                String normalized = line.startsWith("↪︎ ") ? line.substring(2).trim() : line;
                if (!normalized.startsWith("[" + username + "] ")){
                    appendError("Možeš editovati samo svoje poruke.");
                    return;
                }
                if ("Info".equals(tabTitle)){
                    appendError("Edit uradi iz konkretnog taba (Public / PM / MC / Room).");
                    return;
                }
                Map<String, Long> lineToId = tabLineToId.get(tabKey);
                Long id = (lineToId != null) ? lineToId.get(line) : null;
                if (id == null){
                    appendError("ID nije pronađen (linija možda nije mapirana).");
                    return;
                }
                TabKind kind = detectTabType(tabTitle);
                EditMessageRequest.MType mType;
                String roomName = null;
                switch (kind){
                    case ROOM: mType = EditMessageRequest.MType.ROOM; roomName = tabTitle.substring("Room #".length()); break;
                    case PUBLIC: mType = EditMessageRequest.MType.PUBLIC; break;
                    case PM: {
                        Map<Long, EditMessageRequest.MType> idMap = tabIdToMsgType.get(tabKey);
                        EditMessageRequest.MType stored = (idMap != null) ? idMap.get(id) : null;
                        mType = (stored != null) ? stored : EditMessageRequest.MType.PM;
                        break;
                    }
                    case MC: mType = EditMessageRequest.MType.MC; break;
                    default: appendError("Nepoznat tip taba."); return;
                }
                String oldText = extractExcerpt(line);
                String newText = JOptionPane.showInputDialog(this, "Izmeni poruku:", oldText);
                if (newText != null && !newText.trim().isEmpty() && !newText.trim().equals(oldText)){
                    EditMessageRequest req;
                    if (mType == EditMessageRequest.MType.ROOM) {
                        req = new EditMessageRequest(EditMessageRequest.MType.ROOM, id, newText.trim(), roomName);
                    } else {
                        String otherUser = null;
                        if (mType == EditMessageRequest.MType.MC && tabTitle.startsWith("PM @")) {
                            otherUser = tabTitle.substring("PM @".length());
                        }
                        req = new EditMessageRequest(mType, id, newText.trim(), null, otherUser);
                    }
                    client.sendTCP(req);
                }
            } catch (Exception ex){
                appendError("Edit failed: " + ex.getMessage());
            }
        });
        popup.add(editItem);
        area.setComponentPopupMenu(popup);

        area.addMouseListener(new java.awt.event.MouseAdapter(){
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e){
                if (e.getClickCount()==2 && SwingUtilities.isLeftMouseButton(e)){
                    try {
                        int pos = area.viewToModel2D(e.getPoint());
                        String line = getLineAt(area, pos);
                        if (line == null || line.isEmpty()) return;
                        String scopeTitle = (String) area.getClientProperty("tabTitle");
                        String tk = (String) area.getClientProperty("tabKey");
                        createReplyContextFromLine(scopeTitle, tk, line);
                    } catch (Exception ex){
                        appendError("Reply failed: " + ex.getMessage());
                    }
                }
            }
        });
    }

    private String getLineAt(JTextArea area, int pos) throws BadLocationException {
        int start = Utilities.getRowStart(area, pos);
        int end = Utilities.getRowEnd(area, pos);
        if (start<0 || end<0 || end<=start) return null;
        return area.getText().substring(start, end).trim();
    }

    private Long lookupIdByLineOrReplyPrefix(String tabKey, String line){
        if (line == null) return null;
        Map<String, Long> byLine = tabLineToId.get(tabKey);
        if (byLine != null){
            Long id = byLine.get(line);
            if (id != null) return id;
        }
        if (line.startsWith("Reply to:")){
            Map<String, Long> pref = tabReplyPrefixToOrigId.get(tabKey);
            if (pref != null) return pref.get(line);
        }
        return null;
    }

    private void createReplyContextFromLine(String tabTitle, String tabKey, String line){
        String excerpt = extractExcerpt(line);
        if (excerpt != null && excerpt.length()>160) excerpt = excerpt.substring(0,160)+"…";
        String origFrom = parseOriginalFrom(line);
        Long id = lookupIdByLineOrReplyPrefix(tabKey, line);

        if (tabTitle.startsWith("Room #")){
            String room = tabTitle.substring("Room #".length());
            replyContext = new ReplyContext(
                    ReplyScope.ROOM, room, id, excerpt, origFrom,
                    "Room #" + room + (id!=null ? (" id=" + id) : "")
            );
            modeCombo.setSelectedItem("Room");
            modeCards.show(modeCardPanel, "Room");
            roomSendField.setText(room);
        } else if (tabTitle.startsWith("PM @")){
            String other = tabTitle.substring("PM @".length());
            replyContext = new ReplyContext(ReplyScope.PM, null, id, excerpt, origFrom, "PM @" + other);
            modeCombo.setSelectedItem("Private");
            modeCards.show(modeCardPanel, "Private");
            pmToField.setText(other);
        } else if (tabTitle.startsWith("MC [") && tabTitle.endsWith("]")){
            String inside = tabTitle.substring(4, tabTitle.length()-1);
            replyContext = new ReplyContext(ReplyScope.MC, null, id, excerpt, origFrom, "MC [" + inside + "]");
            modeCombo.setSelectedItem("Multicast");
            modeCards.show(modeCardPanel, "Multicast");
            mcToField.setText(inside);
        } else {
            replyContext = new ReplyContext(ReplyScope.PUBLIC, null, id, excerpt, origFrom, "Public");
            modeCombo.setSelectedItem("Public");
            modeCards.show(modeCardPanel, "Public");
        }
        replyLabel.setText(
                replyContext.displayTitle +
                        ((replyContext.excerpt==null || replyContext.excerpt.isEmpty()) ? "" : (" — \"" + replyContext.excerpt + "\""))
        );
        replyBar.setVisible(true);
    }

    private Long parseIdAtEnd(String line){
        Matcher m = ID_AT_END.matcher(line);
        if (m.find()){
            try { return Long.parseLong(m.group(1)); } catch (NumberFormatException ignore){}
        }
        return null;
    }

    private String parseOriginalFrom(String line){
        if (line == null) return null;
        String work = line.startsWith("↪︎ ") ? line.substring(2).trim() : line;
        if (work.startsWith("[")){
            int close = work.indexOf(']');
            if (close>1){
                return work.substring(1, close).trim();
            }
        }
        int colon = work.indexOf(':');
        if (colon>0){
            return work.substring(0, colon).trim();
        }
        return null;
    }

    private String stripEditedAndIdSuffix(String s){
        if (s == null) return "";
        return s
                .replaceFirst("\\s*\\(id=\\d+\\)\\s*$","")
                .replaceFirst("\\s*\\(edited\\)\\s*$","")
                .trim();
    }

    private String extractExcerpt(String line){
        if (line == null) return "";
        String work = line.startsWith("↪︎ ") ? line.substring(2).trim() : line;
        if (work.startsWith("Reply to:")){
            int idxRt = work.indexOf(':');
            if (idxRt >= 0 && idxRt+1 < work.length()){
                return stripEditedAndIdSuffix(work.substring(idxRt+1));
            }
            return stripEditedAndIdSuffix(work);
        }
        if (work.startsWith("[")){
            int close = work.indexOf(']');
            if (close>=0 && close+1 < work.length()){
                return stripEditedAndIdSuffix(work.substring(close+1).trim());
            }
        }
        int idx = work.indexOf(": ");
        if (idx>=0 && idx+2 <= work.length()){
            return stripEditedAndIdSuffix(work.substring(idx+2));
        }
        int idx2 = work.indexOf(':');
        if (idx2>=0 && idx2+1 <= work.length()){
            return stripEditedAndIdSuffix(work.substring(idx2+1));
        }
        return stripEditedAndIdSuffix(work);
    }

    private ReplyMeta buildReplyMetaForSend(ReplyScope defaultScope, String room, Long id){
        if (replyContext == null) return null;
        ReplyScope scope = replyContext.scope != null ? replyContext.scope : defaultScope;
        String ex = replyContext.excerpt;
        String from = replyContext.originalFrom;
        Long replyId = replyContext.replyToId;

        switch (scope){
            case ROOM: {
                String r = replyContext.room != null ? replyContext.room : room;
                Long rid = replyId != null ? replyId : id;
                return new ReplyMeta(ReplyScope.ROOM, r, rid, from, ex, null);
            }
            case PM:
                return new ReplyMeta(ReplyScope.PM, null, replyId, from, ex, null);
            case MC:
                return new ReplyMeta(ReplyScope.MC, null, replyId, from, ex, null);
            case PUBLIC:
            default:
                return new ReplyMeta(ReplyScope.PUBLIC, null, replyId, from, ex, null);
        }
    }

    private void clearReplyContext(){
        replyContext = null;
        replyLabel.setText("");
        replyBar.setVisible(false);
    }

    public static void main(String[] args){
        EventQueue.invokeLater(() -> new ChatClientGUI().setVisible(true));
    }
}