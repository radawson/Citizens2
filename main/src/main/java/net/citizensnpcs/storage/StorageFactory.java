package net.citizensnpcs.storage;

import java.io.File;
import java.util.Locale;

import net.citizensnpcs.Settings.Setting;
import net.citizensnpcs.api.util.Messaging;
import net.citizensnpcs.api.util.Storage;
import net.citizensnpcs.util.AtomicYamlStorage;

/**
 * Builds the configured NPC {@link Storage} backend. YAML remains available; SQLite is the default SQL option.
 */
public final class StorageFactory {
    private StorageFactory() {
    }

    public static Storage createNpcStorage(File dataFolder) {
        String type = Setting.STORAGE_TYPE.asString();
        if (type == null)
            type = "sqlite";
        type = type.trim().toLowerCase(Locale.ROOT);
        File yamlFile = new File(dataFolder, Setting.STORAGE_FILE.asString());
        if (type.equals("yaml") || type.equals("yml")) {
            return new AtomicYamlStorage(yamlFile, "Citizens NPC Storage");
        }
        if (type.equals("sqlite") || type.equals("mysql") || type.equals("mariadb")) {
            try {
                return new SqlStorage(SqlStorageConfig.fromSettings(dataFolder));
            } catch (RuntimeException e) {
                Messaging.severe("Could not open SQL NPC storage: " + e.getMessage());
                e.printStackTrace();
                return null;
            }
        }
        Messaging.severe("Unknown storage.type '" + type + "'. Use yaml, sqlite, mysql, or mariadb.");
        return null;
    }

    public static void shutdown() {
        AtomicYamlStorage.shutdownWriter();
        SqlStorage.shutdownWriter();
    }

    public static void awaitPendingWrites() {
        AtomicYamlStorage.awaitPendingWrites();
        SqlStorage.awaitPendingWrites();
    }
}
