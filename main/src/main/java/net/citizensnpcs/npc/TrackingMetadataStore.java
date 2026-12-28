package net.citizensnpcs.npc;

import net.citizensnpcs.api.npc.MetadataStore;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.util.DataKey;

/**
 * Marks an NPC dirty when persistent metadata is changed through {@link NPC#data()}.
 */
public class TrackingMetadataStore implements MetadataStore {
    private final MetadataStore delegate;
    private final NPC npc;

    public TrackingMetadataStore(MetadataStore delegate, NPC npc) {
        this.delegate = delegate;
        this.npc = npc;
    }

    @Override
    public MetadataStore clone() {
        return delegate.clone();
    }

    @Override
    public <T> T get(String key) {
        return delegate.get(key);
    }

    @Override
    public <T> T get(String key, T def) {
        return delegate.get(key, def);
    }

    @Override
    public boolean has(String key) {
        return delegate.has(key);
    }

    @Override
    public void loadFrom(DataKey key) {
        delegate.loadFrom(key);
    }

    @Override
    public void remove(String key) {
        delegate.remove(key);
        NPCPersistenceTracker.markDirty(npc);
    }

    @Override
    public void saveTo(DataKey key) {
        delegate.saveTo(key);
    }

    @Override
    public void set(String key, Object data) {
        delegate.set(key, data);
    }

    @Override
    public void setPersistent(String key, Object data) {
        delegate.setPersistent(key, data);
        NPCPersistenceTracker.markDirty(npc);
    }

    @Override
    public int size() {
        return delegate.size();
    }
}
