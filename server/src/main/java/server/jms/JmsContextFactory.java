package server.jms;

import common.config.AppConfig;

import javax.jms.Connection;
import javax.jms.ConnectionFactory;
import javax.jms.ExceptionListener;
import javax.jms.JMSException;
import javax.jms.Queue;
import javax.jms.Topic;
import javax.naming.Context;
import javax.naming.InitialContext;
import javax.naming.NamingException;
import java.util.Hashtable;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Fabrique de contexte JNDI et gestionnaire de connexions JMS côté SERVEUR.
 * <p>
 * Règles architecturales respectées :
 * - Aucun 'new ActiveMQConnectionFactory()' direct : résolution exclusive via JNDI lookup.
 * - URL broker récupérée dynamiquement depuis AppConfig (adaptée au déploiement LAN multi-PC).
 * - Transport failover avec backoff exponentiel pour la résilience réseau.
 * - ExceptionListener pour la détection et la journalisation des ruptures de broker.
 * </p>
 */
public final class JmsContextFactory {

    private static final Logger LOGGER = Logger.getLogger(JmsContextFactory.class.getName());

    public static final String INITIAL_CONTEXT_FACTORY = "org.apache.activemq.jndi.ActiveMQInitialContextFactory";
    public static final String CONNECTION_FACTORY_NAME = "ConnectionFactory";
    public static final String DYNAMIC_QUEUE_PREFIX = "dynamicQueues/s2f.notifications.";
    public static final String DYNAMIC_PRESENCE_TOPIC = "dynamicTopics/s2f.presence";

    private static InitialContext initialContext;
    private static ConnectionFactory connectionFactory;
    private static Connection serverConnection;

    private JmsContextFactory() {
        // Empêche l'instanciation
    }

    /**
     * Initialise et retourne le contexte JNDI configuré pour ActiveMQ Classic.
     *
     * @return InitialContext configuré
     * @throws NamingException si l'initialisation JNDI échoue
     */
    public static synchronized InitialContext getInitialContext() throws NamingException {
        if (initialContext == null) {
            Hashtable<String, String> env = new Hashtable<String, String>();
            env.put(Context.INITIAL_CONTEXT_FACTORY, INITIAL_CONTEXT_FACTORY);

            String brokerUrl = AppConfig.getBrokerUrl();
            String failoverUrl = buildFailoverUrl(brokerUrl);
            env.put(Context.PROVIDER_URL, failoverUrl);

            LOGGER.info("[Server JNDI] Initialisation de l'InitialContext avec PROVIDER_URL = " + failoverUrl);
            initialContext = new InitialContext(env);
        }
        return initialContext;
    }

    /**
     * Résout la ConnectionFactory via LOOKUP JNDI.
     *
     * @return ConnectionFactory standard javax.jms
     * @throws NamingException si le lookup échoue
     */
    public static synchronized ConnectionFactory getConnectionFactory() throws NamingException {
        if (connectionFactory == null) {
            InitialContext ctx = getInitialContext();
            connectionFactory = (ConnectionFactory) ctx.lookup(CONNECTION_FACTORY_NAME);
            LOGGER.info("[Server JNDI] ConnectionFactory résolue avec succès via lookup('" + CONNECTION_FACTORY_NAME + "').");
        }
        return connectionFactory;
    }

    /**
     * Crée ou retourne la connexion JMS serveur partagée, munie d'un ExceptionListener.
     *
     * @return Connection active
     * @throws JMSException si une erreur JMS survient
     * @throws NamingException si le lookup échoue
     */
    public static synchronized Connection getConnection() throws JMSException, NamingException {
        if (serverConnection == null) {
            ConnectionFactory factory = getConnectionFactory();
            serverConnection = factory.createConnection();
            serverConnection.setExceptionListener(new ExceptionListener() {
                @Override
                public void onException(JMSException exception) {
                    LOGGER.log(Level.SEVERE, "[Server JMS] Alerte ExceptionListener : perte de liaison avec le broker ActiveMQ !", exception);
                    handleConnectionFailure();
                }
            });
            serverConnection.start();
            LOGGER.info("[Server JMS] Connexion JMS établie et démarrée avec succès.");
        }
        return serverConnection;
    }

    /**
     * Résout via JNDI la Queue personnelle de notifications d'un utilisateur.
     *
     * @param userId Identifiant unique de l'utilisateur
     * @return javax.jms.Queue cible
     * @throws NamingException si le lookup JNDI échoue
     */
    public static Queue lookupUserQueue(String userId) throws NamingException {
        if (userId == null || userId.trim().isEmpty()) {
            throw new IllegalArgumentException("Le userId ne peut être nul ou vide.");
        }
        String queueJndiName = DYNAMIC_QUEUE_PREFIX + userId.trim();
        return (Queue) getInitialContext().lookup(queueJndiName);
    }

    /**
     * Résout via JNDI le Topic broadcast de présence.
     *
     * @return javax.jms.Topic de présence
     * @throws NamingException si le lookup JNDI échoue
     */
    public static Topic lookupPresenceTopic() throws NamingException {
        return (Topic) getInitialContext().lookup(DYNAMIC_PRESENCE_TOPIC);
    }

    /**
     * Formate l'URL avec le protocole failover ActiveMQ pour garantir la reconnexion automatique
     * avec backoff exponentiel (1s -> 2s -> 4s ... max 30s) en environnement réseau LAN.
     */
    public static String buildFailoverUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            rawUrl = "tcp://localhost:61616";
        }
        rawUrl = rawUrl.trim();
        if (rawUrl.startsWith("failover:")) {
            return rawUrl;
        }
        return "failover:(" + rawUrl + ")?initialReconnectDelay=1000&maxReconnectDelay=30000&useExponentialBackOff=true";
    }

    private static synchronized void handleConnectionFailure() {
        if (serverConnection != null) {
            try {
                serverConnection.close();
            } catch (Exception ignored) {
            }
            serverConnection = null;
        }
    }

    /**
     * Ferme proprement les ressources JNDI et JMS lors de l'arrêt du serveur.
     */
    public static synchronized void close() {
        try {
            if (serverConnection != null) {
                serverConnection.close();
                serverConnection = null;
            }
            if (initialContext != null) {
                initialContext.close();
                initialContext = null;
            }
            connectionFactory = null;
            LOGGER.info("[Server JMS] Ressources JNDI / JMS libérées proprement.");
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "[Server JMS] Exception lors de la libération des ressources : " + e.getMessage(), e);
        }
    }

    /**
     * Point d'entrée de test / diagnostic pour l'Étape ①.
     */
    public static void main(String[] args) {
        System.out.println("=================================================");
        System.out.println(" [Stranger2Friend] Test Diagnostic JNDI - SERVEUR");
        System.out.println("=================================================");
        try {
            System.out.println("1. Test InitialContext JNDI...");
            InitialContext ctx = getInitialContext();
            System.out.println("   -> InitialContext OK : " + ctx.getEnvironment());

            System.out.println("2. Test Lookup ConnectionFactory...");
            ConnectionFactory factory = getConnectionFactory();
            System.out.println("   -> ConnectionFactory résolue : " + factory.getClass().getName());

            System.out.println("3. Test Lookup Queue dynamique utilisateur 'user_alice'...");
            Queue queue = lookupUserQueue("user_alice");
            System.out.println("   -> Queue résolue : " + queue.getQueueName());

            System.out.println("4. Test Lookup Topic dynamique de présence...");
            Topic topic = lookupPresenceTopic();
            System.out.println("   -> Topic résolu : " + topic.getTopicName());

            System.out.println("5. Test Connexion au Broker ActiveMQ...");
            try {
                Connection conn = getConnection();
                System.out.println("   -> Connexion établie avec succès sur " + AppConfig.getBrokerUrl());
                close();
            } catch (Exception e) {
                System.out.println("   -> [INFO] Le broker n'est pas encore joignable à l'adresse " + AppConfig.getBrokerUrl());
                System.out.println("            Pour le lancer : exécuter 'docker compose up -d' ou démarrer ActiveMQ.");
            }

            System.out.println("=================================================");
            System.out.println(" [OK] Validation Étape ① (JNDI Serveur) réussie !");
            System.out.println("=================================================");

        } catch (Exception e) {
            System.err.println("Erreur lors du test JNDI Serveur : " + e.getMessage());
            e.printStackTrace();
        }
    }
}

