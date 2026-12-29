package net.citizensnpcs.storage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import net.citizensnpcs.api.util.DataKey;

public class SqlStorageTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private SqlStorage storage;

    @After
    public void tearDown() {
        if (storage != null) {
            storage.close();
            storage = null;
        }
        SqlStorage.awaitPendingWrites();
    }

    @Test
    public void sqliteRoundTripPreservesNpcTraitAndLocationData() throws Exception {
        File db = folder.newFile("citizens.db");
        storage = new SqlStorage(SqlStorageConfig.sqlite(db, null, "citizens_"));
        assertTrue(storage.load());

        DataKey root = storage.getKey("");
        root.setInt("last-created-npc-id", 1);
        root.setString("npc.0.name", "Guard");
        root.setString("npc.0.uuid", "11111111-1111-4111-8111-111111111111");
        root.setString("npc.0.traitnames", "location,lookclose");
        root.setString("npc.0.traits.location.world", "world");
        root.setDouble("npc.0.traits.location.x", 12.5);
        root.setDouble("npc.0.traits.location.y", 64.0);
        root.setDouble("npc.0.traits.location.z", 8.0);
        root.setBoolean("npc.0.traits.lookclose.enabled", true);
        root.setDouble("npc.0.traits.lookclose.range", 6.5);
        root.setString("npc.1.name", "Merchant");
        root.setString("npc.1.traitnames", "location,text");
        root.setString("npc.1.traits.location.world", "world");
        root.setDouble("npc.1.traits.location.x", 20.0);
        root.setDouble("npc.1.traits.location.y", 65.0);
        root.setDouble("npc.1.traits.location.z", 4.0);
        root.setString("npc.1.traits.text.text.0", "Welcome");
        root.setString("npc.1.metadata.description", "Long merchant description");
        storage.save();
        storage.close();

        storage = new SqlStorage(SqlStorageConfig.sqlite(db, null, "citizens_"));
        assertTrue(storage.load());
        DataKey loaded = storage.getKey("");
        assertEquals(1, loaded.getInt("last-created-npc-id"));
        assertEquals("Guard", loaded.getString("npc.0.name"));
        assertEquals("world", loaded.getString("npc.0.traits.location.world"));
        assertEquals(12.5, loaded.getDouble("npc.0.traits.location.x"), 0.0001);
        assertEquals(6.5, loaded.getDouble("npc.0.traits.lookclose.range"), 0.0001);
        assertEquals("Merchant", loaded.getString("npc.1.name"));
        assertEquals("Welcome", loaded.getString("npc.1.traits.text.text.0"));
        assertEquals("Long merchant description", loaded.getString("npc.1.metadata.description"));
        assertEquals(2, storage.countNpcs());
        assertEquals(4, storage.countTraits());
        assertEquals(2, storage.countLocations());
        assertTrue(tableExists(db, "citizens_npcs"));
        assertTrue(tableExists(db, "citizens_traits"));
        assertTrue(tableExists(db, "citizens_locations"));
    }

    @Test
    public void migratesSampleSavesYamlAndKeepsOriginalFile() throws Exception {
        File yaml = folder.newFile("saves.yml");
        Files.write(yaml.toPath(), readFixture().getBytes(StandardCharsets.UTF_8));
        String original = new String(Files.readAllBytes(yaml.toPath()), StandardCharsets.UTF_8);
        File db = folder.newFile("citizens.db");

        storage = new SqlStorage(SqlStorageConfig.sqlite(db, yaml, "citizens_"));
        assertTrue(storage.load());

        DataKey loaded = storage.getKey("");
        assertEquals(2, loaded.getInt("last-created-npc-id"));
        assertEquals("Guard", loaded.getString("npc.0.name"));
        assertEquals("Merchant", loaded.getString("npc.1.name"));
        assertEquals("Archer", loaded.getString("npc.2.name"));
        assertEquals(8.0, loaded.getDouble("npc.0.traits.lookclose.range"), 0.0001);
        assertEquals("Hello traveller", loaded.getString("npc.0.traits.text.text.0"));
        assertEquals("The gate closes at dusk", loaded.getString("npc.0.traits.text.text.1"));
        assertEquals("A long free-form merchant description used for conversation and AI prompts.",
                loaded.getString("npc.1.metadata.description"));
        assertEquals("world_nether", loaded.getString("npc.2.traits.location.world"));
        assertEquals(3, storage.countNpcs());
        assertEquals(10, storage.countTraits());
        assertEquals(3, storage.countLocations());
        assertTrue(yaml.exists());
        assertEquals(original, new String(Files.readAllBytes(yaml.toPath()), StandardCharsets.UTF_8));
    }

    @Test
    public void migratesUnquotedNpcIdsFromSavesYaml() throws Exception {
        File yaml = folder.newFile("saves.yml");
        Files.write(yaml.toPath(), ("last-created-npc-id: 0\n" + "npc:\n" + "  0:\n" + "    name: Guard\n"
                + "    traitnames: location,lookclose\n" + "    traits:\n" + "      location:\n" + "        world: world\n"
                + "        x: 1.0\n" + "        y: 64.0\n" + "        z: 2.0\n" + "      lookclose:\n"
                + "        enabled: true\n" + "        range: 4.0\n").getBytes(StandardCharsets.UTF_8));
        File db = folder.newFile("citizens.db");

        storage = new SqlStorage(SqlStorageConfig.sqlite(db, yaml, "citizens_"));
        assertTrue(storage.load());
        assertEquals("Guard", storage.getKey("").getString("npc.0.name"));
        assertEquals(4.0, storage.getKey("").getDouble("npc.0.traits.lookclose.range"), 0.0001);
        assertEquals(1, storage.countNpcs());
        assertEquals(2, storage.countTraits());
        assertEquals(1, storage.countLocations());
    }

    @Test
    public void secondLoadReusesOpenPool() throws Exception {
        File db = folder.newFile("citizens.db");
        storage = new SqlStorage(SqlStorageConfig.sqlite(db, null, "citizens_"));
        assertTrue(storage.load());
        storage.getKey("").setString("npc.0.name", "Guard");
        storage.save();
        assertTrue(storage.load());
        assertEquals("Guard", storage.getKey("").getString("npc.0.name"));
    }

    @Test
    public void deletedMetadataDoesNotReturnAfterReload() throws Exception {
        File db = folder.newFile("citizens.db");
        storage = new SqlStorage(SqlStorageConfig.sqlite(db, null, "citizens_"));
        assertTrue(storage.load());
        DataKey root = storage.getKey("");
        root.setInt("last-created-npc-id", 0);
        root.setString("custom-meta", "keep");
        storage.save();
        root.removeKey("custom-meta");
        storage.save();
        storage.close();

        storage = new SqlStorage(SqlStorageConfig.sqlite(db, null, "citizens_"));
        assertTrue(storage.load());
        assertFalse(storage.getKey("").keyExists("custom-meta"));
        assertEquals(0, storage.getKey("").getInt("last-created-npc-id"));
    }

    @Test
    public void migrateWithoutForceDoesNotRestoreDeletedNpcs() throws Exception {
        File yaml = folder.newFile("saves.yml");
        Files.write(yaml.toPath(), readFixture().getBytes(StandardCharsets.UTF_8));
        File db = folder.newFile("citizens.db");
        storage = new SqlStorage(SqlStorageConfig.sqlite(db, yaml, "citizens_"));
        assertTrue(storage.load());
        storage.getKey("npc").removeKey("0");
        storage.getKey("npc").removeKey("1");
        storage.getKey("npc").removeKey("2");
        storage.save();
        assertEquals(0, storage.countNpcs());

        SqlStorage.MigrationResult skipped = storage.migrateFromYaml(false);
        assertFalse(skipped.imported);
        assertEquals(0, storage.countNpcs());

        SqlStorage.MigrationResult forced = storage.migrateFromYaml(true);
        assertTrue(forced.imported);
        assertEquals(3, storage.countNpcs());
    }

    @Test
    public void failedMigrationLeavesMemoryUnchanged() throws Exception {
        File yaml = folder.newFile("saves.yml");
        Files.write(yaml.toPath(), readFixture().getBytes(StandardCharsets.UTF_8));
        File db = folder.newFile("citizens.db");
        storage = new SqlStorage(SqlStorageConfig.sqlite(db, yaml, "citizens_"));
        assertTrue(storage.load());
        storage.getKey("").setString("npc.0.name", "LiveGuard");
        storage.save();
        storage.failAfterNpcWrites(1);

        SqlStorage.MigrationResult result = storage.migrateFromYaml(true);
        assertFalse(result.imported);
        assertEquals("LiveGuard", storage.getKey("").getString("npc.0.name"));
        storage.close();

        storage = new SqlStorage(SqlStorageConfig.sqlite(db, yaml, "citizens_"));
        assertTrue(storage.load());
        assertEquals("LiveGuard", storage.getKey("").getString("npc.0.name"));
    }

    @Test
    public void unreadableYamlFailsLoadInsteadOfStartingEmpty() throws Exception {
        File yaml = folder.newFile("saves.yml");
        Files.write(yaml.toPath(), "npc: [unterminated".getBytes(StandardCharsets.UTF_8));
        File db = folder.newFile("citizens.db");
        storage = new SqlStorage(SqlStorageConfig.sqlite(db, yaml, "citizens_"));
        assertFalse(storage.load());
    }

    @Test
    public void queuedSaveDoesNotOverwriteLaterMigration() throws Exception {
        File yaml = folder.newFile("saves.yml");
        Files.write(yaml.toPath(), readFixture().getBytes(StandardCharsets.UTF_8));
        File db = folder.newFile("citizens.db");
        storage = new SqlStorage(SqlStorageConfig.sqlite(db, yaml, "citizens_"));
        assertTrue(storage.load());
        storage.getKey("").setString("npc.0.name", "Stale");
        storage.saveAsync();
        SqlStorage.MigrationResult result = storage.migrateFromYaml(true);
        assertTrue(result.imported);
        SqlStorage.awaitPendingWrites();
        storage.close();

        storage = new SqlStorage(SqlStorageConfig.sqlite(db, null, "citizens_"));
        assertTrue(storage.load());
        assertEquals("Guard", storage.getKey("").getString("npc.0.name"));
    }

    @Test
    public void mysqlUrlPrefersTlsByDefault() {
        SqlStorageConfig config = new SqlStorageConfig(SqlStorageConfig.Type.MYSQL, null, "10.10.13.212", 3306,
                "minecraft", "citizens", "secret", "citizens_", 10, 2, 10000, 600000, 1800000, null, true);
        assertTrue(config.jdbcUrl().contains("sslMode=PREFERRED"));
        assertFalse(config.jdbcUrl().contains("useSSL=false"));
    }

    @Test
    public void failedSaveRollsBackAndLeavesPreviousNpcDataIntact() throws Exception {
        File db = folder.newFile("citizens.db");
        storage = new SqlStorage(SqlStorageConfig.sqlite(db, null, "citizens_"));
        assertTrue(storage.load());
        writeThreeNpcs("original");
        storage.save();

        writeThreeNpcs("changed");
        storage.failAfterNpcWrites(1);
        storage.save();
        storage.close();

        storage = new SqlStorage(SqlStorageConfig.sqlite(db, null, "citizens_"));
        assertTrue(storage.load());
        DataKey loaded = storage.getKey("");
        assertEquals("original-0", loaded.getString("npc.0.traits.lookclose.note"));
        assertEquals("original-1", loaded.getString("npc.1.traits.lookclose.note"));
        assertEquals("original-2", loaded.getString("npc.2.traits.lookclose.note"));
        assertEquals(3, storage.countNpcs());
        assertFalse(loaded.getString("npc.0.traits.lookclose.note").startsWith("changed"));
    }

    private void writeThreeNpcs(String prefix) {
        DataKey root = storage.getKey("");
        root.setInt("last-created-npc-id", 2);
        for (int i = 0; i < 3; i++) {
            root.setString("npc." + i + ".name", "NPC" + i);
            root.setString("npc." + i + ".traitnames", "lookclose");
            root.setString("npc." + i + ".traits.lookclose.note", prefix + "-" + i);
        }
    }

    private String readFixture() throws Exception {
        try (java.io.InputStream in = SqlStorageTest.class.getResourceAsStream("/saves-sample.yml")) {
            if (in == null)
                throw new IllegalStateException("Missing saves-sample.yml fixture");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static boolean tableExists(File db, String table) throws Exception {
        try (java.sql.Connection connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + db.getAbsolutePath());
                java.sql.PreparedStatement statement = connection
                        .prepareStatement("SELECT name FROM sqlite_master WHERE type='table' AND name=?")) {
            statement.setString(1, table);
            try (java.sql.ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }
}
