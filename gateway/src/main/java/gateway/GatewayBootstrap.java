package gateway;

import common.config.AppConfig;
import gateway.net.ApiClientRmi;
import gateway.rest.ApiRoutes;
import gateway.ws.GatewayWebSocket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import spark.Spark;

/**
 * Point d'entrée de la Passerelle Stranger2Friend.
 * Démarre le serveur web Spark Java avec l'API REST et le WebSocket sur le port 8080.
 */
public final class GatewayBootstrap {
    private static final Logger LOGGER = LoggerFactory.getLogger(GatewayBootstrap.class);

    public static void main(String[] args) {
        int port = AppConfig.getGatewayPort();
        Spark.port(port);

        LOGGER.info("Démarrage de la passerelle Stranger2Friend sur le port {}...", port);

        // 1. Initialisation de la connexion RMI vers le serveur
        ApiClientRmi rmiClient = new ApiClientRmi();
        try {
            rmiClient.connect();
        } catch (Exception exception) {
            LOGGER.warn("Serveur RMI non accessible immédiatement ({}), reconnexion au premier appel.",
                    exception.getMessage());
        }

        // 2. Configuration du WebSocket (doit être fait avant les routes)
        GatewayWebSocket.setRmiClient(rmiClient);
        Spark.webSocket("/ws", GatewayWebSocket.class);

        // 3. Déclaration des routes REST
        ApiRoutes apiRoutes = new ApiRoutes(rmiClient);
        apiRoutes.registerRoutes();

        // 4. Lancement effectif de Spark
        Spark.init();
        Spark.awaitInitialization();

        LOGGER.info("Passerelle prête sur http://localhost:{}/ (WebSocket sur ws://localhost:{}/ws)", port, port);

        try {
            Thread.currentThread().join();
        } catch (InterruptedException ignored) {
        }
    }
}
