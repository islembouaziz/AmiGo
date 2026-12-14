package common.config;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Configuration partagee : les proprietes JVM priment sur le fichier commun. */
public final class AppConfig {
    private static final Properties PROPERTIES = load();

    private AppConfig() { }

    private static Properties load() {
        Properties values = new Properties();
        try (InputStream input = AppConfig.class.getClassLoader()
                .getResourceAsStream("config/app.properties")) {
            if (input == null) {
                throw new IllegalStateException("Ressource config/app.properties absente.");
            }
            values.load(input);
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }

        String externalPath = System.getProperty("s2f.config");
        if (externalPath != null && !externalPath.trim().isEmpty()) {
            try (InputStream input = new FileInputStream(externalPath.trim())) {
                values.load(input);
            } catch (IOException exception) {
                throw new ExceptionInInitializerError(exception);
            }
        }
        return values;
    }

    public static String getProperty(String key, String defaultValue) {
        String systemValue = System.getProperty(key);
        if (systemValue != null && !systemValue.trim().isEmpty()) {
            return systemValue.trim();
        }
        String value = PROPERTIES.getProperty(key);
        return value == null ? defaultValue : value.trim();
    }

    public static String getServerHost() { return required("server.host"); }
    public static int getRmiPort() { return positivePort("rmi.port"); }
    public static int getRmiExportPort() { return positivePort("rmi.export.port"); }
    public static int getTcpPort() { return positivePort("tcp.port"); }
    public static String getJmsBrokerUrl() { return required("jms.broker.url"); }
    public static String getBrokerUrl() { return getJmsBrokerUrl(); }
    public static int getGatewayPort() { return positivePort("gateway.port"); }

    public static void setBrokerUrl(String url) {
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalArgumentException("L'URL du broker ne peut pas etre vide.");
        }
        PROPERTIES.setProperty("jms.broker.url", url.trim());
    }

    public static boolean isSslEnabled() {
        String value = required("ssl.enabled");
        if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
            throw new IllegalStateException("ssl.enabled doit valoir true ou false.");
        }
        return Boolean.parseBoolean(value);
    }

    private static String required(String key) {
        String value = getProperty(key, null);
        if (value == null || value.trim().isEmpty() || "CHANGE_ME".equals(value.trim())) {
            throw new IllegalStateException("Configurer " + key + " dans config/app.properties "
                    + "ou avec -D" + key + "=...");
        }
        return value.trim();
    }

    private static int positivePort(String key) {
        String value = required(key);
        try {
            int port = Integer.parseInt(value);
            if (port < 1 || port > 65535) {
                throw new IllegalStateException(key + " doit etre un port entre 1 et 65535.");
            }
            return port;
        } catch (NumberFormatException exception) {
            throw new IllegalStateException(key + " doit etre un port entre 1 et 65535.", exception);
        }
    }
}
