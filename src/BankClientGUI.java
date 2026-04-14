import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.*;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.*;
import java.util.List;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * BankClientGUI — Full-featured Swing client for the Distributed Banking System.
 *
 * ── Distributed Features ──────────────────────────────────────────────────────
 *
 *  LOAD BALANCING
 *    The client keeps a list of server IPs. For each transaction it alternates
 *    between TransactionService1 and TransactionService2 (round-robin).
 *
 *  HEARTBEAT MONITORING
 *    A background timer pings HeartbeatService every 3 s.
 *    Status indicators in the UI turn green (alive) or red (down).
 *    After 3 consecutive missed pings → automatic failover.
 *
 *  FAULT TOLERANCE / FAILOVER
 *    If the active server becomes unreachable (any operation or heartbeat),
 *    the client automatically tries the next server in the list.
 *    The server table shows each server's live status.
 *
 *  ZEROTIER SUPPORT
 *    Users type in any IP (localhost, LAN IP, or ZeroTier IP like 10.x.x.x).
 *    Multiple IPs can be added for redundancy — the client uses them as a
 *    fallback chain.
 *
 * ── Screens ───────────────────────────────────────────────────────────────────
 *   1. CONNECTION — add server IPs, pick active server
 *   2. LOGIN / REGISTER — authenticate
 *   3. DASHBOARD — balance, deposit, withdraw, transfer, history, server status
 */
public class BankClientGUI extends JFrame {

    // ─── Colors ───────────────────────────────────────────────────────────────
    private static final Color BG      = new Color(18, 22, 30);
    private static final Color PANEL   = new Color(28, 34, 46);
    private static final Color ACCENT  = new Color(82, 160, 255);
    private static final Color SUCCESS = new Color(72, 199, 142);
    private static final Color DANGER  = new Color(255, 99, 100);
    private static final Color WARNING = new Color(255, 193, 7);
    private static final Color TEXT    = Color.WHITE;
    private static final Color SUBTEXT = new Color(150, 165, 190);

    // ─── RMI State ────────────────────────────────────────────────────────────
    private Registry          registry;
    private AuthService       authService;
    private TransactionService transService;
    private HeartbeatService   heartbeatService;
    private String             activeServerIP   = "";
    private String             loggedInUser     = null;

    /** All known server IPs, in priority order. */
    private final List<String> serverIPs  = new ArrayList<>(List.of("localhost"));
    /** Status per IP: "UNKNOWN", "ONLINE", "OFFLINE" */
    private final Map<String, String> serverStatus = new LinkedHashMap<>();

    /** Round-robin counter for load balancing between TX nodes. */
    private final AtomicInteger txRoundRobin = new AtomicInteger(0);

    // ─── Heartbeat ────────────────────────────────────────────────────────────
    private Timer  heartbeatTimer;
    private int    hbFailures = 0;
    private static final int MAX_HB_FAIL  = 3;
    private static final int HB_INTERVAL  = 3000; // ms

    // ─── UI Layout ────────────────────────────────────────────────────────────
    private CardLayout cards;
    private JPanel     root;
    private JLabel     statusBar;

    // Connection screen
    private JTextField  newIpField;
    private DefaultTableModel serverTableModel;
    private JTable      serverTable;

    // Login screen
    private JTextField   loginUserField;
    private JPasswordField loginPassField;
    private JTextField   regUserField;
    private JPasswordField regPassField;
    private JTextField   regBalField;

    // Dashboard
    private JLabel   balanceLabel;
    private JLabel   userLabel;
    private JLabel   serverNodeLabel;
    private JLabel   hbStatusLabel;
    private JLabel   hbDot;
    private JTextArea historyArea;

    // =========================================================================
    public BankClientGUI() {
        super("Distributed Bank — Client");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(600, 680);
        setMinimumSize(new Dimension(540, 580));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG);

        cards = new CardLayout();
        root  = new JPanel(cards);
        root.setBackground(BG);
        root.add(buildConnectionScreen(), "CONNECT");
        root.add(buildLoginScreen(),      "LOGIN");
        root.add(buildDashboard(),        "DASHBOARD");

        statusBar = new JLabel("  Welcome! Add a server IP to get started.");
        statusBar.setFont(new Font("Monospaced", Font.PLAIN, 11));
        statusBar.setForeground(SUBTEXT);
        statusBar.setOpaque(true);
        statusBar.setBackground(new Color(12, 15, 22));
        statusBar.setBorder(new EmptyBorder(4, 10, 4, 10));

        setLayout(new BorderLayout());
        add(root,       BorderLayout.CENTER);
        add(statusBar,  BorderLayout.SOUTH);

        // Initialise status map for default server
        serverStatus.put("localhost", "UNKNOWN");
        cards.show(root, "CONNECT");
    }

    // =========================================================================
    // ── SCREEN 1: CONNECTION ──────────────────────────────────────────────────
    // =========================================================================

    private JPanel buildConnectionScreen() {
        JPanel outer = new JPanel(new BorderLayout(0, 0));
        outer.setBackground(BG);

        // ── Header ──
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(new Color(14, 18, 26));
        header.setBorder(new EmptyBorder(20, 24, 20, 24));

        JLabel title = new JLabel("⬡  Distributed Bank — Connect to Server");
        title.setFont(new Font("SansSerif", Font.BOLD, 17));
        title.setForeground(ACCENT);

        JLabel sub = new JLabel("Add one or more server IPs. Clients auto-failover if a server goes down.");
        sub.setFont(new Font("SansSerif", Font.PLAIN, 11));
        sub.setForeground(SUBTEXT);

        header.add(title, BorderLayout.NORTH);
        header.add(sub,   BorderLayout.SOUTH);

        // ── Add server row ──
        JPanel addRow = new JPanel(new BorderLayout(8, 0));
        addRow.setBackground(PANEL);
        addRow.setBorder(new EmptyBorder(12, 16, 12, 16));

        JLabel ipLabel = new JLabel("Server IP:");
        ipLabel.setForeground(SUBTEXT);
        ipLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));

        newIpField = new JTextField("localhost");
        styleField(newIpField);

        JButton addBtn = makeBtn("Add Server", ACCENT);
        addBtn.setPreferredSize(new Dimension(120, 32));
        addBtn.addActionListener(e -> addServer());
        newIpField.addActionListener(e -> addServer());

        JLabel hint = new JLabel("e.g.  localhost  ·  192.168.x.x  ·  10.147.x.x (ZeroTier)");
        hint.setFont(new Font("SansSerif", Font.ITALIC, 10));
        hint.setForeground(new Color(100, 120, 150));

        JPanel ipRow = new JPanel(new BorderLayout(8, 0));
        ipRow.setOpaque(false);
        ipRow.add(ipLabel,  BorderLayout.WEST);
        ipRow.add(newIpField, BorderLayout.CENTER);
        ipRow.add(addBtn,   BorderLayout.EAST);

        addRow.add(ipRow,  BorderLayout.NORTH);
        addRow.add(hint,   BorderLayout.SOUTH);

        // ── Server table ──
        String[] cols = {"  Server IP", "  Status", "  Action"};
        serverTableModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        serverTable = new JTable(serverTableModel);
        styleTable(serverTable);
        serverTable.setRowHeight(30);

        JScrollPane tableScroll = new JScrollPane(serverTable);
        tableScroll.setBorder(new LineBorder(new Color(40, 52, 70)));
        tableScroll.getViewport().setBackground(BG);

        // ── Table buttons ──
        JPanel tableActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        tableActions.setOpaque(false);
        JButton pingAllBtn  = makeBtn("Ping All",     new Color(60, 80, 110));
        JButton removeBtn   = makeBtn("Remove",       new Color(80, 40, 40));
        JButton connectBtn  = makeBtn("Connect →",    SUCCESS);
        pingAllBtn.setPreferredSize(new Dimension(100, 30));
        removeBtn.setPreferredSize(new Dimension(100, 30));
        connectBtn.setPreferredSize(new Dimension(110, 30));

        pingAllBtn.addActionListener(e -> pingAllServers());
        removeBtn.addActionListener(e -> removeSelectedServer());
        connectBtn.addActionListener(e -> connectToSelectedServer());

        tableActions.add(pingAllBtn);
        tableActions.add(removeBtn);
        tableActions.add(connectBtn);

        JPanel center = new JPanel(new BorderLayout(0, 0));
        center.setBackground(BG);
        center.setBorder(new EmptyBorder(0, 16, 0, 16));
        center.add(addRow,       BorderLayout.NORTH);
        center.add(tableScroll,  BorderLayout.CENTER);
        center.add(tableActions, BorderLayout.SOUTH);

        // Populate initial row
        refreshServerTable();

        outer.add(header, BorderLayout.NORTH);
        outer.add(center, BorderLayout.CENTER);
        return outer;
    }

    private void addServer() {
        String ip = newIpField.getText().trim();
        if (ip.isEmpty()) { setStatus("Enter an IP address.", DANGER); return; }
        if (serverIPs.contains(ip)) { setStatus("Server already in list.", WARNING); return; }
        serverIPs.add(ip);
        serverStatus.put(ip, "UNKNOWN");
        refreshServerTable();
        newIpField.setText("");
        setStatus("Added " + ip + ". Click 'Ping All' to test, then select and Connect.", SUBTEXT);
    }

    private void removeSelectedServer() {
        int row = serverTable.getSelectedRow();
        if (row < 0) { setStatus("Select a server to remove.", WARNING); return; }
        String ip = (String) serverTableModel.getValueAt(row, 0);
        ip = ip.trim();
        serverIPs.remove(ip);
        serverStatus.remove(ip);
        refreshServerTable();
    }

    private void pingAllServers() {
        setStatus("Pinging all servers...", SUBTEXT);
        List<String> ips = new ArrayList<>(serverIPs);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() {
                for (String ip : ips) {
                    String result = "OFFLINE";
                    try {
                        Registry reg = LocateRegistry.getRegistry(ip, 1099);
                        HeartbeatService hb = (HeartbeatService) reg.lookup("HeartbeatService");
                        hb.ping();
                        result = "ONLINE";
                    } catch (Exception ignored) {}
                    String finalResult = result;
                    SwingUtilities.invokeLater(() -> {
                        serverStatus.put(ip, finalResult);
                        refreshServerTable();
                    });
                }
                return null;
            }
            @Override protected void done() {
                setStatus("Ping complete. Select a server and click Connect.", SUBTEXT);
            }
        }.execute();
    }

    private void refreshServerTable() {
        serverTableModel.setRowCount(0);
        for (String ip : serverIPs) {
            String status = serverStatus.getOrDefault(ip, "UNKNOWN");
            serverTableModel.addRow(new Object[]{"  " + ip, "  " + status, "Select"});
        }
        // Color rows by status
        serverTable.repaint();
    }

    private void connectToSelectedServer() {
        int row = serverTable.getSelectedRow();
        String ip;
        if (row >= 0) {
            ip = ((String) serverTableModel.getValueAt(row, 0)).trim();
        } else if (!serverIPs.isEmpty()) {
            ip = serverIPs.get(0);
        } else {
            setStatus("Add at least one server IP first.", DANGER);
            return;
        }

        setStatus("Connecting to " + ip + "...", SUBTEXT);
        final String targetIP = ip;
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception {
                connectToServer(targetIP);
                return targetIP;
            }
            @Override protected void done() {
                try {
                    String connected = get();
                    setStatus("Connected to " + connected + ". Please log in.", SUCCESS);
                    cards.show(root, "LOGIN");
                } catch (Exception ex) {
                    setStatus("Cannot connect to " + targetIP + ": " + getRootMsg(ex), DANGER);
                }
            }
        }.execute();
    }

    /** Open RMI connections to a specific server IP. */
    private void connectToServer(String ip) throws Exception {
        registry         = LocateRegistry.getRegistry(ip, 1099);
        authService      = (AuthService)      registry.lookup("AuthService");
        heartbeatService = (HeartbeatService) registry.lookup("HeartbeatService");
        transService     = pickTransactionService();
        activeServerIP   = ip;
        serverStatus.put(ip, "ONLINE");
    }

    // =========================================================================
    // ── SCREEN 2: LOGIN ───────────────────────────────────────────────────────
    // =========================================================================

    private JPanel buildLoginScreen() {
        JPanel outer = new JPanel(new GridBagLayout());
        outer.setBackground(BG);

        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(PANEL);
        card.setBorder(new CompoundBorder(
                new LineBorder(ACCENT, 1, true),
                new EmptyBorder(28, 36, 28, 36)));

        JLabel title = new JLabel("Distributed Bank");
        title.setFont(new Font("SansSerif", Font.BOLD, 22));
        title.setForeground(ACCENT);
        title.setAlignmentX(CENTER_ALIGNMENT);

        JLabel sub = new JLabel("Secure · Distributed · Fault-Tolerant");
        sub.setFont(new Font("SansSerif", Font.PLAIN, 11));
        sub.setForeground(SUBTEXT);
        sub.setAlignmentX(CENTER_ALIGNMENT);

        card.add(title);
        card.add(Box.createVerticalStrut(4));
        card.add(sub);
        card.add(Box.createVerticalStrut(20));

        JTabbedPane tabs = new JTabbedPane();
        tabs.setBackground(PANEL);
        tabs.setForeground(TEXT);
        tabs.setFont(new Font("SansSerif", Font.BOLD, 12));
        tabs.addTab("  Login  ",   buildLoginTab());
        tabs.addTab(" Register ",  buildRegisterTab());
        card.add(tabs);

        // Back to connection screen
        JButton backBtn = new JButton("← Change Server");
        styleSecondary(backBtn);
        backBtn.setAlignmentX(CENTER_ALIGNMENT);
        backBtn.addActionListener(e -> {
            stopHeartbeat();
            cards.show(root, "CONNECT");
        });
        card.add(Box.createVerticalStrut(12));
        card.add(backBtn);

        outer.add(card);
        return outer;
    }

    private JPanel buildLoginTab() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBackground(PANEL);
        p.setBorder(new EmptyBorder(16, 8, 8, 8));
        GridBagConstraints gc = gbc();

        loginUserField = formField();
        loginPassField = new JPasswordField();
        styleField(loginPassField);
        loginPassField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));

        addFormRow(p, gc, "Username", loginUserField, 0);
        addFormRow(p, gc, "Password", loginPassField, 1);

        JButton btn = makeBtn("Login", ACCENT);
        btn.addActionListener(e -> doLogin());
        loginPassField.addActionListener(e -> doLogin());

        gc.gridx = 0; gc.gridy = 2; gc.gridwidth = 2; gc.insets = new Insets(14, 0, 0, 0);
        p.add(btn, gc);
        return p;
    }

    private JPanel buildRegisterTab() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBackground(PANEL);
        p.setBorder(new EmptyBorder(16, 8, 8, 8));
        GridBagConstraints gc = gbc();

        regUserField = formField();
        regPassField = new JPasswordField();
        styleField(regPassField);
        regPassField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        regBalField  = formField();

        addFormRow(p, gc, "Username",          regUserField, 0);
        addFormRow(p, gc, "Password (min 4)",  regPassField, 1);
        addFormRow(p, gc, "Initial Balance $", regBalField,  2);

        JButton btn = makeBtn("Create Account", SUCCESS);
        btn.addActionListener(e -> doRegister());

        gc.gridx = 0; gc.gridy = 3; gc.gridwidth = 2; gc.insets = new Insets(14, 0, 0, 0);
        p.add(btn, gc);
        return p;
    }

    // =========================================================================
    // ── SCREEN 3: DASHBOARD ───────────────────────────────────────────────────
    // =========================================================================

    private JPanel buildDashboard() {
        JPanel panel = new JPanel(new BorderLayout(0, 0));
        panel.setBackground(BG);
        panel.add(buildDashTop(),                      BorderLayout.NORTH);
        panel.add((JComponent) buildDashCenter(),      BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildDashTop() {
        // ── User bar ──
        JPanel userBar = new JPanel(new BorderLayout(10, 0));
        userBar.setBackground(new Color(14, 18, 26));
        userBar.setBorder(new EmptyBorder(10, 18, 10, 18));

        userLabel = new JLabel("Welcome");
        userLabel.setFont(new Font("SansSerif", Font.BOLD, 14));
        userLabel.setForeground(TEXT);

        serverNodeLabel = new JLabel("Node: —");
        serverNodeLabel.setFont(new Font("Monospaced", Font.PLAIN, 10));
        serverNodeLabel.setForeground(SUBTEXT);

        JPanel leftCol = new JPanel(new GridLayout(2, 1, 0, 2));
        leftCol.setOpaque(false);
        leftCol.add(userLabel);
        leftCol.add(serverNodeLabel);

        // Heartbeat indicator
        hbDot = new JLabel("●");
        hbDot.setFont(new Font("SansSerif", Font.BOLD, 16));
        hbDot.setForeground(WARNING);
        hbStatusLabel = new JLabel("Checking…");
        hbStatusLabel.setFont(new Font("Monospaced", Font.PLAIN, 10));
        hbStatusLabel.setForeground(SUBTEXT);

        JPanel hbPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        hbPanel.setOpaque(false);
        hbPanel.add(hbDot);
        hbPanel.add(hbStatusLabel);

        JButton logoutBtn = makeBtn("Logout", new Color(60, 40, 50));
        logoutBtn.setPreferredSize(new Dimension(90, 30));
        logoutBtn.addActionListener(e -> doLogout());

        JPanel rightCol = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightCol.setOpaque(false);
        rightCol.add(hbPanel);
        rightCol.add(logoutBtn);

        userBar.add(leftCol,  BorderLayout.WEST);
        userBar.add(rightCol, BorderLayout.EAST);

        // ── Balance card ──
        JPanel balCard = new JPanel();
        balCard.setLayout(new BoxLayout(balCard, BoxLayout.Y_AXIS));
        balCard.setBackground(new Color(25, 55, 115));
        balCard.setBorder(new EmptyBorder(18, 30, 18, 30));

        JLabel balTitle = new JLabel("Account Balance");
        balTitle.setFont(new Font("SansSerif", Font.PLAIN, 11));
        balTitle.setForeground(new Color(160, 190, 255));
        balTitle.setAlignmentX(CENTER_ALIGNMENT);

        balanceLabel = new JLabel("$0.00");
        balanceLabel.setFont(new Font("SansSerif", Font.BOLD, 42));
        balanceLabel.setForeground(Color.WHITE);
        balanceLabel.setAlignmentX(CENTER_ALIGNMENT);

        JButton refreshBtn = new JButton("⟳ Refresh Balance");
        styleSecondary(refreshBtn);
        refreshBtn.setAlignmentX(CENTER_ALIGNMENT);
        refreshBtn.addActionListener(e -> refreshBalance());

        balCard.add(balTitle);
        balCard.add(Box.createVerticalStrut(4));
        balCard.add(balanceLabel);
        balCard.add(Box.createVerticalStrut(6));
        balCard.add(refreshBtn);

        JPanel top = new JPanel(new BorderLayout());
        top.add(userBar, BorderLayout.NORTH);
        top.add(balCard, BorderLayout.CENTER);
        return top;
    }

    private JComponent buildDashCenter() {
        JTabbedPane tabs = new JTabbedPane();
        tabs.setBackground(PANEL);
        tabs.setForeground(TEXT);
        tabs.setFont(new Font("SansSerif", Font.PLAIN, 12));
        tabs.addTab(" Deposit ",  buildDepositTab());
        tabs.addTab(" Withdraw ", buildWithdrawTab());
        tabs.addTab(" Transfer ", buildTransferTab());
        tabs.addTab(" History ",  buildHistoryTab());
        tabs.addTab(" Servers ",  buildServersTab());
        return tabs;
    }

    // ── Operation Tabs ────────────────────────────────────────────────────────

    private JPanel buildDepositTab() {
        JPanel p = opPanel("Deposit funds into your account.");
        JTextField amtField = formField();
        JButton btn = makeBtn("Deposit", SUCCESS);
        btn.addActionListener(e -> {
            double amt = parseAmt(amtField.getText());
            if (amt <= 0) { setStatus("Enter a valid positive amount.", DANGER); return; }
            runOp(() -> {
                String r = getTransactionService().deposit(loggedInUser, amt);
                SwingUtilities.invokeLater(() -> {
                    setStatus(r, r.startsWith("SUCCESS") ? SUCCESS : DANGER);
                    amtField.setText("");
                    refreshBalance();
                });
            });
        });
        p.add(formLabel("Amount ($):")); p.add(amtField);
        p.add(Box.createVerticalStrut(14)); p.add(btn);
        return p;
    }

    private JPanel buildWithdrawTab() {
        JPanel p = opPanel("Withdraw funds from your account.");
        JTextField amtField = formField();
        JButton btn = makeBtn("Withdraw", DANGER);
        btn.addActionListener(e -> {
            double amt = parseAmt(amtField.getText());
            if (amt <= 0) { setStatus("Enter a valid positive amount.", DANGER); return; }
            runOp(() -> {
                String r = getTransactionService().withdraw(loggedInUser, amt);
                SwingUtilities.invokeLater(() -> {
                    setStatus(r, r.startsWith("SUCCESS") ? SUCCESS : DANGER);
                    amtField.setText("");
                    refreshBalance();
                });
            });
        });
        p.add(formLabel("Amount ($):")); p.add(amtField);
        p.add(Box.createVerticalStrut(14)); p.add(btn);
        return p;
    }

    private JPanel buildTransferTab() {
        JPanel p = opPanel("Transfer money to another account holder.");
        JTextField recipientField = formField();
        JTextField amtField       = formField();
        JButton btn = makeBtn("Transfer", ACCENT);
        btn.addActionListener(e -> {
            String to  = recipientField.getText().trim();
            double amt = parseAmt(amtField.getText());
            if (to.isEmpty()) { setStatus("Enter recipient username.", DANGER); return; }
            if (amt <= 0)     { setStatus("Enter a valid positive amount.", DANGER); return; }
            runOp(() -> {
                String r = getTransactionService().transfer(loggedInUser, to, amt);
                SwingUtilities.invokeLater(() -> {
                    setStatus(r, r.startsWith("SUCCESS") ? SUCCESS : DANGER);
                    if (r.startsWith("SUCCESS")) {
                        recipientField.setText(""); amtField.setText("");
                        refreshBalance();
                    }
                });
            });
        });
        p.add(formLabel("Recipient Username:")); p.add(recipientField);
        p.add(Box.createVerticalStrut(8));
        p.add(formLabel("Amount ($):"));         p.add(amtField);
        p.add(Box.createVerticalStrut(14));      p.add(btn);
        return p;
    }

    private JPanel buildHistoryTab() {
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setBackground(PANEL);
        p.setBorder(new EmptyBorder(14, 18, 14, 18));

        JLabel desc = new JLabel("Your recent transactions (newest first).");
        desc.setFont(new Font("SansSerif", Font.PLAIN, 11));
        desc.setForeground(SUBTEXT);

        historyArea = new JTextArea();
        historyArea.setEditable(false);
        historyArea.setFont(new Font("Monospaced", Font.PLAIN, 11));
        historyArea.setBackground(BG);
        historyArea.setForeground(new Color(180, 200, 220));
        historyArea.setLineWrap(true);

        JScrollPane scroll = new JScrollPane(historyArea);
        scroll.setBorder(new LineBorder(new Color(40, 55, 80)));

        JButton loadBtn = makeBtn("Load History", ACCENT);
        loadBtn.addActionListener(e -> loadHistory());

        p.add(desc,    BorderLayout.NORTH);
        p.add(scroll,  BorderLayout.CENTER);
        p.add(loadBtn, BorderLayout.SOUTH);
        return p;
    }

    private JPanel buildServersTab() {
        JPanel p = new JPanel(new BorderLayout(0, 10));
        p.setBackground(PANEL);
        p.setBorder(new EmptyBorder(14, 18, 14, 18));

        JLabel title = new JLabel("Server Cluster Status — Live Heartbeat Monitor");
        title.setFont(new Font("SansSerif", Font.BOLD, 12));
        title.setForeground(ACCENT);

        JTextArea serverInfoArea = new JTextArea();
        serverInfoArea.setEditable(false);
        serverInfoArea.setFont(new Font("Monospaced", Font.PLAIN, 11));
        serverInfoArea.setBackground(BG);
        serverInfoArea.setForeground(new Color(180, 200, 220));

        JScrollPane scroll = new JScrollPane(serverInfoArea);
        scroll.setBorder(new LineBorder(new Color(40, 55, 80)));

        JButton refreshServers = makeBtn("Refresh Server Status", new Color(60, 80, 110));
        refreshServers.addActionListener(e -> {
            new SwingWorker<String, Void>() {
                @Override protected String doInBackground() throws Exception {
                    StringBuilder sb = new StringBuilder();
                    sb.append("Active server: ").append(activeServerIP).append("\n\n");
                    for (String ip : serverIPs) {
                        sb.append("Server: ").append(ip).append("\n");
                        try {
                            Registry reg = LocateRegistry.getRegistry(ip, 1099);
                            HeartbeatService hb = (HeartbeatService) reg.lookup("HeartbeatService");
                            String status = hb.getStatus();
                            sb.append("  Status: ONLINE\n  Info: ").append(status).append("\n");
                        } catch (Exception ex) {
                            sb.append("  Status: OFFLINE (").append(ex.getMessage()).append(")\n");
                        }
                        sb.append("\n");
                    }
                    return sb.toString();
                }
                @Override protected void done() {
                    try { serverInfoArea.setText(get()); }
                    catch (Exception ex) { serverInfoArea.setText("Error: " + ex.getMessage()); }
                }
            }.execute();
        });

        JButton switchBtn = makeBtn("Manual Failover", WARNING);
        switchBtn.addActionListener(e -> manualFailover());

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        btnRow.setOpaque(false);
        btnRow.add(refreshServers);
        btnRow.add(switchBtn);

        p.add(title,    BorderLayout.NORTH);
        p.add(scroll,   BorderLayout.CENTER);
        p.add(btnRow,   BorderLayout.SOUTH);
        return p;
    }

    // =========================================================================
    // ── Actions ───────────────────────────────────────────────────────────────
    // =========================================================================

    private void doLogin() {
        String user = loginUserField.getText().trim();
        String pass = new String(loginPassField.getPassword());
        if (user.isEmpty() || pass.isEmpty()) {
            setStatus("Username and password required.", DANGER); return;
        }
        setStatus("Authenticating...", SUBTEXT);
        new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() throws Exception {
                return authService.login(user, pass);
            }
            @Override protected void done() {
                try {
                    if (get()) {
                        loggedInUser = user;
                        userLabel.setText("Welcome, " + user);
                        loginPassField.setText("");
                        setStatus("Login successful. Connected to: " + activeServerIP, SUCCESS);
                        refreshBalance();
                        cards.show(root, "DASHBOARD");
                        startHeartbeat();
                    } else {
                        setStatus("Invalid credentials or account locked (5 failed attempts = 60s lockout).", DANGER);
                    }
                } catch (Exception ex) {
                    setStatus("Login error: " + getRootMsg(ex), DANGER);
                }
            }
        }.execute();
    }

    private void doRegister() {
        String user  = regUserField.getText().trim();
        String pass  = new String(regPassField.getPassword());
        double bal   = parseAmt(regBalField.getText());
        if (user.isEmpty() || pass.isEmpty()) {
            setStatus("Username and password required.", DANGER); return;
        }
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception {
                return authService.register(user, pass, bal);
            }
            @Override protected void done() {
                try {
                    String r = get();
                    setStatus(r, r.startsWith("SUCCESS") ? SUCCESS : DANGER);
                    if (r.startsWith("SUCCESS")) {
                        regUserField.setText(""); regPassField.setText(""); regBalField.setText("");
                    }
                } catch (Exception ex) {
                    setStatus("Registration error: " + getRootMsg(ex), DANGER);
                }
            }
        }.execute();
    }

    private void doLogout() {
        stopHeartbeat();
        loggedInUser = null;
        transService = null;
        balanceLabel.setText("$0.00");
        if (historyArea != null) historyArea.setText("");
        setStatus("Logged out.", SUBTEXT);
        cards.show(root, "LOGIN");
    }

    private void refreshBalance() {
        if (transService == null || loggedInUser == null) return;
        new SwingWorker<Double, Void>() {
            @Override protected Double doInBackground() throws Exception {
                return getTransactionService().getBalance(loggedInUser);
            }
            @Override protected void done() {
                try {
                    balanceLabel.setText(String.format("$%.2f", get()));
                    serverNodeLabel.setText("Node: " + transService.getServerInfo());
                } catch (Exception ex) {
                    setStatus("Balance error: " + getRootMsg(ex), DANGER);
                    attemptFailover();
                }
            }
        }.execute();
    }

    private void loadHistory() {
        if (transService == null || loggedInUser == null) return;
        new SwingWorker<List<String>, Void>() {
            @Override protected List<String> doInBackground() throws Exception {
                return getTransactionService().getTransactionHistory(loggedInUser);
            }
            @Override protected void done() {
                try {
                    List<String> hist = get();
                    if (hist.isEmpty()) historyArea.setText("No transactions yet.");
                    else {
                        StringBuilder sb = new StringBuilder();
                        hist.forEach(h -> sb.append(h).append("\n"));
                        historyArea.setText(sb.toString());
                        historyArea.setCaretPosition(0);
                    }
                } catch (Exception ex) {
                    historyArea.setText("Error: " + ex.getMessage());
                }
            }
        }.execute();
    }

    // =========================================================================
    // ── Load Balancing ────────────────────────────────────────────────────────
    // =========================================================================

    /**
     * Round-robin load balancer: alternates between TransactionService1
     * and TransactionService2 on each call.
     */
    private TransactionService getTransactionService() {
        int n = txRoundRobin.getAndIncrement();
        String name = (n % 2 == 0) ? "TransactionService1" : "TransactionService2";
        try {
            TransactionService ts = (TransactionService) registry.lookup(name);
            transService = ts;
            SwingUtilities.invokeLater(() ->
                    serverNodeLabel.setText("Node: " + name + " @ " + activeServerIP));
            return ts;
        } catch (Exception e) {
            // One node is down — fall back to the other
            String fallback = name.equals("TransactionService1") ? "TransactionService2" : "TransactionService1";
            try {
                TransactionService ts = (TransactionService) registry.lookup(fallback);
                transService = ts;
                return ts;
            } catch (Exception ex) {
                // Both nodes on this server are down — failover to next server
                attemptFailover();
                return transService; // may be null; handled by caller
            }
        }
    }

    private TransactionService pickTransactionService() throws Exception {
        try {
            return (TransactionService) registry.lookup("TransactionService1");
        } catch (Exception e) {
            return (TransactionService) registry.lookup("TransactionService2");
        }
    }

    // =========================================================================
    // ── Heartbeat & Fault Tolerance ───────────────────────────────────────────
    // =========================================================================

    private void startHeartbeat() {
        hbFailures = 0;
        heartbeatTimer = new Timer("HeartbeatTimer", true);
        heartbeatTimer.scheduleAtFixedRate(new TimerTask() {
            @Override public void run() { checkHeartbeat(); }
        }, 1000, HB_INTERVAL);
    }

    private void stopHeartbeat() {
        if (heartbeatTimer != null) heartbeatTimer.cancel();
        heartbeatTimer = null;
    }

    /**
     * Check if active server is alive. Called every 3 s from background timer.
     * 3 consecutive failures → automatic failover to next server.
     */
    private void checkHeartbeat() {
        if (heartbeatService == null) return;
        try {
            heartbeatService.ping();
            hbFailures = 0;
            SwingUtilities.invokeLater(() -> {
                hbDot.setForeground(SUCCESS);
                hbStatusLabel.setText("Server OK · " + activeServerIP);
            });
        } catch (Exception e) {
            hbFailures++;
            int remaining = MAX_HB_FAIL - hbFailures;
            SwingUtilities.invokeLater(() -> {
                hbDot.setForeground(WARNING);
                hbStatusLabel.setText("Ping failed (" + hbFailures + "/" + MAX_HB_FAIL + ")");
            });
            if (hbFailures >= MAX_HB_FAIL) {
                SwingUtilities.invokeLater(() -> {
                    hbDot.setForeground(DANGER);
                    hbStatusLabel.setText("Server DOWN — failing over…");
                    setStatus("⚠ Server " + activeServerIP + " is DOWN. Auto-reconnecting…", DANGER);
                    attemptFailover();
                });
            }
        }
    }

    /**
     * Failover: try each server in the list until one responds.
     * Called automatically by heartbeat or when any operation fails.
     */
    private void attemptFailover() {
        serverStatus.put(activeServerIP, "OFFLINE");
        String failed = activeServerIP;

        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception {
                for (String ip : serverIPs) {
                    if (ip.equals(failed)) continue;
                    try {
                        connectToServer(ip);
                        hbFailures = 0;
                        return ip;
                    } catch (Exception ignored) {
                        serverStatus.put(ip, "OFFLINE");
                    }
                }
                throw new Exception("All servers unreachable.");
            }
            @Override protected void done() {
                try {
                    String newIP = get();
                    setStatus("✓ Failed over to " + newIP, SUCCESS);
                    hbDot.setForeground(SUCCESS);
                    hbStatusLabel.setText("Reconnected · " + newIP);
                } catch (Exception ex) {
                    setStatus("✗ All servers unreachable. Please check connectivity.", DANGER);
                    hbDot.setForeground(DANGER);
                    hbStatusLabel.setText("All servers DOWN");
                }
            }
        }.execute();
    }

    private void manualFailover() {
        setStatus("Manual failover requested…", WARNING);
        attemptFailover();
    }

    // =========================================================================
    // ── Helpers ───────────────────────────────────────────────────────────────
    // =========================================================================

    private void runOp(RmiTask task) {
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                task.run(); return null;
            }
            @Override protected void done() {
                try { get(); }
                catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        setStatus("Operation error: " + getRootMsg(ex), DANGER);
                        attemptFailover();
                    });
                }
            }
        }.execute();
    }

    @FunctionalInterface interface RmiTask { void run() throws Exception; }

    private void setStatus(String msg, Color c) {
        SwingUtilities.invokeLater(() -> { statusBar.setText("  " + msg); statusBar.setForeground(c); });
    }

    private String getRootMsg(Exception ex) {
        Throwable t = ex;
        while (t.getCause() != null) t = t.getCause();
        return t.getMessage() != null ? t.getMessage() : ex.getClass().getSimpleName();
    }

    private double parseAmt(String s) {
        try { return Double.parseDouble(s.trim()); } catch (NumberFormatException e) { return -1; }
    }

    // ── Styling helpers ───────────────────────────────────────────────────────

    private JPanel opPanel(String hint) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(PANEL);
        p.setBorder(new EmptyBorder(18, 24, 18, 24));
        JLabel h = new JLabel(hint);
        h.setFont(new Font("SansSerif", Font.PLAIN, 11));
        h.setForeground(SUBTEXT);
        h.setAlignmentX(LEFT_ALIGNMENT);
        p.add(h);
        p.add(Box.createVerticalStrut(14));
        return p;
    }

    private JTextField formField() {
        JTextField f = new JTextField();
        styleField(f);
        return f;
    }

    private void styleField(JTextField f) {
        f.setBackground(BG);
        f.setForeground(TEXT);
        f.setCaretColor(TEXT);
        f.setFont(new Font("SansSerif", Font.PLAIN, 13));
        f.setBorder(new CompoundBorder(
                new LineBorder(new Color(60, 75, 100), 1, true),
                new EmptyBorder(6, 8, 6, 8)));
        f.setAlignmentX(LEFT_ALIGNMENT);
        f.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
    }

    private JLabel formLabel(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(SUBTEXT);
        l.setFont(new Font("SansSerif", Font.PLAIN, 12));
        l.setAlignmentX(LEFT_ALIGNMENT);
        return l;
    }

    private JButton makeBtn(String text, Color bg) {
        JButton b = new JButton(text);
        b.setBackground(bg);
        b.setForeground(Color.WHITE);
        b.setFont(new Font("SansSerif", Font.BOLD, 12));
        b.setFocusPainted(false);
        b.setBorderPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setAlignmentX(LEFT_ALIGNMENT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        return b;
    }

    private void styleSecondary(JButton b) {
        b.setBackground(new Color(40, 52, 70));
        b.setForeground(SUBTEXT);
        b.setFont(new Font("SansSerif", Font.PLAIN, 11));
        b.setFocusPainted(false);
        b.setBorderPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private void styleTable(JTable t) {
        t.setBackground(BG);
        t.setForeground(TEXT);
        t.setGridColor(new Color(40, 52, 70));
        t.setFont(new Font("Monospaced", Font.PLAIN, 12));
        t.getTableHeader().setBackground(PANEL);
        t.getTableHeader().setForeground(SUBTEXT);
        t.setSelectionBackground(new Color(40, 70, 120));
        t.setSelectionForeground(TEXT);
    }

    private GridBagConstraints gbc() {
        GridBagConstraints gc = new GridBagConstraints();
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(4, 0, 4, 8);
        return gc;
    }

    private void addFormRow(JPanel p, GridBagConstraints gc, String label, JComponent field, int row) {
        gc.gridx = 0; gc.gridy = row; gc.gridwidth = 1; gc.weightx = 0.3;
        JLabel l = new JLabel(label); l.setForeground(SUBTEXT);
        l.setFont(new Font("SansSerif", Font.PLAIN, 12));
        p.add(l, gc);
        gc.gridx = 1; gc.weightx = 0.7;
        p.add(field, gc);
    }

    // =========================================================================
    public static void main(String[] args) {
        try { UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName()); }
        catch (Exception ignored) {}
        SwingUtilities.invokeLater(() -> new BankClientGUI().setVisible(true));
    }
}
