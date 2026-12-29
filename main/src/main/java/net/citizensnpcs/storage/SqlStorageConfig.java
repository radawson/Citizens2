package net.citizensnpcs.storage;

import java.io.File;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

import net.citizensnpcs.Settings.Setting;

/**
 * Connection and schema settings for {@link SqlStorage}.
 */
public final class SqlStorageConfig {
    public enum Type {
        SQLITE,
        MYSQL,
        MARIADB
    }

    private final Type type;
    private final File sqliteFile;
    private final String host;
    private final int port;
    private final String database;
    private final String username;
    private final String password;
    private final String tablePrefix;
    private final int maximumPoolSize;
    private final int minimumIdle;
    private final long connectionTimeoutMs;
    private final long idleTimeoutMs;
    private final long maxLifetimeMs;
    private final File yamlFile;
    private final boolean migrateFromYaml;

    public SqlStorageConfig(Type type, File sqliteFile, String host, int port, String database, String username,
            String password, String tablePrefix, int maximumPoolSize, int minimumIdle, long connectionTimeoutMs,
            long idleTimeoutMs, long maxLifetimeMs, File yamlFile, boolean migrateFromYaml) {
        this.type = Objects.requireNonNull(type, "type");
        this.sqliteFile = sqliteFile;
        this.host = host;
        this.port = port;
        this.database = database;
        this.username = username;
        this.password = password == null ? "" : password;
        this.tablePrefix = sanitizePrefix(tablePrefix);
        this.maximumPoolSize = Math.max(1, maximumPoolSize);
        this.minimumIdle = Math.max(0, minimumIdle);
        this.connectionTimeoutMs = Math.max(250L, connectionTimeoutMs);
        this.idleTimeoutMs = Math.max(0L, idleTimeoutMs);
        this.maxLifetimeMs = Math.max(0L, maxLifetimeMs);
        this.yamlFile = yamlFile;
        this.migrateFromYaml = migrateFromYaml;
    }

    public static SqlStorageConfig sqlite(File sqliteFile, File yamlFile, String tablePrefix) {
        return new SqlStorageConfig(Type.SQLITE, sqliteFile, null, 0, null, null, null, tablePrefix, 1, 1, 10000, 0, 0,
                yamlFile, true);
    }

    public static SqlStorageConfig fromSettings(File dataFolder) {
        Type type = parseType(Setting.STORAGE_TYPE.asString());
        File yaml = new File(dataFolder, Setting.STORAGE_FILE.asString());
        File sqlite = new File(dataFolder, Setting.STORAGE_SQLITE_FILE.asString());
        return new SqlStorageConfig(type, sqlite, Setting.STORAGE_MYSQL_HOST.asString(),
                Setting.STORAGE_MYSQL_PORT.asInt(), Setting.STORAGE_MYSQL_DATABASE.asString(),
                Setting.STORAGE_MYSQL_USERNAME.asString(), Setting.STORAGE_MYSQL_PASSWORD.asString(),
                Setting.STORAGE_TABLE_PREFIX.asString(), Setting.STORAGE_MYSQL_POOL_MAX.asInt(),
                Setting.STORAGE_MYSQL_POOL_MIN_IDLE.asInt(), Setting.STORAGE_MYSQL_POOL_CONNECTION_TIMEOUT_MS.asInt(),
                Setting.STORAGE_MYSQL_POOL_IDLE_TIMEOUT_MS.asInt(), Setting.STORAGE_MYSQL_POOL_MAX_LIFETIME_MS.asInt(),
                yaml, Setting.STORAGE_MIGRATE_FROM_YAML.asBoolean());
    }

    public static Type parseType(String raw) {
        if (raw == null)
            return Type.SQLITE;
        switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "mysql":
                return Type.MYSQL;
            case "mariadb":
                return Type.MARIADB;
            case "sqlite":
            default:
                return Type.SQLITE;
        }
    }

    public static String sanitizePrefix(String prefix) {
        String value = prefix == null ? "citizens_" : prefix.trim();
        if (value.isEmpty())
            return "";
        if (!PREFIX.matcher(value).matches())
            throw new IllegalArgumentException("Invalid SQL table prefix: " + prefix);
        return value;
    }

    public Type getType() {
        return type;
    }

    public File getSqliteFile() {
        return sqliteFile;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public String getDatabase() {
        return database;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public String getTablePrefix() {
        return tablePrefix;
    }

    public int getMaximumPoolSize() {
        return type == Type.SQLITE ? 1 : maximumPoolSize;
    }

    public int getMinimumIdle() {
        return type == Type.SQLITE ? 1 : minimumIdle;
    }

    public long getConnectionTimeoutMs() {
        return connectionTimeoutMs;
    }

    public long getIdleTimeoutMs() {
        return idleTimeoutMs;
    }

    public long getMaxLifetimeMs() {
        return maxLifetimeMs;
    }

    public File getYamlFile() {
        return yamlFile;
    }

    public boolean isMigrateFromYaml() {
        return migrateFromYaml;
    }

    public String table(String name) {
        return tablePrefix + name;
    }

    public String jdbcUrl() {
        if (type == Type.SQLITE) {
            return "jdbc:sqlite:" + sqliteFile.getAbsolutePath();
        }
        return "jdbc:mysql://" + host + ":" + port + "/" + database
                + "?useUnicode=true&characterEncoding=utf8&useSSL=false&allowPublicKeyRetrieval=true"
                + "&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true";
    }

    public String driverClassName() {
        if (type == Type.SQLITE)
            return "org.sqlite.JDBC";
        return firstPresent("clib.com.mysql.cj.jdbc.Driver", "com.mysql.cj.jdbc.Driver");
    }

    private static String firstPresent(String relocated, String original) {
        try {
            Class.forName(relocated);
            return relocated;
        } catch (ClassNotFoundException e) {
            return original;
        }
    }

    private static final Pattern PREFIX = Pattern.compile("[A-Za-z0-9_]*");
}
