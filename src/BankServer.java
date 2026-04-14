import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Timer;
import java.util.TimerTask;

/**
 * BankServer — Main entry point for the Distributed Banking System server.
 *
 * ┌─────────────────────────────────────────────────────────────────────┐
 * │ Architecture (one BankServer = one distributed node): │
 * │ │
 * │ RMI Registry (port 1099) │
 * │ ├─ AuthService → AuthServiceImpl (port 1201) │
 * │ ├─ HeartbeatService → HeartbeatServiceImpl (port 1200) │
 * │ ├─ TransactionService1 → TransactionServiceImpl (port 1202) │
 * │ └─ TransactionService2 → TransactionServiceImpl (port 1203) │
 * │ │
 * │ Shared database: BankDatabase (thread-safe, in-memory) │
 * └─────────────────────────────────────────────────────────────────────┘
 *
 * ZeroTier multi-computer setup:
 * • Open ports 1099, 1200, 1201, 1202, 1203 in your firewall / ZeroTier rules.
 * • Enter your ZeroTier IP in the "Hostname / IP" field when starting.
 * • Clients add this IP to their server list and will auto-connect + failover.
 *
 * Ports summary (all must be open for ZeroTier):
 * 1099 — RMI Registry
 * 1200 — HeartbeatService (for client health-check polling)
 * 1201 — AuthService
 * 1202 — TransactionService1
 * 1203 — TransactionService2
 */
public class BankServer extends JFrame {

    // ─── Colors ───────────────────────────────────────────────────────────────
    private static final Color BG = new Color(18, 22, 30);
    private static final Color PANEL = new Color(28, 34, 46);
    private static final Color ACCENT = new Color(82, 160, 255);
    private static final Color SUCCESS = new Color(72, 199, 142);
    private static final Color DANGER = new Color(255, 99, 100);
    private static final Color TEXT = Color.WHITE;
    private static final Color SUBTEXT = new Color(150, 165, 190);

    private static final DateTimeFormatter LOG_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    // ─── Server state ─────────────────────────────────────────────────────────
    private Registry registry;
    private boolean running = false;

    // ─── UI components ────────────────────────────────────────────────────────
    private JTextField hostnameField;
    private JTextField portField;
    private JTextField serverNameField;
    private JButton startBtn;
    private JButton stopBtn;
    private JTextArea logArea;
    private JLabel statusLight;
    private JLabel statusLabel;
    private JLabel txCountLabel;
    private JLabel uptimeLabel;

    private long serverStartTime;
    private Timer uiRefreshTimer;

    // ─────────────────────────────────────────────────────────────────────────

    public BankServer() {
        super("Distributed Bank — Server Node");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(700, 620);
        setMinimumSize(new Dimension(600, 500));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG);
        setLayout(new BorderLayout(0, 0));

        add(buildTopBar(), BorderLayout.NORTH);
        add(buildCenter(), BorderLayout.CENTER);
        add(buildStatusBar(), BorderLayout.SOUTH);

        printWelcome();
    }

    // =========================================================================
    // Build UI
    // =========================================================================

    private JPanel buildTopBar() {
        JPanel bar = new JPanel(new BorderLayout(16, 0));
        bar.setBackground(new Color(14, 18, 26));
        bar.setBorder(new EmptyBorder(14, 20, 14, 20));

        // ── Title ──
        JLabel title = new JLabel("⬡  Distributed Banking Server");
        title.setFont(new Font("SansSerif", Font.BOLD, 18));
        title.setForeground(ACCENT);

        // ── Status indicator ──
        JPanel statusRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        statusRow.setOpaque(false);
        statusLight = new JLabel("●");
        statusLight.setFont(new Font("SansSerif", Font.BOLD, 18));
        statusLight.setForeground(DANGER);
        statusLabel = new JLabel("OFFLINE");
        statusLabel.setFont(new Font("Monospaced", Font.BOLD, 12));
        statusLabel.setForeground(DANGER);
        statusRow.add(statusLight);
        statusRow.add(statusLabel);

        bar.add(title, BorderLayout.WEST);
        bar.add(statusRow, BorderLayout.EAST);
        return bar;
    }

    private JPanel buildCenter() {
        JPanel center = new JPanel(new BorderLayout(0, 10));
        center.setBackground(BG);
        center.setBorder(new EmptyBorder(10, 16, 10, 16));

        center.add(buildConfigPanel(), BorderLayout.NORTH);
        center.add(buildLogPanel(), BorderLayout.CENTER);
        center.add(buildStatsPanel(), BorderLayout.SOUTH);
        return center;
    }

    private JPanel buildConfigPanel() {
        JPanel outer = new JPanel(new BorderLayout());
        outer.setBackground(PANEL);
        outer.setBorder(new CompoundBorder(
                new LineBorder(new Color(50, 62, 82), 1, true),
                new EmptyBorder(16, 20, 16, 20)));

        JLabel head = new JLabel("  Server Configuration");
        head.setFont(new Font("SansSerif", Font.BOLD, 13));
        head.setForeground(ACCENT);
        head.setBorder(new EmptyBorder(0, 0, 12, 0));

        // ── Fields grid ──
        JPanel grid = new JPanel(new GridLayout(3, 2, 10, 8));
        grid.setOpaque(false);

        serverNameField = configField("Server-A");
        hostnameField = configField("localhost");
        portField = configField("1099");

        grid.add(configLabel("Server Name:"));
        grid.add(serverNameField);
        grid.add(configLabel("Hostname / IP:"));
        grid.add(hostnameField);
        grid.add(configLabel("RMI Registry Port:"));
        grid.add(portField);

        // ── Hint ──
        JLabel hint = new JLabel(
                "<html><font color='#96A5BE'>💡 For ZeroTier: enter your ZeroTier IP in Hostname (e.g. 10.147.x.x)." +
                        " Open ports 1099, 1200–1203 in your firewall.</font></html>");
        hint.setFont(new Font("SansSerif", Font.PLAIN, 11));
        hint.setBorder(new EmptyBorder(8, 0, 0, 0));

        // ── Buttons ──
        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btnRow.setOpaque(false);
        startBtn = makeBtn("▶  Start Server", SUCCESS);
        stopBtn = makeBtn("■  Stop Server", DANGER);
        stopBtn.setEnabled(false);
        startBtn.addActionListener(e -> startServer());
        stopBtn.addActionListener(e -> stopServer());
        btnRow.add(stopBtn);
        btnRow.add(startBtn);

        outer.add(head, BorderLayout.NORTH);
        outer.add(grid, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setOpaque(false);
        bottom.add(hint, BorderLayout.CENTER);
        bottom.add(btnRow, BorderLayout.EAST);
        outer.add(bottom, BorderLayout.SOUTH);

        return outer;
    }

    private JPanel buildLogPanel() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(PANEL);
        p.setBorder(new CompoundBorder(
                new LineBorder(new Color(50, 62, 82), 1, true),
                new EmptyBorder(12, 16, 12, 16)));

        JLabel head = new JLabel("  Live Transaction Log");
        head.setFont(new Font("SansSerif", Font.BOLD, 13));
        head.setForeground(ACCENT);
        head.setBorder(new EmptyBorder(0, 0, 8, 0));

        logArea = new JTextArea();
        logArea.setEditable(false);
        logArea.setFont(new Font("Monospaced", Font.PLAIN, 11));
        logArea.setBackground(BG);
        logArea.setForeground(new Color(180, 200, 220));
        logArea.setLineWrap(true);

        JScrollPane scroll = new JScrollPane(logArea);
        scroll.setBorder(new LineBorder(new Color(40, 52, 70)));
        scroll.setPreferredSize(new Dimension(0, 220));

        JButton clearBtn = new JButton("Clear Log");
        styleSecondary(clearBtn);
        clearBtn.addActionListener(e -> logArea.setText(""));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(head, BorderLayout.WEST);
        header.add(clearBtn, BorderLayout.EAST);

        p.add(header, BorderLayout.NORTH);
        p.add(scroll, BorderLayout.CENTER);
        return p;
    }

    private JPanel buildStatsPanel() {
        JPanel p = new JPanel(new GridLayout(1, 3, 12, 0));
        p.setOpaque(false);

        txCountLabel = statCard("Transactions", "0");
        uptimeLabel = statCard("Uptime", "00:00:00");
        JLabel portCard = statCard("Ports Open", "1099, 1200–1203");

        p.add(txCountLabel.getParent());
        p.add(uptimeLabel.getParent());
        p.add(portCard.getParent());
        return p;
    }

    /** Creates a stat card and returns the value label for later updates. */
    private JLabel statCard(String title, String value) {
        JPanel card = new JPanel(new GridLayout(2, 1));
        card.setBackground(PANEL);
        card.setBorder(new CompoundBorder(
                new LineBorder(new Color(50, 62, 82), 1, true),
                new EmptyBorder(8, 14, 8, 14)));

        JLabel t = new JLabel(title);
        t.setFont(new Font("SansSerif", Font.PLAIN, 11));
        t.setForeground(SUBTEXT);

        JLabel v = new JLabel(value);
        v.setFont(new Font("SansSerif", Font.BOLD, 15));
        v.setForeground(TEXT);

        card.add(t);
        card.add(v);
        return v; // caller updates this label
    }

    private JPanel buildStatusBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        bar.setBackground(new Color(14, 18, 26));
        bar.setBorder(new EmptyBorder(2, 10, 2, 10));

        JLabel lbl = new JLabel("Demo accounts: raj/1234  user1/pass1  alice/alice1  bob/bob123");
        lbl.setFont(new Font("Monospaced", Font.PLAIN, 10));
        lbl.setForeground(SUBTEXT);
        bar.add(lbl);
        return bar;
    }

    // =========================================================================
    // Server Lifecycle
    // =========================================================================

    private void startServer() {
        String name = serverNameField.getText().trim();
        String host = hostnameField.getText().trim();
        String portStr = portField.getText().trim();

        if (name.isEmpty()) {
            appendLog("ERROR: Server name cannot be empty.", DANGER);
            return;
        }
        if (host.isEmpty()) {
            appendLog("ERROR: Hostname cannot be empty.", DANGER);
            return;
        }

        int port;
        try {
            port = Integer.parseInt(portStr);
        } catch (NumberFormatException e) {
            appendLog("ERROR: Invalid port number.", DANGER);
            return;
        }

        // Set RMI hostname so remote clients can connect (critical for ZeroTier)
        System.setProperty("java.rmi.server.hostname", host);
        appendLog("RMI hostname set to: " + host, SUBTEXT);

        startBtn.setEnabled(false);
        startBtn.setText("Starting...");

        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                registry = LocateRegistry.createRegistry(port);

                HeartbeatServiceImpl heartbeat = new HeartbeatServiceImpl(name);
                registry.rebind("HeartbeatService", heartbeat);

                AuthServiceImpl auth = new AuthServiceImpl();
                registry.rebind("AuthService", auth);

                TransactionServiceImpl ts1 = new TransactionServiceImpl("Node-1[" + name + "]",
                        TransactionServiceImpl.PORT_NODE1);
                registry.rebind("TransactionService1", ts1);

                TransactionServiceImpl ts2 = new TransactionServiceImpl("Node-2[" + name + "]",
                        TransactionServiceImpl.PORT_NODE2);
                registry.rebind("TransactionService2", ts2);

                return "OK";
            }

            @Override
            protected void done() {
                try {
                    get();
                    running = true;
                    serverStartTime = System.currentTimeMillis();
                    startBtn.setText("▶  Start Server");
                    startBtn.setEnabled(false);
                    stopBtn.setEnabled(true);
                    serverNameField.setEnabled(false);
                    hostnameField.setEnabled(false);
                    portField.setEnabled(false);

                    setStatusOnline();
                    appendLog("═══════════════════════════════════════════", SUBTEXT);
                    appendLog("Server '" + serverNameField.getText() + "' is ONLINE", SUCCESS);
                    appendLog("RMI Registry: " + host + ":" + port, TEXT);
                    appendLog("Services: AuthService, HeartbeatService, TransactionService1, TransactionService2",
                            TEXT);
                    appendLog("Fixed export ports: Heartbeat=1200 Auth=1201 TX1=1202 TX2=1203", TEXT);
                    appendLog("═══════════════════════════════════════════", SUBTEXT);

                    startUiRefresh();
                } catch (Exception ex) {
                    appendLog("STARTUP FAILED: " + ex.getCause().getMessage(), DANGER);
                    startBtn.setText("▶  Start Server");
                    startBtn.setEnabled(true);
                }
            }
        }.execute();
    }

    private void stopServer() {
        running = false;
        if (uiRefreshTimer != null)
            uiRefreshTimer.cancel();
        try {
            if (registry != null) {
                for (String name : registry.list())
                    registry.unbind(name);
            }
        } catch (Exception e) {
            /* ignore */ }

        appendLog("Server stopped.", DANGER);
        setStatusOffline();
        startBtn.setEnabled(true);
        stopBtn.setEnabled(false);
        serverNameField.setEnabled(true);
        hostnameField.setEnabled(true);
        portField.setEnabled(true);
    }

    // =========================================================================
    // UI Helpers
    // =========================================================================

    private void startUiRefresh() {
        uiRefreshTimer = new Timer("UI-Refresh", true);
        uiRefreshTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                if (!running)
                    return;
                long upSec = (System.currentTimeMillis() - serverStartTime) / 1000;
                long h = upSec / 3600, m = (upSec % 3600) / 60, s = upSec % 60;
                SwingUtilities.invokeLater(() -> {
                    txCountLabel.setText(String.valueOf(BankDatabase.getTxCount()));
                    uptimeLabel.setText(String.format("%02d:%02d:%02d", h, m, s));
                });
            }
        }, 1000, 1000);
    }

    private void setStatusOnline() {
        statusLight.setForeground(SUCCESS);
        statusLabel.setForeground(SUCCESS);
        statusLabel.setText("ONLINE");
    }

    private void setStatusOffline() {
        statusLight.setForeground(DANGER);
        statusLabel.setForeground(DANGER);
        statusLabel.setText("OFFLINE");
    }

    private void appendLog(String msg, Color color) {
        SwingUtilities.invokeLater(() -> {
            String time = "[" + LocalDateTime.now().format(LOG_FMT) + "] ";
            logArea.append(time + msg + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    private void printWelcome() {
        appendLog("Distributed Banking System — Server Node", ACCENT);
        appendLog("Configure hostname and port, then click Start.", SUBTEXT);
        appendLog("For ZeroTier: use your ZeroTier IP as Hostname.", SUBTEXT);
        appendLog("Required open ports: 1099, 1200, 1201, 1202, 1203", SUBTEXT);
    }

    private JTextField configField(String def) {
        JTextField f = new JTextField(def);
        f.setBackground(BG);
        f.setForeground(TEXT);
        f.setCaretColor(TEXT);
        f.setFont(new Font("Monospaced", Font.PLAIN, 12));
        f.setBorder(new CompoundBorder(
                new LineBorder(new Color(60, 75, 100), 1, true),
                new EmptyBorder(5, 8, 5, 8)));
        return f;
    }

    private JLabel configLabel(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(SUBTEXT);
        l.setFont(new Font("SansSerif", Font.PLAIN, 12));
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
        b.setPreferredSize(new Dimension(160, 34));
        return b;
    }

    private void styleSecondary(JButton b) {
        b.setBackground(new Color(45, 56, 75));
        b.setForeground(SUBTEXT);
        b.setFont(new Font("SansSerif", Font.PLAIN, 11));
        b.setFocusPainted(false);
        b.setBorderPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    // =========================================================================
    // Entry Point
    // =========================================================================

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception ignored) {
        }

        SwingUtilities.invokeLater(() -> {
            BankServer srv = new BankServer();
            srv.setVisible(true);
        });
    }
}
