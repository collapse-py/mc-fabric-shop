package savage.commoneconomy.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import savage.commoneconomy.SavsCommonEconomy;
import savage.commoneconomy.config.ConfigManager;
import savage.commoneconomy.model.AccountData;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.sql.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * Migration tool for converting JSON storage to MySQL/MariaDB/PostgreSQL.
 * Can be invoked via admin command: /economy migrate json-to-mysql
 */
public class MigrationTool {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final File JSON_STORAGE_FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("savs-common-economy").resolve("balances.json").toFile();

    /**
     * Migration result containing statistics.
     */
    public static class MigrationResult {
        public int totalAccounts;
        public int migrated;
        public int skipped;
        public int failed;
        public String errorMessage;
        public long durationMs;

        public boolean isSuccess() {
            return failed == 0 && errorMessage == null;
        }

        @Override
        public String toString() {
            return String.format("Migration completed in %dms: %d total, %d migrated, %d skipped, %d failed",
                    durationMs, totalAccounts, migrated, skipped, failed);
        }
    }

    /**
     * Migrates all accounts from JSON storage to SQL storage.
     * Runs asynchronously on the provided executor.
     */
    public static CompletableFuture<MigrationResult> migrateJsonToSql(ExecutorService executor, boolean backupJson) {
        return CompletableFuture.supplyAsync(() -> {
            MigrationResult result = new MigrationResult();
            long startTime = System.currentTimeMillis();

            SavsCommonEconomy.LOGGER.info("Starting JSON to SQL migration...");

            // Validate current storage is SQL type
            var config = ConfigManager.getConfig().storage;
            String type = config.type.toUpperCase();
            if (!"MYSQL".equals(type) && !"MARIADB".equals(type) && !"POSTGRESQL".equals(type) && !"SQLITE".equals(type)) {
                result.errorMessage = "Current storage type is not SQL (MYSQL/MARIADB/POSTGRESQL/SQLITE): " + type;
                result.durationMs = System.currentTimeMillis() - startTime;
                SavsCommonEconomy.LOGGER.error(result.errorMessage);
                return result;
            }

            // Load JSON data
            Map<UUID, AccountData> jsonAccounts;
            try {
                jsonAccounts = loadJsonAccounts();
            } catch (IOException e) {
                result.errorMessage = "Failed to load JSON storage: " + e.getMessage();
                result.durationMs = System.currentTimeMillis() - startTime;
                SavsCommonEconomy.LOGGER.error(result.errorMessage, e);
                return result;
            }

            if (jsonAccounts.isEmpty()) {
                result.errorMessage = "No accounts found in JSON storage to migrate";
                result.durationMs = System.currentTimeMillis() - startTime;
                SavsCommonEconomy.LOGGER.warn(result.errorMessage);
                return result;
            }

            result.totalAccounts = jsonAccounts.size();
            SavsCommonEconomy.LOGGER.info("Found {} accounts in JSON storage", result.totalAccounts);

            // Backup JSON if requested
            if (backupJson && JSON_STORAGE_FILE.exists()) {
                File backup = new File(JSON_STORAGE_FILE.getParent(), "balances.json.backup-" + System.currentTimeMillis());
                try {
                    java.nio.file.Files.copy(JSON_STORAGE_FILE.toPath(), backup.toPath());
                    SavsCommonEconomy.LOGGER.info("Backed up JSON storage to: {}", backup.getName());
                } catch (IOException e) {
                    SavsCommonEconomy.LOGGER.warn("Failed to backup JSON storage: {}", e.getMessage());
                }
            }

            // Get SQL storage connection details
            String tablePrefix = config.tablePrefix;
            String storageType = config.type.toUpperCase();

            // Migrate accounts
            try (Connection conn = getSqlConnection(config)) {
                conn.setAutoCommit(false);

                String insertSql;
                if ("POSTGRESQL".equals(storageType)) {
                    insertSql = "INSERT INTO " + tablePrefix + "balances (uuid, name, balance, version) VALUES (?, ?, ?, ?) " +
                                "ON CONFLICT (uuid) DO UPDATE SET name = EXCLUDED.name, balance = EXCLUDED.balance, version = EXCLUDED.version";
                } else if ("SQLITE".equals(storageType)) {
                    insertSql = "INSERT INTO " + tablePrefix + "balances (uuid, name, balance, version) VALUES (?, ?, ?, ?) " +
                                "ON CONFLICT (uuid) DO UPDATE SET name = EXCLUDED.name, balance = EXCLUDED.balance, version = EXCLUDED.version";
                } else {
                    insertSql = "INSERT INTO " + tablePrefix + "balances (uuid, name, balance, version) VALUES (?, ?, ?, ?) " +
                                "ON DUPLICATE KEY UPDATE name = ?, balance = ?, version = ?";
                }

                try (PreparedStatement stmt = conn.prepareStatement(insertSql)) {
                    for (Map.Entry<UUID, AccountData> entry : jsonAccounts.entrySet()) {
                        UUID uuid = entry.getKey();
                        AccountData data = entry.getValue();

                        stmt.setString(1, uuid.toString());
                        stmt.setString(2, data.getName() != null ? data.getName() : "Unknown");
                        stmt.setBigDecimal(3, data.getBalance() != null ? data.getBalance() : BigDecimal.ZERO);
                        stmt.setLong(4, data.getVersion());

                        if (!"POSTGRESQL".equals(storageType) && !"SQLITE".equals(storageType)) {
                            stmt.setString(5, data.getName() != null ? data.getName() : "Unknown");
                            stmt.setBigDecimal(6, data.getBalance() != null ? data.getBalance() : BigDecimal.ZERO);
                            stmt.setLong(7, data.getVersion());
                        }

                        try {
                            stmt.executeUpdate();
                            result.migrated++;
                        } catch (SQLException e) {
                            result.failed++;
                            SavsCommonEconomy.LOGGER.error("Failed to migrate account {}: {}", uuid, e.getMessage());
                        }

                        // Progress logging every 100 accounts
                        if ((result.migrated + result.failed) % 100 == 0) {
                            SavsCommonEconomy.LOGGER.info("Migration progress: {}/{}", result.migrated + result.failed, result.totalAccounts);
                        }
                    }
                    conn.commit();
                }
            } catch (SQLException e) {
                result.errorMessage = "SQL error during migration: " + e.getMessage();
                SavsCommonEconomy.LOGGER.error(result.errorMessage, e);
            }

            result.durationMs = System.currentTimeMillis() - startTime;
            SavsCommonEconomy.LOGGER.info(result.toString());
            return result;
        }, executor);
    }

    /**
     * Performs a dry-run migration (validates without writing to SQL).
     */
    public static CompletableFuture<MigrationResult> dryRunJsonToSql(ExecutorService executor) {
        return CompletableFuture.supplyAsync(() -> {
            MigrationResult result = new MigrationResult();
            long startTime = System.currentTimeMillis();

            SavsCommonEconomy.LOGGER.info("Starting JSON to SQL dry-run migration...");

            try {
                Map<UUID, AccountData> jsonAccounts = loadJsonAccounts();
                result.totalAccounts = jsonAccounts.size();
                SavsCommonEconomy.LOGGER.info("Dry-run: Found {} accounts in JSON storage", result.totalAccounts);

                // Validate each account
                for (AccountData data : jsonAccounts.values()) {
                    if (data.getBalance() == null || data.getName() == null) {
                        result.failed++;
                    } else {
                        result.migrated++; // Would be migrated
                    }
                }
            } catch (IOException e) {
                result.errorMessage = "Failed to load JSON storage: " + e.getMessage();
                SavsCommonEconomy.LOGGER.error(result.errorMessage, e);
            }

            result.durationMs = System.currentTimeMillis() - startTime;
            SavsCommonEconomy.LOGGER.info("Dry-run completed: {}", result);
            return result;
        }, executor);
    }

    private static Map<UUID, AccountData> loadJsonAccounts() throws IOException {
        if (!JSON_STORAGE_FILE.exists()) {
            return new HashMap<>();
        }

        try (FileReader reader = new FileReader(JSON_STORAGE_FILE)) {
            Type type = new TypeToken<Map<UUID, AccountData>>() {}.getType();
            Map<UUID, AccountData> data = GSON.fromJson(reader, type);
            return data != null ? data : new HashMap<>();
        }
    }

    private static Connection getSqlConnection(savage.commoneconomy.config.EconomyConfig.StorageConfig config) throws SQLException {
        String url;
        if ("POSTGRESQL".equalsIgnoreCase(config.type)) {
            url = "jdbc:postgresql://" + config.host + ":" + config.port + "/" + config.database;
        } else if ("SQLITE".equalsIgnoreCase(config.type)) {
            url = "jdbc:sqlite:config/savs-common-economy/economy.db";
        } else {
            // MYSQL/MARIADB
            StringBuilder urlBuilder = new StringBuilder("jdbc:mariadb://");
            urlBuilder.append(config.host).append(":").append(config.port).append("/").append(config.database);
            urlBuilder.append("?characterEncoding=").append(config.characterEncoding);
            urlBuilder.append("&connectionCollation=").append(config.connectionCollation);
            if (config.useSSL) {
                urlBuilder.append("&useSSL=true");
                if (config.requireSSL) urlBuilder.append("&requireSSL=true");
                if (!config.verifyServerCertificate) urlBuilder.append("&verifyServerCertificate=false");
            } else {
                urlBuilder.append("&useSSL=false");
            }
            if (config.allowPublicKeyRetrieval) urlBuilder.append("&allowPublicKeyRetrieval=true");
            url = urlBuilder.toString();
        }

        Properties props = new Properties();
        props.setProperty("user", config.user);
        props.setProperty("password", config.password != null ? config.password : "");
        return DriverManager.getConnection(url, props);
    }
}