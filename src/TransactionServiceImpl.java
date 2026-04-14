import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * TransactionServiceImpl — Handles all banking operations.
 *
 * Two instances run per server (TransactionService1 and TransactionService2),
 * each exported on a fixed port for ZeroTier compatibility:
 *   TransactionService1 → port 1202
 *   TransactionService2 → port 1203
 *
 * The client picks between them in round-robin for load balancing.
 * Both share the same BankDatabase (thread-safe static state).
 *
 * Load Balancing: client alternates between Service1 and Service2.
 * Fault Tolerance: if one service is unreachable, client falls back to the other.
 */
public class TransactionServiceImpl extends UnicastRemoteObject implements TransactionService {

    // Fixed export ports — required for ZeroTier / ngrok TCP
    public static final int PORT_NODE1 = 1202;
    public static final int PORT_NODE2 = 1203;

    private final String     serverId;
    private final AtomicLong requestCount = new AtomicLong(0);

    public TransactionServiceImpl(String serverId, int exportPort) throws RemoteException {
        super(exportPort);
        this.serverId = serverId;
        System.out.println("[" + serverId + "] Transaction node started on port " + exportPort);
    }

    // ─── Balance ─────────────────────────────────────────────────────────────

    @Override
    public double getBalance(String user) throws RemoteException {
        requireUser(user);
        requestCount.incrementAndGet();
        double bal = BankDatabase.getBalance(user);
        if (bal < 0) throw new RemoteException("Account not found: " + user);
        BankDatabase.log(user, "[" + serverId + "] Balance checked: $" + fmt(bal));
        System.out.printf("[%s] BALANCE %s → $%.2f%n", serverId, user, bal);
        return bal;
    }

    // ─── Deposit ─────────────────────────────────────────────────────────────

    @Override
    public String deposit(String user, double amount) throws RemoteException {
        requireUser(user);
        requirePositive(amount);
        requestCount.incrementAndGet();

        double newBal = BankDatabase.deposit(user, amount);
        if (newBal < 0) return "ERROR: Account not found.";

        String msg = String.format("Deposited $%.2f  →  Balance: $%.2f", amount, newBal);
        BankDatabase.log(user, "[" + serverId + "] DEPOSIT $" + fmt(amount) + " | Bal: $" + fmt(newBal));
        System.out.printf("[%s] DEPOSIT %s +$%.2f bal $%.2f%n", serverId, user, amount, newBal);
        return "SUCCESS: " + msg;
    }

    // ─── Withdraw ────────────────────────────────────────────────────────────

    @Override
    public String withdraw(String user, double amount) throws RemoteException {
        requireUser(user);
        requirePositive(amount);
        requestCount.incrementAndGet();

        double result = BankDatabase.withdraw(user, amount);
        if (result == -1.0) return "ERROR: Account not found.";
        if (result == -2.0) {
            double avail = BankDatabase.getBalance(user);
            return String.format("ERROR: Insufficient funds. Available: $%.2f, Requested: $%.2f", avail, amount);
        }

        String msg = String.format("Withdrew $%.2f  →  Balance: $%.2f", amount, result);
        BankDatabase.log(user, "[" + serverId + "] WITHDRAW $" + fmt(amount) + " | Bal: $" + fmt(result));
        System.out.printf("[%s] WITHDRAW %s -$%.2f bal $%.2f%n", serverId, user, amount, result);
        return "SUCCESS: " + msg;
    }

    // ─── Transfer ────────────────────────────────────────────────────────────

    @Override
    public String transfer(String from, String to, double amount) throws RemoteException {
        if (from == null || from.isBlank()) throw new RemoteException("Sender username required.");
        if (to == null || to.isBlank())     throw new RemoteException("Recipient username required.");
        if (from.equals(to))                return "ERROR: Cannot transfer to your own account.";
        requirePositive(amount);
        requestCount.incrementAndGet();

        String result = BankDatabase.transfer(from, to, amount);
        switch (result) {
            case "OK":
                double bal = BankDatabase.getBalance(from);
                String msg = String.format("Transferred $%.2f to '%s'  →  Your balance: $%.2f", amount, to, bal);
                BankDatabase.log(from, "[" + serverId + "] TRANSFER $" + fmt(amount) + " to " + to + " | Bal: $" + fmt(bal));
                BankDatabase.log(to,   "[" + serverId + "] RECEIVED $" + fmt(amount) + " from " + from);
                System.out.printf("[%s] TRANSFER %s → %s $%.2f%n", serverId, from, to, amount);
                return "SUCCESS: " + msg;
            case "ERR:NO_FROM":   return "ERROR: Your account was not found.";
            case "ERR:NO_TO":     return "ERROR: Recipient '" + to + "' not found.";
            case "ERR:FUNDS":
                return String.format("ERROR: Insufficient funds. Available: $%.2f", BankDatabase.getBalance(from));
            default:              return "ERROR: Transfer failed.";
        }
    }

    // ─── History ─────────────────────────────────────────────────────────────

    @Override
    public List<String> getTransactionHistory(String user) throws RemoteException {
        requireUser(user);
        List<String> hist = BankDatabase.getUserHistory(user);
        System.out.printf("[%s] HISTORY %s (%d entries)%n", serverId, user, hist.size());
        return hist;
    }

    // ─── Metadata ────────────────────────────────────────────────────────────

    @Override
    public String getServerInfo() throws RemoteException {
        return serverId + " (requests: " + requestCount.get() + ")";
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private void requireUser(String u) throws RemoteException {
        if (u == null || u.isBlank()) throw new RemoteException("Username is required.");
    }

    private void requirePositive(double v) throws RemoteException {
        if (v <= 0) throw new RemoteException("Amount must be > 0. Got: " + v);
    }

    private String fmt(double v) { return String.format("%.2f", v); }
}
