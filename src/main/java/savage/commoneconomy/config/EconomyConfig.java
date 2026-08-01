package savage.commoneconomy.config;

import java.math.BigDecimal;

/**
 * Unified configuration for Savs Common Economy.
 * Consolidates settings from EconomyConfig, DBCoreConfig, and RedisConfig.
 */
public class EconomyConfig {
    
    // --- General Settings ---
    public BigDecimal defaultBalance = BigDecimal.valueOf(1000);
    public String currencySymbol = "$";
    public boolean symbolBeforeAmount = true;
    public boolean enableSellCommands = false;
    public boolean enableChestShops = true;
    public boolean enableLeftClickShopCreation = true;
    
    // --- Storage Settings ---
    public StorageConfig storage = new StorageConfig();

    public static class StorageConfig {
        public String type = "JSON"; // JSON, MYSQL, MARIADB, POSTGRESQL, SQLITE
        public String host = "localhost";
        public int port = 3306;
        public String database = "savs_economy";
        public String user = "root";
        public String password = "password";
        public String tablePrefix = "savs_eco_";
        public int poolSize = 10;
        public long connectionTimeout = 30000;
        public long idleTimeout = 600000;
        public int minimumIdle = 2;
        public int maxLifetime = 1800000;
        public boolean useSSL = false;
        public boolean verifyServerCertificate = false;
        public boolean requireSSL = false;
        public String characterEncoding = "utf8mb4";
        public String connectionCollation = "utf8mb4_unicode_ci";
        public boolean allowPublicKeyRetrieval = true;
        public int leakDetectionThreshold = 0;
    }

    // --- Redis Settings ---
    public RedisConfig redis = new RedisConfig();

    public NotificationMode apiNotificationMode = NotificationMode.ACTION_BAR;
    public NotificationMode commandNotificationMode = NotificationMode.CHAT;

    public static class RedisConfig {
        public boolean enabled = false;
        public String host = "localhost";
        public int port = 6379;
        public String password = "";
        public String channel = "savs-economy-updates";
        public boolean debugLogging = false;
        public int timeout_ms = 5000;
        public String client_name = "Savs-Economy-Node";
    }

    // --- Enums ---
    public enum NotificationMode {
        CHAT,
        ACTION_BAR,
        NONE
    }

    public enum StorageType {
        JSON,
        SQLITE,
        MYSQL,
        MARIADB,
        POSTGRESQL
    }
}
