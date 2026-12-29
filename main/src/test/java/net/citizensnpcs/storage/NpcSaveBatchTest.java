package net.citizensnpcs.storage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.bukkit.entity.Entity;
import org.junit.Test;

import net.citizensnpcs.api.npc.NPC;

public class NpcSaveBatchTest {
    @Test
    public void writeWaitsUntilEveryNpcIsStored() {
        NPC first = npc(0, mock(Entity.class));
        NPC second = npc(1, mock(Entity.class));
        NPC third = npc(2, mock(Entity.class));
        List<Runnable> delayed = new ArrayList<>();
        List<Integer> stored = new ArrayList<>();
        AtomicInteger writes = new AtomicInteger();
        List<Integer> storedAtWrite = new ArrayList<>();

        NpcSaveBatch.storeThenWrite(Arrays.asList(first, second, third), new NpcSaveBatch.Scheduler() {
            @Override
            public boolean isOnOwnerThread(Entity entity) {
                return entity == first.getEntity();
            }

            @Override
            public boolean runEntityTask(Entity entity, Runnable task) {
                delayed.add(task);
                return true;
            }

            @Override
            public void runLater(Runnable task, long delayTicks) {
                delayed.add(task);
            }
        }, npc -> stored.add(npc.getId()), () -> {
            writes.incrementAndGet();
            storedAtWrite.addAll(stored);
        }, 20);

        assertEquals(1, stored.size());
        assertEquals(0, writes.get());

        delayed.get(0).run();
        assertEquals(0, writes.get());
        delayed.get(1).run();

        assertEquals(1, writes.get());
        assertEquals(Arrays.asList(0, 1, 2), storedAtWrite);
    }

    @Test
    public void fallbackStoresRemainingNpcsBeforeWriting() {
        NPC first = npc(0, mock(Entity.class));
        NPC second = npc(1, mock(Entity.class));
        List<Runnable> delayed = new ArrayList<>();
        List<Integer> stored = new ArrayList<>();
        AtomicInteger writes = new AtomicInteger();

        NpcSaveBatch.storeThenWrite(Arrays.asList(first, second), new NpcSaveBatch.Scheduler() {
            @Override
            public boolean isOnOwnerThread(Entity entity) {
                return false;
            }

            @Override
            public boolean runEntityTask(Entity entity, Runnable task) {
                return true;
            }

            @Override
            public void runLater(Runnable task, long delayTicks) {
                delayed.add(task);
            }
        }, npc -> stored.add(npc.getId()), writes::incrementAndGet, 20);

        assertTrue(stored.isEmpty());
        assertEquals(0, writes.get());
        delayed.get(0).run();
        assertEquals(Arrays.asList(0, 1), stored);
        assertEquals(1, writes.get());
    }

    @Test
    public void storeFailureDoesNotBlockTheWrite() {
        NPC first = npc(0, null);
        NPC second = npc(1, null);
        List<Runnable> delayed = new ArrayList<>();
        List<Integer> stored = new ArrayList<>();
        AtomicInteger writes = new AtomicInteger();
        AtomicInteger attempts = new AtomicInteger();

        NpcSaveBatch.storeThenWrite(Arrays.asList(first, second), new NpcSaveBatch.Scheduler() {
            @Override
            public boolean isOnOwnerThread(Entity entity) {
                return true;
            }

            @Override
            public boolean runEntityTask(Entity entity, Runnable task) {
                return true;
            }

            @Override
            public void runLater(Runnable task, long delayTicks) {
                delayed.add(task);
            }
        }, npc -> {
            if (npc.getId() == 0 && attempts.getAndIncrement() == 0) {
                throw new IllegalStateException("store failed");
            }
            stored.add(npc.getId());
        }, writes::incrementAndGet, 20);

        assertEquals(0, writes.get());
        delayed.get(0).run();
        assertEquals(Arrays.asList(1, 0), stored);
        assertEquals(1, writes.get());
    }

    private static NPC npc(int id, Entity entity) {
        NPC npc = mock(NPC.class);
        when(npc.getId()).thenReturn(id);
        when(npc.getEntity()).thenReturn(entity);
        return npc;
    }
}
