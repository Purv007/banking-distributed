import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/**
 * RMI interface for all banking transactions.
 * Multiple instances run as load-balanced nodes.
 */
public interface TransactionService extends Remote {
    double       getBalance(String username) throws RemoteException;
    String       deposit(String username, double amount) throws RemoteException;
    String       withdraw(String username, double amount) throws RemoteException;
    String       transfer(String fromUser, String toUser, double amount) throws RemoteException;
    List<String> getTransactionHistory(String username) throws RemoteException;
    String       getServerInfo() throws RemoteException;
}
