package client.net;

import common.config.AppConfig;
import common.remote.FriendRemote;
import common.remote.MatchmakingRemote;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

/** Connexion RMI du client à l'adresse LAN configurée dans AppConfig. */
public final class RmiClient {
    private static final Logger LOGGER = LoggerFactory.getLogger(RmiClient.class);

    private final String serverHost;
    private MatchmakingRemote matchmakingService;
    private FriendRemote friendService;

    public RmiClient() throws RemoteException {
        this.serverHost = AppConfig.getProperty("rmi.server.host",
                AppConfig.getProperty("java.rmi.server.hostname", null));
        if (serverHost == null || serverHost.trim().isEmpty()) {
            throw new RemoteException("Configurer rmi.server.host avec l'IP LAN du serveur.");
        }
    }

    /** Lookup réseau synchrone ; depuis l'interface, appeler cette méthode dans un SwingWorker. */
    public synchronized void connect() throws RemoteException {
        Registry registry = LocateRegistry.getRegistry(serverHost.trim(), RmiServerBootstrapPort.REGISTRY_PORT);
        try {
            matchmakingService = (MatchmakingRemote) registry.lookup("s2f/MatchmakingService");
            friendService = (FriendRemote) registry.lookup("s2f/FriendService");
            LOGGER.info("Services RMI résolus auprès de {}", serverHost.trim());
        } catch (NotBoundException | ClassCastException exception) {
            matchmakingService = null;
            friendService = null;
            throw new RemoteException("Les services Stranger2Friend ne sont pas publiés sur le registre RMI.", exception);
        }
    }

    public synchronized MatchmakingRemote getMatchmakingService() throws RemoteException {
        if (matchmakingService == null) {
            throw new RemoteException("Appeler connect() avant d'utiliser le service de matchmaking.");
        }
        return matchmakingService;
    }

    public synchronized FriendRemote getFriendService() throws RemoteException {
        if (friendService == null) {
            throw new RemoteException("Appeler connect() avant d'utiliser le service des amis.");
        }
        return friendService;
    }

    public synchronized void disconnect() {
        matchmakingService = null;
        friendService = null;
    }

    /** Port du registre RMI fixé pour rester prévisible dans le pare-feu LAN. */
    private static final class RmiServerBootstrapPort {
        private static final int REGISTRY_PORT = 1099;
    }
}