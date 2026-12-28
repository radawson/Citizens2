package net.citizensnpcs.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import net.citizensnpcs.api.util.DataKey;

public class AtomicYamlStorageTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void saveAndLoadRoundTrip() throws Exception {
        File file = folder.newFile("saves.yml");
        AtomicYamlStorage storage = new AtomicYamlStorage(file, "Citizens NPC Storage");
        storage.getKey("").setString("npc.1.name", "Guard");
        storage.getKey("").setInt("last-created-npc-id", 1);
        storage.save();

        AtomicYamlStorage loaded = new AtomicYamlStorage(file, "Citizens NPC Storage");
        assertTrue(loaded.load());
        assertEquals("Guard", loaded.getKey("").getString("npc.1.name"));
        assertEquals(1, loaded.getKey("").getInt("last-created-npc-id"));
        String contents = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        assertTrue(contents.contains("Citizens NPC Storage") || contents.contains("Guard"));
        assertFalse(new File(folder.getRoot(), "saves.yml.tmp").exists());
    }

    @Test
    public void overlappingSavesLeaveReadableFile() throws Exception {
        File file = folder.newFile("saves.yml");
        AtomicYamlStorage storage = new AtomicYamlStorage(file, "Citizens NPC Storage");
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            final int index = i;
            futures.add(pool.submit(() -> {
                try {
                    start.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                storage.getKey("").setInt("counter", index);
                storage.saveAsync();
            }));
        }
        start.countDown();
        for (Future<?> future : futures) {
            future.get(10, TimeUnit.SECONDS);
        }
        AtomicYamlStorage.awaitPendingWrites();
        pool.shutdownNow();

        AtomicYamlStorage loaded = new AtomicYamlStorage(file, "Citizens NPC Storage");
        assertTrue(loaded.load());
        DataKey key = loaded.getKey("");
        assertTrue(key.keyExists("counter"));
        assertFalse(new File(folder.getRoot(), "saves.yml.tmp").exists());
    }

    @Test
    public void failedTempWriteDoesNotReplaceExistingFile() throws Exception {
        File file = folder.newFile("saves.yml");
        AtomicYamlStorage storage = new AtomicYamlStorage(file, "Citizens NPC Storage");
        storage.getKey("").setString("npc.1.name", "Original");
        storage.save();
        String original = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);

        File blocker = new File(folder.getRoot(), "saves.yml.tmp");
        assertTrue(blocker.mkdir());
        storage.getKey("").setString("npc.1.name", "Changed");
        storage.save();

        String after = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        assertEquals(original, after);
        AtomicYamlStorage loaded = new AtomicYamlStorage(file, "Citizens NPC Storage");
        assertTrue(loaded.load());
        assertEquals("Original", loaded.getKey("").getString("npc.1.name"));
    }
}
