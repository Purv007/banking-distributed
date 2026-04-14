import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AuthServiceImpl — Handles login and registration.
 *
 * Security features:
 *  - SHA-256 password hashing (via BankDatabase.sha256)
 *  - Account lockout after 5 failed login attempts (resets after 60 s)
 *
 * Uses FIXED EXPORT PORT 1201 for ZeroTier / ngrok compatibility.
 */
public class AuthServiceImpl extends UnicastRemoteObject implements AuthService {

    public static final int EXPORT_PORT = 1201;

    private static final int  MAX_FAILS       = 5;
    private static final long LOCKOUT_MS      = 60_000; // 1 minute

    private final ConcurrentHashMap<String, Integer> failCount  = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long>    lockUntil  = new ConcurrentHashMap<>();

    public AuthServiceImpl() throws RemoteException {
        super(EXPORT_PORT);
    }

    @Override
    public boolean login(String user, String pass) throws RemoteException {
        if (user == null || pass == null) return false;

        // Check lockout
        Long until = lockUntil.get(user);
        if (until != null) {
            if (System.currentTimeMillis() < until) {
                BankDatabase.log("AUTH", "Blocked locked account: " + user);
                System.out.println("[AUTH] Blocked (locked): " + user);
                return false;
            } else {
                // Lockout expired
                lockUntil.remove(user);
                failCount.remove(user);
            }
        }

        boolean ok = BankDatabase.authenticate(user, pass);

        if (ok) {
            failCount.remove(user);
            BankDatabase.log(user, "LOGIN successful.");
            System.out.println("[AUTH] Login OK: " + user);
        } else {
            int n = failCount.merge(user, 1, Integer::sum);
            System.out.println("[AUTH] Failed attempt " + n + " for: " + user);
            BankDatabase.log("AUTH", "Failed login attempt " + n + " for " + user);
            if (n >= MAX_FAILS) {
                lockUntil.put(user, System.currentTimeMillis() + LOCKOUT_MS);
                System.out.println("[AUTH] Account LOCKED: " + user);
            }
        }
        return ok;
    }

    @Override
    public String register(String user, String pass, double initialBalance) throws RemoteException {
        if (user == null || user.isBlank())      return "ERROR: Username cannot be empty.";
        if (pass == null || pass.length() < 4)   return "ERROR: Password must be at least 4 characters.";
        if (initialBalance < 0)                  return "ERROR: Initial balance cannot be negative.";

        boolean created = BankDatabase.createAccount(user, pass, initialBalance);
        if (!created) return "ERROR: Username '" + user + "' already exists.";

        BankDatabase.log(user, "Account registered with $" + String.format("%.2f", initialBalance));
        System.out.println("[AUTH] Registered: " + user);
        return "SUCCESS: Account created for " + user;
    }

    @Override
    public boolean userExists(String user) throws RemoteException {
        return BankDatabase.userExists(user);
    }
}
