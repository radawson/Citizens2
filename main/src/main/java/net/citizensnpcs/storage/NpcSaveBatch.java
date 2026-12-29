package net.citizensnpcs.storage;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.bukkit.entity.Entity;

import net.citizensnpcs.api.npc.NPC;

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
        ConcurrentHashMap<Integer, Boolean> stored = new ConcurrentHashMap<>();
        Runnable writeOnce = () -> {
            if (written.compareAndSet(false, true)) {
                write.run();
            }
        };
        Consumer<NPC> storeOnce = npc -> {
            if (stored.putIfAbsent(npc.getId(), Boolean.TRUE) != null)
                return;
            store.accept(npc);
            if (pending.decrementAndGet() == 0) {
                writeOnce.run();
            }
        };
        if (snapshot.isEmpty()) {
            writeOnce.run();
            return;
        }
        for (NPC npc : snapshot) {
            Entity entity = npc.getEntity();
            if (entity == null || scheduler.isOnOwnerThread(entity)) {
                storeOnce.accept(npc);
                continue;
            }
            if (!scheduler.runEntityTask(entity, () -> storeOnce.accept(npc))) {
                storeOnce.accept(npc);
            }
        }
        if (!written.get()) {
            scheduler.runLater(() -> {
                for (NPC npc : snapshot) {
                    storeOnce.accept(npc);
                }
            }, fallbackTicks);
        }
    }
}
