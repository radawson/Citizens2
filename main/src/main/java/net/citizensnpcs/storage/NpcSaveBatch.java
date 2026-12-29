package net.citizensnpcs.storage;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.bukkit.entity.Entity;

import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.util.Messaging;

/**
 * Stores every NPC, then writes once. Disk/SQL writes never run with a partial in-memory snapshot: if an entity-thread
 * store is still pending, remaining NPCs are stored from cached state before the write.
 */
public final class NpcSaveBatch {
    public interface Scheduler {
        boolean isOnOwnerThread(Entity entity);

        /**
         * @return false if the entity task could not be scheduled
         */
        boolean runEntityTask(Entity entity, Runnable task);

        void runLater(Runnable task, long delayTicks);
    }

    private NpcSaveBatch() {
    }

    public static void storeThenWrite(Iterable<NPC> npcs, Scheduler scheduler, Consumer<NPC> store, Runnable write,
            long fallbackTicks) {
        List<NPC> snapshot = new ArrayList<>();
        for (NPC npc : npcs) {
            snapshot.add(npc);
        }
        AtomicInteger pending = new AtomicInteger(snapshot.size());
        AtomicBoolean written = new AtomicBoolean();
        ConcurrentHashMap<Integer, Boolean> succeeded = new ConcurrentHashMap<>();
        ConcurrentHashMap<Integer, Boolean> finished = new ConcurrentHashMap<>();
        Runnable writeOnce = () -> {
            if (written.compareAndSet(false, true)) {
                write.run();
            }
        };
        if (snapshot.isEmpty()) {
            writeOnce.run();
            return;
        }
        for (NPC npc : snapshot) {
            Entity entity = npc.getEntity();
            if (entity == null || scheduler.isOnOwnerThread(entity)) {
                attempt(npc, store, succeeded, finished, pending, writeOnce, false);
                continue;
            }
            if (!scheduler.runEntityTask(entity, () -> attempt(npc, store, succeeded, finished, pending, writeOnce, false))) {
                attempt(npc, store, succeeded, finished, pending, writeOnce, false);
            }
        }
        if (!written.get()) {
            scheduler.runLater(() -> {
                for (NPC npc : snapshot) {
                    attempt(npc, store, succeeded, finished, pending, writeOnce, true);
                }
            }, fallbackTicks);
        }
    }

    private static void attempt(NPC npc, Consumer<NPC> store, ConcurrentHashMap<Integer, Boolean> succeeded,
            ConcurrentHashMap<Integer, Boolean> finished, AtomicInteger pending, Runnable writeOnce, boolean lastChance) {
        int id = npc.getId();
        if (succeeded.containsKey(id) || finished.containsKey(id))
            return;
        try {
            store.accept(npc);
            succeeded.put(id, Boolean.TRUE);
        } catch (RuntimeException e) {
            Messaging.severe("Could not store NPC " + id + " before saving: " + e.getMessage());
            e.printStackTrace();
            if (!lastChance)
                return;
        }
        if (finished.putIfAbsent(id, Boolean.TRUE) == null && pending.decrementAndGet() == 0) {
            writeOnce.run();
        }
    }
}
