import java.rmi.Remote;
import java.rmi.RemoteException;

/**
 * RMI interface for Authentication.
 * Handles login, registration, and user existence checks.
 */
public interface AuthService extends Remote {
    boolean login(String username, String password) throws RemoteException;
    String  register(String username, String password, double initialBalance) throws RemoteException;
    boolean userExists(String username) throws RemoteException;
}
