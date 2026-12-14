package server.rmi;

import common.config.AppConfig;
import common.remote.FriendRemote;
import common.remote.FriendService;
import common.remote.MatchmakingRemote;
import common.remote.MatchmakingService;
import common.remote.ProfileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;

/**
 * Démarre le registre RMI et publie les services Stranger2Friend sur des ports fixes.
 */
public final class RmiServerBootstrap implements AutoCloseable {
    public static final int REGISTRY_PORT = 1099;
    public static final int SERVICE_PORT = 1100;
    public static final String PROFILE_BINDING = "s2f/ProfileService";
    public static final String MATCHMAKING_BINDING = "s2f/MatchmakingService";
    public static final String FRIEND_BINDING = "s2f/FriendService";

    private static final Logger LOGGER = LoggerFactory.getLogger(RmiServerBootstrap.class);

    private Registry registry;
    private ProfileServiceImpl profileService;
    private MatchmakingServiceImpl matchmakingService;
    private FriendServiceImpl friendService;

    public synchronized void start() throws RemoteException {
        if (registry != null) {
            return;
        }
        String advertisedHost = AppConfig.getProperty("java.rmi.server.hostname",
                AppConfig.getProperty("rmi.server.host", "127.0.0.1"));
        System.setProperty("java.rmi.server.hostname", advertisedHost.trim());

        Registry createdRegistry;
        try {
            createdRegistry = LocateRegistry.createRegistry(REGISTRY_PORT);
        } catch (RemoteException e) {
            createdRegistry = LocateRegistry.getRegistry(REGISTRY_PORT);
        }

        ProfileServiceImpl createdProfile = new ProfileServiceImpl();
        MatchmakingServiceImpl createdMatchmaking = new MatchmakingServiceImpl(createdProfile);
        FriendServiceImpl createdFriends = new FriendServiceImpl(createdProfile, createdMatchmaking);

        try {
            ProfileService profileStub = (ProfileService)
                    UnicastRemoteObject.exportObject(createdProfile, SERVICE_PORT);
            MatchmakingService matchmakingStub = (MatchmakingService)
                    UnicastRemoteObject.exportObject(createdMatchmaking, SERVICE_PORT);
            FriendService friendStub = (FriendService)
                    UnicastRemoteObject.exportObject(createdFriends, SERVICE_PORT);

            createdRegistry.rebind(PROFILE_BINDING, profileStub);
            createdRegistry.rebind(MATCHMAKING_BINDING, matchmakingStub);
            createdRegistry.rebind(FRIEND_BINDING, friendStub);

            registry = createdRegistry;
            profileService = createdProfile;
            matchmakingService = createdMatchmaking;
            friendService = createdFriends;

            LOGGER.info("Services RMI publiés sur {} (registre {}, objets {}) : {}, {}, {}",
                    advertisedHost.trim(), REGISTRY_PORT, SERVICE_PORT,
                    PROFILE_BINDING, MATCHMAKING_BINDING, FRIEND_BINDING);
        } catch (RemoteException exception) {
            unexport(createdProfile);
            unexport(createdMatchmaking);
            unexport(createdFriends);
            throw exception;
        }
    }

    @Override
    public synchronized void close() {
        if (registry == null) {
            return;
        }
        try { registry.unbind(PROFILE_BINDING); } catch (Exception ignored) { }
        try { registry.unbind(MATCHMAKING_BINDING); } catch (Exception ignored) { }
        try { registry.unbind(FRIEND_BINDING); } catch (Exception ignored) { }
        unexport(profileService);
        unexport(matchmakingService);
        unexport(friendService);
        registry = null;
        profileService = null;
        matchmakingService = null;
        friendService = null;
        LOGGER.info("Services RMI arrêtés.");
    }

    private static void unexport(Remote remote) {
        if (remote != null) {
            try {
                UnicastRemoteObject.unexportObject(remote, true);
            } catch (Exception exception) {
                LOGGER.debug("Objet RMI déjà désexporté", exception);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        RmiServerBootstrap bootstrap = new RmiServerBootstrap();
        bootstrap.start();
        LOGGER.info("Serveur RMI démarré et prêt.");
        Thread.currentThread().join();
    }
}
