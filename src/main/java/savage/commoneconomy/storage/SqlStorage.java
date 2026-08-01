package savage.commoneconomy.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import savage.commoneconomy.SavsCommonEconomy;
import savage.commoneconomy.config.ConfigManager;
import savage.commoneconomy.model.AccountData;

import java.sql.*;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * SQL-based storage implementation using HikariCP.
 * Handles MariaDB/MySQL/PostgreSQL/SQLite storage for cross-server synchronization.
 */
public class SqlStorage implements EconomyStorage {

    private HikariDataSource dataSource;
    private final ExecutorService executor;
    private final String storageType;
    private final String tablePrefix;

    public SqlStorage(ExecutorService executor) {
        this.executor = executor;
        var config = ConfigManager.getConfig().storage;
        this.storageType = config.type.toUpperCase();
        this.tablePrefix = config.tablePrefix;
        initConnection();
        validateConnection();
    }

    private void initConnection() {
        var config = ConfigManager.getConfig().storage;
        HikariConfig hikariConfig = new HikariConfig();
        
        String jdbcUrl;
        if ("POSTGRESQL".equalsIgnoreCase(storageType)) {
            jdbcUrl = buildPostgresUrl(config);
            hikariConfig.setDriverClassName("org.postgresql.Driver");
        } else if ("SQLITE".equalsIgnoreCase(storageType)) {
            jdbcUrl = "jdbc:sqlite:config/savs-common-economy/economy.db";
            hikariConfig.setDriverClassName("org.sqlite.JDBC");
            hikariConfig.setPoolName("SavsEconomyLitePool");
            hikariConfig.setMaximumPoolSize(1); // SQLite is best with a single write connection
        } else {
            // MYSQL or MARIADB - both use MariaDB driver which is MySQL-compatible
            jdbcUrl = buildMysqlUrl(config);
            hikariConfig.setDriverClassName("org.mariadb.jdbc.Driver");
            hikariConfig.setPoolName("SavsEconomyMySQLPool");
            // MySQL/MariaDB specific optimizations
            hikariConfig.addDataSourceProperty("cachePrepStmts", "true");
            hikariConfig.addDataSourceProperty("prepStmtCacheSize", "250");
            hikariConfig.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
            hikariConfig.addDataSourceProperty("useServerPrepStmts", "true");
            hikariConfig.addDataSourceProperty("rewriteBatchedStatements", "true");
            hikariConfig.addDataSourceProperty("useLocalSessionState", "true");
            hikariConfig.addDataSourceProperty("elideSetAutoCommits", "true");
            hikariConfig.addDataSourceProperty("maintainTimeStats", "false");
            hikariConfig.setMaximumPoolSize(config.poolSize);
            hikariConfig.setMinimumIdle(config.minimumIdle);
            hikariConfig.setMaxLifetime(config.maxLifetime);
            hikariConfig.setLeakDetectionThreshold(config.leakDetectionThreshold);
        }
        
        hikariConfig.setJdbcUrl(jdbcUrl);
        if (!"SQLITE".equalsIgnoreCase(storageType)) {
            hikariConfig.setUsername(config.user);
            hikariConfig.setPassword(config.password);
            hikariConfig.setConnectionTimeout(config.connectionTimeout);
            hikariConfig.setIdleTimeout(config.idleTimeout);
        }

        this.dataSource = new HikariDataSource(hikariConfig);
        setupTable();
    }

    private String buildMysqlUrl(savage.commoneconomy.config.EconomyConfig.StorageConfig config) {
        StringBuilder url = new StringBuilder("jdbc:mariadb://");
        url.append(config.host).append(":").append(config.port).append("/").append(config.database);
        url.append("?characterEncoding=").append(config.characterEncoding);
        url.append("&connectionCollation=").append(config.connectionCollation);
        
        if (config.useSSL) {
            url.append("&useSSL=true");
            if (config.requireSSL) {
                url.append("&requireSSL=true");
            }
            if (!config.verifyServerCertificate) {
                url.append("&verifyServerCertificate=false");
            }
        } else {
            url.append("&useSSL=false");
        }
        
        if (config.allowPublicKeyRetrieval) {
            url.append("&allowPublicKeyRetrieval=true");
        }
        
        url.append("&autoReconnect=true");
        url.append("&maxReconnects=3");
        url.append("&connectTimeout=").append(config.connectionTimeout);
        url.append("&socketTimeout=").append(config.idleTimeout);
        
        return url.toString();
    }

    private String buildPostgresUrl(savage.commoneconomy.config.EconomyConfig.StorageConfig config) {
        StringBuilder url = new StringBuilder("jdbc:postgresql://");
        url.append(config.host).append(":").append(config.port).append("/").append(config.database);
        url.append("?ApplicationName=SavsCommonEconomy");
        return url.toString();
    }

    private void validateConnection() {
        try (Connection conn = dataSource.getConnection()) {
            if (conn.isValid(5)) {
                SavsCommonEconomy.LOGGER.info("SQL storage connection validated successfully ({})", storageType);
            } else {
                SavsCommonEconomy.LOGGER.error("SQL storage connection validation failed!");
            }
        } catch (SQLException e) {
            SavsCommonEconomy.LOGGER.error("Failed to validate SQL storage connection: {}", e.getMessage());
            throw new RuntimeException("Database connection failed", e);
        }
    }

    public boolean healthCheck() {
        try (Connection conn = dataSource.getConnection()) {
            return conn.isValid(5);
        } catch (SQLException e) {
            SavsCommonEconomy.LOGGER.warn("SQL health check failed: {}", e.getMessage());
            return false;
        }
    }

    private void setupTable() {
        String sql;
        if ("POSTGRESQL".equalsIgnoreCase(storageType)) {
            sql = "CREATE TABLE IF NOT EXISTS " + tablePrefix + "balances (" +
                  "uuid UUID PRIMARY KEY, " +
                  "name VARCHAR(255), " +
                  "balance DECIMAL(30, 2), " +
                  "version BIGINT DEFAULT 0)";
        } else {
            // MariaDB/MySQL/SQLite use VARCHAR for UUID
            sql = "CREATE TABLE IF NOT EXISTS " + tablePrefix + "balances (" +
                  "uuid VARCHAR(36) PRIMARY KEY, " +
                  "name VARCHAR(255), " +
                  "balance DECIMAL(30, 2), " +
                  "version BIGINT DEFAULT 0)";
        }
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute(sql);
            SavsCommonEconomy.LOGGER.info("SQL table '{}balances' ready", tablePrefix);
        } catch (SQLException e) {
            SavsCommonEconomy.LOGGER.error("Failed to setup SQL tables!", e);
        }
    }

    @Override
    public CompletableFuture<AccountData> loadAccount(UUID uuid) {
        return CompletableFuture.supplyAsync(() -> {
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement stmt = conn.prepareStatement("SELECT name, balance, version FROM " + tablePrefix + "balances WHERE uuid = ?")) {
                stmt.setString(1, uuid.toString());
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        AccountData data = new AccountData(rs.getString("name"), rs.getBigDecimal("balance"));
                        data.setVersion(rs.getLong("version"));
                        return data;
                    }
                }
            } catch (SQLException e) {
                SavsCommonEconomy.LOGGER.error("Failed to load account from SQL: " + uuid, e);
            }
            return null;
        }, executor);
    }

    @Override
    public CompletableFuture<Void> saveAccount(UUID uuid, AccountData data) {
        return CompletableFuture.runAsync(() -> {
            String query;
            if ("POSTGRESQL".equalsIgnoreCase(storageType) || "SQLITE".equalsIgnoreCase(storageType)) {
                query = "INSERT INTO " + tablePrefix + "balances (uuid, name, balance, version) VALUES (?, ?, ?, ?) " +
                         "ON CONFLICT (uuid) DO UPDATE SET name = EXCLUDED.name, balance = EXCLUDED.balance, version = EXCLUDED.version";
            } else {
                query = "INSERT INTO " + tablePrefix + "balances (uuid, name, balance, version) VALUES (?, ?, ?, ?) " +
                         "ON DUPLICATE KEY UPDATE name = ?, balance = ?, version = ?";
            }
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(query)) {
                stmt.setString(1, uuid.toString());
                stmt.setString(2, data.getName());
                stmt.setBigDecimal(3, data.getBalance());
                stmt.setLong(4, data.getVersion());
                
                if (!"POSTGRESQL".equalsIgnoreCase(storageType) && !"SQLITE".equalsIgnoreCase(storageType)) {
                    stmt.setString(5, data.getName());
                    stmt.setBigDecimal(6, data.getBalance());
                    stmt.setLong(7, data.getVersion());
                }
                
                stmt.executeUpdate();
            } catch (SQLException e) {
                SavsCommonEconomy.LOGGER.error("Failed to save account to SQL: " + uuid, e);
            }
        }, executor);
    }

    @Override
    public CompletableFuture<Boolean> saveAccountIfVersionMatches(UUID uuid, AccountData data, long expectedVersion) {
        return CompletableFuture.supplyAsync(() -> {
            // Use UPDATE with WHERE version = ? for optimistic locking (CAS)
            String query = "UPDATE " + tablePrefix + "balances SET name = ?, balance = ?, version = ? WHERE uuid = ? AND version = ?";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(query)) {
                stmt.setString(1, data.getName());
                stmt.setBigDecimal(2, data.getBalance());
                stmt.setLong(3, data.getVersion());
                stmt.setString(4, uuid.toString());
                stmt.setLong(5, expectedVersion);

                int rowsAffected = stmt.executeUpdate();
                if (rowsAffected == 0) {
                    // Either version conflict or account doesn't exist yet — try insert for new accounts
                    return false;
                }
                return true;
            } catch (SQLException e) {
                SavsCommonEconomy.LOGGER.error("Failed to CAS-save account to SQL: " + uuid, e);
                return false;
            }
        }, executor);
    }

    @Override
    public CompletableFuture<Map<UUID, AccountData>> loadAllAccounts() {
        return CompletableFuture.supplyAsync(() -> {
            Map<UUID, AccountData> accounts = new HashMap<>();
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement stmt = conn.prepareStatement("SELECT uuid, name, balance, version FROM " + tablePrefix + "balances")) {
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        UUID uuid = UUID.fromString(rs.getString("uuid"));
                        AccountData data = new AccountData(rs.getString("name"), rs.getBigDecimal("balance"));
                        data.setVersion(rs.getLong("version"));
                        accounts.put(uuid, data);
                    }
                }
            } catch (SQLException e) {
                SavsCommonEconomy.LOGGER.error("Failed to load all accounts from SQL", e);
            }
            return accounts;
        }, executor);
    }

    @Override
    public CompletableFuture<Void> deleteAccount(UUID uuid) {
        return CompletableFuture.runAsync(() -> {
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement stmt = conn.prepareStatement("DELETE FROM " + tablePrefix + "balances WHERE uuid = ?")) {
                stmt.setString(1, uuid.toString());
                stmt.executeUpdate();
            } catch (SQLException e) {
                SavsCommonEconomy.LOGGER.error("Failed to delete account from SQL: " + uuid, e);
            }
        }, executor);
    }

    @Override
    public void shutdown() {
        if (dataSource != null) {
            dataSource.close();
            SavsCommonEconomy.LOGGER.info("SQL storage connection pool closed");
        }
    }
}
