package gateway.net;

import common.config.AppConfig;
import common.remote.FriendService;
import common.remote.MatchmakingService;
import common.remote.ProfileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

/**
 * Client RMI de la passerelle connectant les requêtes HTTP/WS au serveur RMI Stranger2Friend.
 */
public final class ApiClientRmi {
    private static final Logger LOGGER = LoggerFactory.getLogger(ApiClientRmi.class);

    private static final String PROFILE_BINDING = "s2f/ProfileService";
    private static final String MATCHMAKING_BINDING = "s2f/MatchmakingService";
    private static final String FRIEND_BINDING = "s2f/FriendService";

    private final String serverHost;
    private final int rmiPort;
    private ProfileService profileService;
    private MatchmakingService matchmakingService;
    private FriendService friendService;

    public ApiClientRmi() {
        this.serverHost = AppConfig.getProperty("server.host", "127.0.0.1");
        this.rmiPort = AppConfig.getRmiPort();
    }

    public synchronized void connect() throws RemoteException {
        try {
            Registry registry = LocateRegistry.getRegistry(serverHost.trim(), rmiPort);
            profileService = (ProfileService) registry.lookup(PROFILE_BINDING);
            matchmakingService = (MatchmakingService) registry.lookup(MATCHMAKING_BINDING);
            friendService = (FriendService) registry.lookup(FRIEND_BINDING);
            LOGGER.info("Passerelle connectée aux services RMI sur {}:{}", serverHost.trim(), rmiPort);
        } catch (NotBoundException exception) {
            throw new RemoteException("Services RMI non disponibles sur le registre : " + exception.getMessage(), exception);
        }
    }

    public synchronized ProfileService getProfileService() throws RemoteException {
        if (profileService == null) {
            connect();
        }
        return profileService;
    }

    public synchronized MatchmakingService getMatchmakingService() throws RemoteException {
        if (matchmakingService == null) {
            connect();
        }
        return matchmakingService;
    }

    public synchronized FriendService getFriendService() throws RemoteException {
        if (friendService == null) {
            connect();
        }
        return friendService;
    }

    public synchronized void disconnect() {
        profileService = null;
        matchmakingService = null;
        friendService = null;
    }
}
