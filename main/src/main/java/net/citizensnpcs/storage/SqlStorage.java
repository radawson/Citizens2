package net.citizensnpcs.storage;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import net.citizensnpcs.api.util.DataKey;
import net.citizensnpcs.api.util.MemoryDataKey;
import net.citizensnpcs.api.util.Messaging;
import net.citizensnpcs.api.util.Storage;

/**
 * SQL {@link Storage} that keeps the same in-memory {@link DataKey} tree as YAML, then writes NPC records, locations,
 * and trait settings in a single transaction. Periodic saves run on a dedicated writer thread so MySQL I/O stays off
 * the server tick.
 */
public class SqlStorage implements Storage {
    private final SqlStorageConfig config;
    private final Map<String, Object> data = new LinkedHashMap<>();
    private HikariDataSource dataSource;
    private volatile int failAfterNpcWrites = -1;

    public SqlStorage(SqlStorageConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    /**
     * Test hook: abort the next save after this many NPC rows have been written, then roll back.
     */
    public void failAfterNpcWrites(int count) {
        this.failAfterNpcWrites = count;
    }

    public SqlStorageConfig getConfig() {
        return config;
    }

    @Override
    public DataKey getKey(String root) {
        synchronized (data) {
            return new MemoryDataKey(data).getRelative(root);
        }
    }

    @Override
    public boolean load() {
        try {
            openPool();
            try (Connection connection = dataSource.getConnection()) {
                createSchema(connection);
            }
            if (shouldMigrateFromYaml()) {
                migrateFromYaml();
            }
            return loadFromDatabase();
        } catch (Exception e) {
            Messaging.severe("Could not load SQL NPC storage: " + e.getMessage());
            e.printStackTrace();
            closePool();
            return false;
        }
    }

    @Override
    public void save() {
        doSave(false);
    }

    @Override
    public void saveAsync() {
        doSave(true);
    }

    public boolean isEmpty() {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery("SELECT COUNT(*) FROM " + config.table("npcs"))) {
            return !rs.next() || rs.getInt(1) == 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not inspect SQL NPC storage", e);
        }
    }

    public int countNpcs() {
        return count("npcs");
    }

    public int countTraits() {
        return count("traits");
    }

    public int countLocations() {
        return count("locations");
    }

    public MigrationResult migrateFromYaml() {
        return migrateFromYaml(false);
    }

    public MigrationResult migrateFromYaml(boolean force) {
        File yamlFile = config.getYamlFile();
        if (yamlFile == null || !yamlFile.exists()) {
            return MigrationResult.skipped("saves.yml was not found");
        }
        if (!force && !isEmpty()) {
            return MigrationResult.skipped("SQL storage already contains NPC rows");
        }
        Map<String, Object> imported = loadYamlFile(yamlFile);
        if (imported == null) {
            return MigrationResult.skipped("saves.yml could not be read");
        }
        synchronized (data) {
            data.clear();
            data.putAll(imported);
        }
        writeSnapshot(snapshot());
        markInitialized();
        MigrationResult result = countSnapshot(imported);
        Messaging.log("Migrated " + result.npcs + " NPCs, " + result.traits + " trait records, and " + result.locations
                + " locations from " + yamlFile.getName() + " into " + config.getType().name().toLowerCase()
                + " storage. Original file kept.");
        return result;
    }

    public void close() {
        awaitPendingWrites();
        closePool();
    }

    public static void awaitPendingWrites() {
        Future<?> barrier = WRITER.submit(() -> {
        });
        await(barrier);
    }

    public static void shutdownWriter() {
        awaitPendingWrites();
    }

    private void doSave(boolean async) {
        Map<String, Object> snapshot = snapshot();
        Future<?> future = WRITER.submit(() -> {
            try {
                writeSnapshot(snapshot);
            } catch (RuntimeException e) {
                if (!async) {
                    throw e;
                }
            }
        });
        if (!async) {
            await(future);
        }
    }

    private Map<String, Object> snapshot() {
        synchronized (data) {
            return copyMap(data);
        }
    }

    private void writeSnapshot(Map<String, Object> snapshot) {
        Connection connection = null;
        try {
            connection = dataSource.getConnection();
            connection.setAutoCommit(false);
            createSchema(connection);
            replaceAll(connection, snapshot);
            connection.commit();
            failAfterNpcWrites = -1;
        } catch (Exception e) {
            if (connection != null) {
                try {
                    connection.rollback();
                } catch (SQLException rollback) {
                    rollback.printStackTrace();
                }
            }
            Messaging.severe("Could not save SQL NPC storage: " + e.getMessage());
            e.printStackTrace();
            if (e instanceof RuntimeException) {
                throw (RuntimeException) e;
            }
            throw new IllegalStateException("SQL NPC save failed", e);
        } finally {
            if (connection != null) {
                try {
                    connection.setAutoCommit(true);
                    connection.close();
                } catch (SQLException e) {
                    e.printStackTrace();
                }
            }
        }
    }

    private void replaceAll(Connection connection, Map<String, Object> snapshot) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM " + config.table("traits"));
            statement.executeUpdate("DELETE FROM " + config.table("locations"));
            statement.executeUpdate("DELETE FROM " + config.table("npcs"));
        }
        writeMeta(connection, snapshot);
        Object npcNode = snapshot.get("npc");
        if (!(npcNode instanceof Map))
            return;
        @SuppressWarnings("unchecked")
        Map<String, Object> npcs = (Map<String, Object>) npcNode;
        int written = 0;
        for (Map.Entry<String, Object> entry : npcs.entrySet()) {
            Integer id = parseId(entry.getKey());
            if (id == null || !(entry.getValue() instanceof Map))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> npc = (Map<String, Object>) entry.getValue();
            insertNpc(connection, id, npc);
            insertLocation(connection, id, npc);
            insertTraits(connection, id, npc);
            written++;
            if (failAfterNpcWrites >= 0 && written >= failAfterNpcWrites) {
                throw new SQLException("Simulated SQL save failure after " + written + " NPC(s)");
            }
        }
    }

    private void insertNpc(Connection connection, int id, Map<String, Object> npc) throws SQLException {
        String sql = "INSERT INTO " + config.table("npcs")
                + " (id, uuid, name, traitnames, data) VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            statement.setString(2, stringValue(npc.get("uuid")));
            statement.setString(3, stringValue(npc.get("name")));
            statement.setString(4, stringValue(npc.get("traitnames")));
            statement.setString(5, dumpYaml(npc));
            statement.executeUpdate();
        }
    }

    @SuppressWarnings("unchecked")
    private void insertLocation(Connection connection, int id, Map<String, Object> npc) throws SQLException {
        Object traitsNode = npc.get("traits");
        if (!(traitsNode instanceof Map))
            return;
        Object locationNode = ((Map<String, Object>) traitsNode).get("location");
        if (!(locationNode instanceof Map))
            return;
        Map<String, Object> location = (Map<String, Object>) locationNode;
        String sql = "INSERT INTO " + config.table("locations")
                + " (npc_id, world, world_id, x, y, z, yaw, pitch, body_yaw) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            statement.setString(2, stringValue(location.get("world")));
            statement.setString(3, stringValue(location.get("worldid")));
            statement.setDouble(4, doubleValue(location.get("x")));
            statement.setDouble(5, doubleValue(location.get("y")));
            statement.setDouble(6, doubleValue(location.get("z")));
            statement.setDouble(7, doubleValue(location.get("yaw")));
            statement.setDouble(8, doubleValue(location.get("pitch")));
            if (location.containsKey("bodyYaw")) {
                statement.setDouble(9, doubleValue(location.get("bodyYaw")));
            } else {
                statement.setObject(9, null);
            }
            statement.executeUpdate();
        }
    }

    @SuppressWarnings("unchecked")
    private void insertTraits(Connection connection, int id, Map<String, Object> npc) throws SQLException {
        Object traitsNode = npc.get("traits");
        if (!(traitsNode instanceof Map))
            return;
        Map<String, Object> traits = (Map<String, Object>) traitsNode;
        String sql = "INSERT INTO " + config.table("traits") + " (npc_id, trait_name, settings) VALUES (?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (Map.Entry<String, Object> trait : traits.entrySet()) {
                statement.setInt(1, id);
                statement.setString(2, trait.getKey());
                statement.setString(3, dumpYaml(trait.getValue()));
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private void writeMeta(Connection connection, Map<String, Object> snapshot) throws SQLException {
        Map<String, Object> meta = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : snapshot.entrySet()) {
            if (!"npc".equals(entry.getKey())) {
                meta.put(entry.getKey(), entry.getValue());
            }
        }
        meta.put("initialized", "true");
        try (PreparedStatement delete = connection
                .prepareStatement("DELETE FROM " + config.table("meta") + " WHERE meta_key = ?");
                PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO " + config.table("meta") + " (meta_key, meta_value) VALUES (?, ?)")) {
            for (Map.Entry<String, Object> entry : meta.entrySet()) {
                delete.setString(1, entry.getKey());
                delete.executeUpdate();
                insert.setString(1, entry.getKey());
                insert.setString(2, dumpYaml(entry.getValue()));
                insert.executeUpdate();
            }
        }
    }

    private boolean loadFromDatabase() throws SQLException {
        Map<String, Object> loaded = new LinkedHashMap<>();
        try (Connection connection = dataSource.getConnection()) {
            try (Statement statement = connection.createStatement();
                    ResultSet rs = statement
                            .executeQuery("SELECT meta_key, meta_value FROM " + config.table("meta"))) {
                while (rs.next()) {
                    String key = rs.getString(1);
                    if ("initialized".equals(key))
                        continue;
                    Object value = loadYaml(rs.getString(2));
                    if (value instanceof Map) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> map = copyMap((Map<String, Object>) value);
                        loaded.put(key, map);
                    } else {
                        loaded.put(key, value);
                    }
                }
            }
            Map<String, Object> npcs = new LinkedHashMap<>();
            try (Statement statement = connection.createStatement();
                    ResultSet rs = statement.executeQuery(
                            "SELECT id, data FROM " + config.table("npcs") + " ORDER BY id")) {
                while (rs.next()) {
                    Object npc = loadYaml(rs.getString("data"));
                    if (npc instanceof Map) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> npcMap = copyMap((Map<String, Object>) npc);
                        transformListsToMaps(npcMap);
                        npcs.put(String.valueOf(rs.getInt("id")), npcMap);
                    }
                }
            }
            if (!npcs.isEmpty()) {
                loaded.put("npc", npcs);
            }
        }
        transformListsToMaps(loaded);
        synchronized (data) {
            data.clear();
            data.putAll(loaded);
        }
        return true;
    }

    private boolean shouldMigrateFromYaml() {
        if (!config.isMigrateFromYaml())
            return false;
        File yamlFile = config.getYamlFile();
        if (yamlFile == null || !yamlFile.exists() || yamlFile.length() == 0)
            return false;
        if (!isEmpty())
            return false;
        return !isInitialized();
    }

    private boolean isInitialized() {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT meta_value FROM " + config.table("meta") + " WHERE meta_key = ?")) {
            statement.setString(1, "initialized");
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            return false;
        }
    }

    private void markInitialized() {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement delete = connection
                        .prepareStatement("DELETE FROM " + config.table("meta") + " WHERE meta_key = ?");
                PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO " + config.table("meta") + " (meta_key, meta_value) VALUES (?, ?)")) {
            delete.setString(1, "initialized");
            delete.executeUpdate();
            insert.setString(1, "initialized");
            insert.setString(2, dumpYaml("true"));
            insert.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Could not mark SQL storage as initialized", e);
        }
    }

    private void openPool() {
        if (config.getType() == SqlStorageConfig.Type.SQLITE) {
            File file = config.getSqliteFile();
            File parent = file.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
        }
        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("Citizens-SQL");
        hikari.setJdbcUrl(config.jdbcUrl());
        hikari.setDriverClassName(config.driverClassName());
        if (config.getType() != SqlStorageConfig.Type.SQLITE) {
            hikari.setUsername(config.getUsername());
            hikari.setPassword(config.getPassword());
        }
        hikari.setMaximumPoolSize(config.getMaximumPoolSize());
        hikari.setMinimumIdle(config.getMinimumIdle());
        hikari.setConnectionTimeout(config.getConnectionTimeoutMs());
        if (config.getIdleTimeoutMs() > 0) {
            hikari.setIdleTimeout(config.getIdleTimeoutMs());
        }
        if (config.getMaxLifetimeMs() > 0) {
            hikari.setMaxLifetime(config.getMaxLifetimeMs());
        }
        hikari.setAutoCommit(true);
        dataSource = new HikariDataSource(hikari);
        if (config.getType() == SqlStorageConfig.Type.SQLITE) {
            try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
                statement.execute("PRAGMA journal_mode = WAL");
            } catch (SQLException e) {
                throw new IllegalStateException("Could not configure SQLite", e);
            }
        }
    }

    private void closePool() {
        if (dataSource != null) {
            dataSource.close();
            dataSource = null;
        }
    }

    private void createSchema(Connection connection) throws SQLException {
        String text = config.getType() == SqlStorageConfig.Type.SQLITE ? "TEXT" : "LONGTEXT";
        String dbl = config.getType() == SqlStorageConfig.Type.SQLITE ? "REAL" : "DOUBLE";
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + config.table("meta") + " ("
                    + "meta_key VARCHAR(191) NOT NULL PRIMARY KEY, meta_value " + text + ")");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + config.table("npcs") + " ("
                    + "id INTEGER NOT NULL PRIMARY KEY, uuid VARCHAR(36), name " + text + ", traitnames " + text
                    + ", data " + text + " NOT NULL)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + config.table("locations") + " ("
                    + "npc_id INTEGER NOT NULL PRIMARY KEY, world VARCHAR(191), world_id VARCHAR(36), x " + dbl + ", y "
                    + dbl + ", z " + dbl + ", yaw " + dbl + ", pitch " + dbl + ", body_yaw " + dbl + ")");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + config.table("traits") + " ("
                    + "npc_id INTEGER NOT NULL, trait_name VARCHAR(191) NOT NULL, settings " + text
                    + ", PRIMARY KEY (npc_id, trait_name))");
        }
    }

    private int count(String table) {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery("SELECT COUNT(*) FROM " + config.table(table))) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not count " + table, e);
        }
    }

    @SuppressWarnings("unchecked")
    private static MigrationResult countSnapshot(Map<String, Object> snapshot) {
        int npcs = 0;
        int traits = 0;
        int locations = 0;
        Object npcNode = snapshot.get("npc");
        if (npcNode instanceof Map) {
            for (Object value : ((Map<String, Object>) npcNode).values()) {
                if (!(value instanceof Map))
                    continue;
                npcs++;
                Object traitsNode = ((Map<String, Object>) value).get("traits");
                if (traitsNode instanceof Map) {
                    Map<String, Object> traitMap = (Map<String, Object>) traitsNode;
                    traits += traitMap.size();
                    if (traitMap.containsKey("location")) {
                        locations++;
                    }
                }
            }
        }
        return new MigrationResult(true, npcs, traits, locations, "imported");
    }

    private static Integer parseId(String key) {
        try {
            return Integer.parseInt(key);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static double doubleValue(Object value) {
        if (value instanceof Number)
            return ((Number) value).doubleValue();
        if (value == null)
            return 0;
        try {
            return Double.parseDouble(value.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String dumpYaml(Object value) {
        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        return new Yaml(options).dump(value);
    }

    private static Object loadYaml(String raw) {
        if (raw == null || raw.isEmpty())
            return null;
        LoaderOptions options = new LoaderOptions();
        options.setCodePointLimit(64 * 1024 * 1024);
        return new Yaml(options).load(raw);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadYamlFile(File file) {
        try (java.io.FileReader reader = new java.io.FileReader(file)) {
            LoaderOptions options = new LoaderOptions();
            options.setCodePointLimit(64 * 1024 * 1024);
            Object loaded = new Yaml(options).load(reader);
            if (!(loaded instanceof Map))
                return new LinkedHashMap<>();
            Map<String, Object> imported = copyMap((Map<String, Object>) loaded);
            transformListsToMaps(imported);
            return imported;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> copyMap(Map<String, Object> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (source == null)
            return result;
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            result.put(String.valueOf(entry.getKey()), copyValue(entry.getValue()));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static void transformListsToMaps(Map<String, Object> map) {
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof List) {
                Map<String, Object> indexed = new LinkedHashMap<>();
                int i = 0;
                for (Object item : (List<?>) value) {
                    Object copied = copyValue(item);
                    indexed.put(String.valueOf(i++), copied);
                    if (copied instanceof Map) {
                        transformListsToMaps((Map<String, Object>) copied);
                    }
                }
                entry.setValue(indexed);
            } else if (value instanceof Map) {
                Map<String, Object> mutable = value instanceof LinkedHashMap ? (Map<String, Object>) value
                        : new LinkedHashMap<>((Map<String, Object>) value);
                entry.setValue(mutable);
                transformListsToMaps(mutable);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Object copyValue(Object source) {
        if (source instanceof Map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) source).entrySet()) {
                result.put(String.valueOf(entry.getKey()), copyValue(entry.getValue()));
            }
            return result;
        }
        if (source instanceof List) {
            List<Object> result = new ArrayList<>();
            for (Object item : (List<?>) source) {
                result.add(copyValue(item));
            }
            return result;
        }
        return source;
    }

    private static void await(Future<?> future) {
        try {
            future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            e.printStackTrace();
        } catch (ExecutionException e) {
            e.getCause().printStackTrace();
            if (e.getCause() instanceof RuntimeException) {
                throw (RuntimeException) e.getCause();
            }
            throw new IllegalStateException("SQL NPC save failed", e.getCause());
        }
    }

    public static final class MigrationResult {
        public final boolean imported;
        public final int npcs;
        public final int traits;
        public final int locations;
        public final String message;

        private MigrationResult(boolean imported, int npcs, int traits, int locations, String message) {
            this.imported = imported;
            this.npcs = npcs;
            this.traits = traits;
            this.locations = locations;
            this.message = message;
        }

        static MigrationResult skipped(String message) {
            return new MigrationResult(false, 0, 0, 0, message);
        }
    }

    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(new ThreadFactory() {
        private final AtomicInteger index = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "Citizens-SQL-Writer-" + index.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    });
}
