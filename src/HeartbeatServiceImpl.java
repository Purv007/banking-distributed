import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.concurrent.atomic.AtomicLong;

/**
 * HeartbeatServiceImpl — Answers liveness pings from clients.
 *
 * Uses a FIXED EXPORT PORT (1200) so ZeroTier / ngrok TCP tunnels
 * know exactly which port to forward. Without a fixed port, Java RMI
 * picks a random ephemeral port that would not be tunnelled.
 *
 * Fault tolerance flow:
 *   Client pings this service every 3 s.
 *   If 3 consecutive pings fail → client marks this server as DOWN
 *   → client switches to the next server IP in its list.
 */
public class HeartbeatServiceImpl extends UnicastRemoteObject implements HeartbeatService {

    public static final int EXPORT_PORT = 1200; // fixed — open this in your firewall / ZeroTier

    private final String    serverName;
    private final long      startTimeMs;
    private final AtomicLong pingCount = new AtomicLong(0);

    public HeartbeatServiceImpl(String serverName) throws RemoteException {
        super(EXPORT_PORT);
        this.serverName  = serverName;
        this.startTimeMs = System.currentTimeMillis();
    }

    @Override
    public String ping() throws RemoteException {
        pingCount.incrementAndGet();
        return "PONG:" + serverName + ":" + System.currentTimeMillis();
    }

    @Override
    public String getStatus() throws RemoteException {
        long uptimeSec = (System.currentTimeMillis() - startTimeMs) / 1000;
        long h = uptimeSec / 3600, m = (uptimeSec % 3600) / 60, s = uptimeSec % 60;
        return String.format("%s | ONLINE | uptime %02d:%02d:%02d | pings %d | tx %d",
                serverName, h, m, s, pingCount.get(), BankDatabase.getTxCount());
    }
}
