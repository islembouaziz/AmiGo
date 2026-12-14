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

    public static synchronized JndiLocator getInstance() {
        if (instance == null) {
            instance = new JndiLocator();
        }
        return instance;
    }

    private void initContext() {
        try {
            Hashtable<Object, Object> env = new Hashtable<Object, Object>();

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

            if (!env.containsKey(Context.INITIAL_CONTEXT_FACTORY)) {
                env.put(Context.INITIAL_CONTEXT_FACTORY, "org.apache.activemq.jndi.ActiveMQInitialContextFactory");
            }

            String configuredBrokerUrl = AppConfig.getBrokerUrl();
            String failoverUrl = buildFailoverUrl(configuredBrokerUrl);
            env.put(Context.PROVIDER_URL, failoverUrl);

            LOGGER.info("[Client JNDI] Création de l'InitialContext avec URL résolue : " + failoverUrl);
            this.initialContext = new InitialContext(env);
            this.connectionFactory = (ConnectionFactory) this.initialContext.lookup(CONNECTION_FACTORY_NAME);
            LOGGER.info("[Client JNDI] ConnectionFactory résolue via lookup JNDI avec succès.");

        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "[Client JNDI] Échec critique lors de l'initialisation JNDI : " + e.getMessage(), e);
            throw new RuntimeException("Initialisation JndiLocator impossible", e);
        }
    }

    public ConnectionFactory lookupConnectionFactory() {
        return this.connectionFactory;
    }

    public Queue lookupUserQueue(String userId) throws NamingException {
        if (userId == null || userId.trim().isEmpty()) {
            throw new IllegalArgumentException("Le userId ne peut être nul ou vide.");
        }
        String queueName = DYNAMIC_QUEUE_PREFIX + userId.trim();
        return (Queue) this.initialContext.lookup(queueName);
    }

    public Topic lookupPresenceTopic() throws NamingException {
        return (Topic) this.initialContext.lookup(DYNAMIC_PRESENCE_TOPIC);
    }

    public Connection createConnection(ExceptionListener exceptionListener) throws JMSException {
        Connection connection = this.connectionFactory.createConnection();
        if (exceptionListener != null) {
            connection.setExceptionListener(exceptionListener);
        }
        return connection;
    }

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

