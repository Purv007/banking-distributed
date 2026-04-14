import java.rmi.Remote;
import java.rmi.RemoteException;

/**
 * RMI interface for Heartbeat / Health-check.
 *
 * The client polls this every few seconds to know if the server is alive.
 * On failure, the client automatically fails over to the next server in its list.
 * This is the core of our fault-tolerance mechanism.
 */
public interface HeartbeatService extends Remote {
    /** Returns "PONG:<serverName>:<timestamp>" — proves the server is alive. */
    String ping() throws RemoteException;

    /** Returns a human-readable status string with uptime and request counts. */
    String getStatus() throws RemoteException;
}
