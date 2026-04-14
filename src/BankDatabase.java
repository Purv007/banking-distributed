import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * BankDatabase — Thread-safe, shared in-memory database.
 *
 * All methods are synchronized or use concurrent collections so multiple
 * TransactionService threads can safely read and write at the same time.
 *
 * In a real production system this would be a distributed database
 * (e.g. PostgreSQL with replication, or Cassandra). For this course
 * project, static shared state serves the same purpose within one JVM.
 */
public class BankDatabase {

    // ─── Storage ──────────────────────────────────────────────────────────────
    private static final ConcurrentHashMap<String, Double>                    accounts    = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, String>                    passwords   = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, CopyOnWriteArrayList<String>> userHistory = new ConcurrentHashMap<>();
    private static final CopyOnWriteArrayList<String>                         globalLog   = new CopyOnWriteArrayList<>();
    private static final AtomicLong                                           txCount     = new AtomicLong(0);

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // ─── Demo accounts loaded on first use ────────────────────────────────────
    static {
        createAccount("purv",   "1234",   10000.0);
        createAccount("user1", "pass1",   5000.0);
        createAccount("alice", "alice1",  2500.0);
        createAccount("bob",   "bob123",  7500.0);
        log("SYSTEM", "Database ready — 4 demo accounts loaded.");
    }

    // ─── Account Management ───────────────────────────────────────────────────

    /** Create a new account. Returns false if the username already exists. */
    public static synchronized boolean createAccount(String user, String rawPass, double balance) {
        if (accounts.containsKey(user)) return false;
        accounts.put(user, balance);
        passwords.put(user, sha256(rawPass));
        userHistory.put(user, new CopyOnWriteArrayList<>());
        return true;
    }

    public static boolean userExists(String user) {
        return accounts.containsKey(user);
    }

    public static boolean authenticate(String user, String rawPass) {
        String stored = passwords.get(user);
        return stored != null && stored.equals(sha256(rawPass));
    }

    // ─── Balance Operations (all synchronized for atomicity) ──────────────────

    public static synchronized double getBalance(String user) {
        return accounts.getOrDefault(user, -1.0);
    }

    /**
     * Deposit amount into account.
     * @return new balance, or -1 if account not found
     */
    public static synchronized double deposit(String user, double amount) {
        if (!accounts.containsKey(user)) return -1.0;
        double next = accounts.get(user) + amount;
        accounts.put(user, next);
        txCount.incrementAndGet();
        return next;
    }

    /**
     * Withdraw amount from account.
     * @return new balance, -1 if not found, -2 if insufficient funds
     */
    public static synchronized double withdraw(String user, double amount) {
        if (!accounts.containsKey(user)) return -1.0;
        double cur = accounts.get(user);
        if (cur < amount) return -2.0;
        double next = cur - amount;
        accounts.put(user, next);
        txCount.incrementAndGet();
        return next;
    }

    /**
     * Atomic transfer between two accounts.
     * @return "OK", "ERR:NO_FROM", "ERR:NO_TO", or "ERR:FUNDS"
     */
    public static synchronized String transfer(String from, String to, double amount) {
        if (!accounts.containsKey(from)) return "ERR:NO_FROM";
        if (!accounts.containsKey(to))   return "ERR:NO_TO";
        double fromBal = accounts.get(from);
        if (fromBal < amount) return "ERR:FUNDS";
        accounts.put(from, fromBal - amount);
        accounts.put(to, accounts.get(to) + amount);
        txCount.incrementAndGet();
        return "OK";
    }

    // ─── Transaction Logging ─────────────────────────────────────────────────

    public static void log(String actor, String message) {
        String entry = "[" + LocalDateTime.now().format(FMT) + "] [" + actor + "] " + message;
        globalLog.add(entry);
        if (!"SYSTEM".equals(actor) && userHistory.containsKey(actor)) {
            userHistory.get(actor).add(entry);
        }
    }

    public static List<String> getUserHistory(String user) {
        CopyOnWriteArrayList<String> list = userHistory.get(user);
        if (list == null) return Collections.emptyList();
        List<String> copy = new ArrayList<>(list);
        Collections.reverse(copy);
        return copy;
    }

    public static List<String> getFullLog() {
        List<String> copy = new ArrayList<>(globalLog);
        Collections.reverse(copy);
        return copy;
    }

    public static long getTxCount() { return txCount.get(); }

    // ─── Password Hashing ─────────────────────────────────────────────────────

    public static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }
}
