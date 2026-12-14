package client.jndi;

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
import java.io.InputStream;
import java.util.Hashtable;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Service de localisation JNDI côté CLIENT.
 * <p>
 * Règles architecturales respectées :
 * - Charge la configuration initiale depuis jndi.properties (ressources).
 * - Surcharge dynamiquement le PROVIDER_URL avec l'IP LAN fournie par AppConfig.
 * - Aucune instanciation en dur de ActiveMQConnectionFactory : lookup pur via InitialContext.
 * - Encapsulation de l'URL failover avec backoff exponentiel pour la tolérance aux pannes LAN.
 * - Méthodes d'assistance pour le lookup des Queues personnelles et du Topic de présence.
 * </p>
 */
public final class JndiLocator {

    private static final Logger LOGGER = Logger.getLogger(JndiLocator.class.getName());

    public static final String DEFAULT_PROPERTIES = "jndi.properties";
    public static final String CONNECTION_FACTORY_NAME = "ConnectionFactory";
    public static final String DYNAMIC_QUEUE_PREFIX = "dynamicQueues/s2f.notifications.";
    public static final String DYNAMIC_PRESENCE_TOPIC = "dynamicTopics/s2f.presence";

    private static JndiLocator instance;
    private InitialContext initialContext;
    private ConnectionFactory connectionFactory;

    private JndiLocator() {
        initContext();
    }

    /**
     * Singleton thread-safe pour le client.
     */
    public static synchronized JndiLocator getInstance() {
        if (instance == null) {
            instance = new JndiLocator();
        }
        return instance;
    }

    /**
     * Initialise l'InitialContext JNDI en fusionnant le fichier jndi.properties
     * et l'URL dynamique issue d'AppConfig.
     */
    private void initContext() {
        try {
            Hashtable<Object, Object> env = new Hashtable<Object, Object>();

            // 1. Chargement des propriétés depuis le classpath
            Properties propertiesFile = new Properties();
            try (InputStream in = getClass().getClassLoader().getResourceAsStream(DEFAULT_PROPERTIES)) {
                if (in != null) {
                    propertiesFile.load(in);
                    env.putAll(propertiesFile);
                    LOGGER.info("[Client JNDI] Fichier jndi.properties chargé avec succès.");
                } else {
                    LOGGER.info("[Client JNDI] Fichier jndi.properties non trouvé dans le classpath, fallback programmatique.");
                }
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "[Client JNDI] Impossible de lire jndi.properties : " + e.getMessage());
            }

            // 2. InitialContextFactory par défaut si non spécifié
            if (!env.containsKey(Context.INITIAL_CONTEXT_FACTORY)) {
                env.put(Context.INITIAL_CONTEXT_FACTORY, "org.apache.activemq.jndi.ActiveMQInitialContextFactory");
            }

            // 3. Surcharge dynamique de l'URL broker LAN avec protocole failover
            String configuredBrokerUrl = AppConfig.getBrokerUrl();
            String failoverUrl = buildFailoverUrl(configuredBrokerUrl);
            env.put(Context.PROVIDER_URL, failoverUrl);

            LOGGER.info("[Client JNDI] Création de l'InitialContext avec URL résolue : " + failoverUrl);
            this.initialContext = new InitialContext(env);

            // 4. Lookup immédiat de la ConnectionFactory
            this.connectionFactory = (ConnectionFactory) this.initialContext.lookup(CONNECTION_FACTORY_NAME);
            LOGGER.info("[Client JNDI] ConnectionFactory résolue via lookup JNDI avec succès.");

        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "[Client JNDI] Échec critique lors de l'initialisation JNDI : " + e.getMessage(), e);
            throw new RuntimeException("Initialisation JndiLocator impossible", e);
        }
    }

    /**
     * Retourne la ConnectionFactory standard obtenue par lookup JNDI.
     */
    public ConnectionFactory lookupConnectionFactory() {
        return this.connectionFactory;
    }

    /**
     * Résout par lookup JNDI la Queue personnelle de l'utilisateur.
     * Exemple : dynamicQueues/s2f.notifications.user123
     */
    public Queue lookupUserQueue(String userId) throws NamingException {
        if (userId == null || userId.trim().isEmpty()) {
            throw new IllegalArgumentException("Le userId ne peut être nul ou vide.");
        }
        String queueJndiName = DYNAMIC_QUEUE_PREFIX + userId.trim();
        return (Queue) this.initialContext.lookup(queueJndiName);
    }

    /**
     * Résout par lookup JNDI le Topic broadcast de présence.
     * Exemple : dynamicTopics/s2f.presence
     */
    public Topic lookupPresenceTopic() throws NamingException {
        return (Topic) this.initialContext.lookup(DYNAMIC_PRESENCE_TOPIC);
    }

    /**
     * Crée une connexion JMS prête à l'emploi avec un ExceptionListener personnalisé.
     *
     * @param exceptionListener Écouteur pour intercepter les pertes de liaison broker
     * @return Nouvelle instance de Connection
     * @throws JMSException si la création échoue
     */
    public Connection createConnection(ExceptionListener exceptionListener) throws JMSException {
        Connection connection = this.connectionFactory.createConnection();
        if (exceptionListener != null) {
            connection.setExceptionListener(exceptionListener);
        }
        return connection;
    }

    /**
     * Construit l'URL avec transport failover ActiveMQ et backoff exponentiel.
     * Format : failover:(tcp://IP:61616)?initialReconnectDelay=1000&maxReconnectDelay=30000&useExponentialBackOff=true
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

    /**
     * Réinitialise le contexte JNDI (notamment si l'utilisateur change l'IP du serveur dans les paramètres réseau).
     */
    public synchronized void reload() {
        if (this.initialContext != null) {
            try {
                this.initialContext.close();
            } catch (Exception ignored) {
            }
            this.initialContext = null;
        }
        this.connectionFactory = null;
        initContext();
    }

    /**
     * Point d'entrée de test / diagnostic pour l'Étape ① (Client).
     */
    public static void main(String[] args) {
        System.out.println("=================================================");
        System.out.println(" [Stranger2Friend] Test Diagnostic JNDI - CLIENT");
        System.out.println("=================================================");
        try {
            JndiLocator locator = JndiLocator.getInstance();
            System.out.println("1. ConnectionFactory résolue : " + locator.lookupConnectionFactory().getClass().getName());

            Queue queue = locator.lookupUserQueue("user_bob");
            System.out.println("2. Lookup Queue utilisateur 'user_bob' : " + queue.getQueueName());

            Topic topic = locator.lookupPresenceTopic();
            System.out.println("3. Lookup Topic de présence : " + topic.getTopicName());

            System.out.println("=================================================");
            System.out.println(" [OK] Validation Étape ① (JNDI Client) réussie !");
            System.out.println("=================================================");
        } catch (Exception e) {
            System.err.println("Erreur test JNDI Client : " + e.getMessage());
            e.printStackTrace();
        }
    }
}

