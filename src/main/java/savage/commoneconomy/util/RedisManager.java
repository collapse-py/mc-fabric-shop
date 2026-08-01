package savage.commoneconomy.util;

import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.sync.RedisCommands;
import io.lettuce.core.pubsub.RedisPubSubAdapter;
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection;
import savage.commoneconomy.EconomyManager;
import savage.commoneconomy.SavsCommonEconomy;
import savage.commoneconomy.config.ConfigManager;
import savage.commoneconomy.model.AccountData;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages Redis Pub/Sub for cross-server balance synchronization.
 */
public class RedisManager {

    private static class Holder {
        static final RedisManager INSTANCE = new RedisManager();
    }
    private RedisClient client;
    private StatefulRedisPubSubConnection<String, String> pubSubConnection;
    private RedisCommands<String, String> syncCommands;
    private String channel;
    private static final String BALANCE_KEY_PREFIX = "savs-eco:balance:";
    private static final String BALANCES_HASH = "savs-economy:balances";

    private RedisManager() {
        var config = ConfigManager.getConfig().redis;
        this.channel = config.channel;
    }

    public static RedisManager getInstance() {
        return Holder.INSTANCE;
    }

    /**
     * Connects to the Redis server and subscribes to the update channel.
     */
    public void connect() {
        if (client != null) return;

        var config = ConfigManager.getConfig().redis;
        try {
            RedisURI uri = RedisURI.Builder.redis(config.host, config.port)
                    .withPassword(config.password.toCharArray())
                    .withTimeout(Duration.ofMillis(30000))
                    .build();

            this.client = RedisClient.create(uri);
            this.pubSubConnection = client.connectPubSub();
            this.syncCommands = client.connect().sync();

            pubSubConnection.addListener(new RedisPubSubAdapter<String, String>() {
                @Override
                public void message(String channel, String message) {
                    if (channel.equals(RedisManager.this.channel)) {
                        handleMessage(message);
                    }
                }
            });

            pubSubConnection.sync().subscribe(channel);
            SavsCommonEconomy.LOGGER.info("Connected to Redis for balance synchronization.");
        } catch (Exception e) {
            SavsCommonEconomy.LOGGER.error("Failed to connect to Redis!", e);
        }
    }

    /**
     * Publishes a balance update to other servers.
     */
    public void publishUpdate(UUID uuid) {
        if (pubSubConnection != null && pubSubConnection.isOpen()) {
            pubSubConnection.async().publish(channel, "UPDATE:" + uuid.toString());
        }
    }

    /**
     * Writes a full account snapshot into a Redis Hash for external consumers (e.g. web ranking).
     */
    public void publishAccount(UUID uuid, AccountData data) {
        if (syncCommands == null) return;
        try {
            String key = BALANCES_HASH + ":" + uuid.toString();
            syncCommands.hset(key, "name", data.getName());
            syncCommands.hset(key, "balance", data.getBalance().toPlainString());
            syncCommands.hset(key, "version", String.valueOf(data.getVersion()));
            syncCommands.hset(key, "updatedAt", String.valueOf(System.currentTimeMillis()));
        } catch (Exception e) {
            if (ConfigManager.getConfig().redis.debugLogging) {
                SavsCommonEconomy.LOGGER.error("Failed to publish account snapshot to Redis: " + uuid, e);
            }
        }
    }

    /**
     * Triggers a full sync request on the channel so consumers can refresh their cache.
     */
    public void publishFullSync() {
        if (pubSubConnection != null && pubSubConnection.isOpen()) {
            pubSubConnection.async().publish(channel, "FULL_SYNC");
        }
    }

    /**
     * Reads all account snapshots from Redis Hashes. Used by external consumers to build the leaderboard.
     */
    public Map<String, AccountData> readAllAccounts() {
        Map<String, AccountData> result = new java.util.HashMap<>();
        if (syncCommands == null) return result;
        try {
            var keys = syncCommands.keys(BALANCES_HASH + ":*");
            if (keys == null) return result;
            for (String key : keys) {
                try {
                    String uuidStr = key.substring(BALANCES_HASH.length() + 1);
                    var fields = syncCommands.hgetall(key);
                    if (fields == null || fields.isEmpty()) continue;
                    String name = fields.getOrDefault("name", "Unknown");
                    String balanceStr = fields.getOrDefault("balance", "0");
                    String versionStr = fields.getOrDefault("version", "0");
                    BigDecimal balance = new BigDecimal(balanceStr);
                    long version = Long.parseLong(versionStr);
                    AccountData data = new AccountData(name, balance, version);
                    result.put(uuidStr, data);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception e) {
            SavsCommonEconomy.LOGGER.error("Failed to read accounts from Redis", e);
        }
        return result;
    }

    /**
     * Handles an incoming balance update message from another server.
     */
    private void handleMessage(String message) {
        if (message.startsWith("UPDATE:")) {
            String uuidStr = message.substring(7);
            try {
                UUID uuid = UUID.fromString(uuidStr);
                EconomyManager.getInstance().invalidateCache(uuid);
                invalidateCache(uuid);
                if (ConfigManager.getConfig().redis.debugLogging) {
                    SavsCommonEconomy.LOGGER.info("Redis: Invalidated cache for " + uuid);
                }
            } catch (IllegalArgumentException e) {
                SavsCommonEconomy.LOGGER.error("Received malformed Redis message: " + message);
            }
        } else if (message.equals("FULL_SYNC")) {
            invalidateAllCache();
            SavsCommonEconomy.LOGGER.info("Redis: Received FULL_SYNC, invalidated all caches");
        }
    }

    /**
     * Gets balance from Redis cache.
     * Returns Optional.empty() if not found or error.
     */
    public Optional<CachedBalance> getBalanceFromCache(UUID uuid) {
        if (syncCommands == null) return Optional.empty();
        try {
            String key = BALANCE_KEY_PREFIX + uuid.toString().replace("-", "").toLowerCase();
            var fields = syncCommands.hgetall(key);
            if (fields == null || fields.isEmpty()) return Optional.empty();

            String balanceStr = fields.get("balance");
            String versionStr = fields.get("version");
            String updatedAtStr = fields.get("updatedAt");

            if (balanceStr == null || versionStr == null) return Optional.empty();

            BigDecimal balance = new BigDecimal(balanceStr);
            long version = Long.parseLong(versionStr);
            long updatedAt = updatedAtStr != null ? Long.parseLong(updatedAtStr) : 0;
            return Optional.of(new CachedBalance(balance, version, updatedAt));
        } catch (Exception e) {
            SavsCommonEconomy.LOGGER.warn("Redis getBalanceFromCache failed: " + uuid, e);
            return Optional.empty();
        }
    }

    /**
     * Puts balance to Redis cache with TTL.
     */
    public void putBalanceToCache(UUID uuid, BigDecimal balance, long version) {
        if (syncCommands == null) return;
        try {
            String key = BALANCE_KEY_PREFIX + uuid.toString().replace("-", "").toLowerCase();
            syncCommands.hset(key, "balance", balance.toPlainString());
            syncCommands.hset(key, "version", String.valueOf(version));
            syncCommands.hset(key, "updatedAt", String.valueOf(System.currentTimeMillis()));
            syncCommands.expire(key, 1800); // 30 minutes TTL
        } catch (Exception e) {
            SavsCommonEconomy.LOGGER.warn("Redis putBalanceToCache failed: " + uuid, e);
        }
    }

    /**
     * Invalidates a single balance cache entry.
     */
    public void invalidateCache(UUID uuid) {
        if (syncCommands == null) return;
        try {
            String key = BALANCE_KEY_PREFIX + uuid.toString().replace("-", "").toLowerCase();
            syncCommands.del(key);
        } catch (Exception e) {
            SavsCommonEconomy.LOGGER.warn("Redis invalidateCache failed: " + uuid, e);
        }
    }

    /**
     * Invalidates all balance cache entries.
     */
    public void invalidateAllCache() {
        if (syncCommands == null) return;
        try {
            var keys = syncCommands.keys(BALANCE_KEY_PREFIX + "*");
            if (keys != null && !keys.isEmpty()) {
                syncCommands.del(keys.toArray(new String[0]));
            }
        } catch (Exception e) {
            SavsCommonEconomy.LOGGER.warn("Redis invalidateAllCache failed", e);
        }
    }

    public static class CachedBalance {
        public final BigDecimal balance;
        public final long version;
        public final long updatedAt;

        public CachedBalance(BigDecimal balance, long version, long updatedAt) {
            this.balance = balance;
            this.version = version;
            this.updatedAt = updatedAt;
        }
    }

    /**
     * Shuts down the Redis connections.
     */
    public void shutdown() {
        if (pubSubConnection != null) {
            pubSubConnection.close();
        }
        if (client != null) {
            client.shutdown();
        }
    }
}
