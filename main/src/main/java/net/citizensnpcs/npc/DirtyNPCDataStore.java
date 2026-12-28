package net.citizensnpcs.npc;

import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCDataStore;
import net.citizensnpcs.api.npc.NPCRegistry;

/**
 * {@link NPCDataStore} wrapper that records dirty state for each NPC. Every NPC is still stored on save because trait
 * and command mutations cannot be observed completely; skipping a clean-looking NPC would drop those edits.
 */
public class DirtyNPCDataStore implements NPCDataStore {
    private final NPCDataStore delegate;
    private final NPCPersistenceTracker tracker;

    public DirtyNPCDataStore(NPCDataStore delegate, NPCPersistenceTracker tracker) {
        this.delegate = delegate;
        this.tracker = tracker;
    }

    public NPCDataStore getDelegate() {
        return delegate;
    }

    public NPCPersistenceTracker getTracker() {
        return tracker;
    }

    @Override
    public void clearData(NPC npc) {
        tracker.forget(npc);
        delegate.clearData(npc);
    }

    @Override
    public void clearTraitData(Iterable<String> traitNames) {
        tracker.setForceAll(true);
        delegate.clearTraitData(traitNames);
    }

    @Override
    public int createUniqueNPCId(NPCRegistry registry) {
        return delegate.createUniqueNPCId(registry);
    }

    @Override
    public void loadInto(NPCRegistry registry) {
        delegate.loadInto(registry);
        tracker.setForceAll(true);
        for (NPC npc : registry) {
            tracker.mark(npc);
            tracker.snapshotLocation(npc);
        }
    }

    @Override
    public void reloadFromSource() {
        tracker.setForceAll(true);
        delegate.reloadFromSource();
    }

    @Override
    public void saveToDisk() {
        delegate.saveToDisk();
    }

    @Override
    public void saveToDiskImmediate() {
        delegate.saveToDiskImmediate();
    }

    @Override
    public void store(NPC npc) {
        delegate.store(npc);
        tracker.markClean(npc);
    }

    @Override
    public void storeAll(NPCRegistry registry) {
        for (NPC npc : registry) {
            store(npc);
        }
        if (tracker.isForceAll()) {
            tracker.setForceAll(false);
        }
    }

    /**
     * Stores every NPC regardless of dirty state. Used for shutdown and explicit save commands.
     */
    public void storeAllForced(NPCRegistry registry) {
        tracker.setForceAll(true);
        try {
            storeAll(registry);
        } finally {
            tracker.setForceAll(false);
        }
    }
}
