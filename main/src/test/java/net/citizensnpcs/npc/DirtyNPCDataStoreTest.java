package net.citizensnpcs.npc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.World;
import org.junit.Before;
import org.junit.Test;

import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCDataStore;
import net.citizensnpcs.api.npc.NPCRegistry;

public class DirtyNPCDataStoreTest {
    private NPCDataStore delegate;
    private DirtyNPCDataStore store;
    private NPCPersistenceTracker tracker;

    @Before
    public void setUp() {
        delegate = mock(NPCDataStore.class);
        tracker = new NPCPersistenceTracker();
        tracker.setForceAll(false);
        store = new DirtyNPCDataStore(delegate, tracker);
    }

    @Test
    public void skipsCleanDespawnedNPC() {
        NPC npc = npc(false, location(1, 64, 1));
        tracker.markClean(npc);

        store.store(npc);

        verify(delegate, never()).store(npc);
    }

    @Test
    public void storesDirtyDespawnedNPC() {
        NPC npc = npc(false, location(1, 64, 1));
        tracker.markClean(npc);
        tracker.mark(npc);

        store.store(npc);

        verify(delegate, times(1)).store(npc);
        assertFalse(tracker.shouldStore(npc));
    }

    @Test
    public void alwaysStoresSpawnedNPC() {
        NPC npc = npc(true, location(4, 70, 8));
        tracker.markClean(npc);

        store.store(npc);

        verify(delegate, times(1)).store(npc);
    }

    @Test
    public void storeAllForcedWritesCleanNPCs() {
        NPC npc = npc(false, location(0, 64, 0));
        tracker.markClean(npc);
        NPCRegistry registry = registry(npc);

        store.storeAllForced(registry);

        verify(delegate, times(1)).store(npc);
    }

    @Test
    public void locationChangeMarksNPCDirty() {
        Location first = location(1, 64, 1);
        NPC npc = npc(false, first);
        tracker.markClean(npc);
        assertFalse(tracker.shouldStore(npc));

        Location moved = location(2, 64, 1);
        when(npc.getStoredLocation()).thenReturn(moved);
        assertTrue(tracker.shouldStore(npc));
    }

    @Test
    public void saveAndLoadDelegatesToWrappedStore() {
        NPCRegistry registry = mock(NPCRegistry.class);
        when(registry.iterator()).thenReturn(Collections.<NPC> emptyIterator());

        store.loadInto(registry);
        store.saveToDisk();
        store.saveToDiskImmediate();
        store.reloadFromSource();

        verify(delegate).loadInto(registry);
        verify(delegate).saveToDisk();
        verify(delegate).saveToDiskImmediate();
        verify(delegate).reloadFromSource();
        assertEquals(delegate, store.getDelegate());
    }

    private static NPC npc(boolean spawned, Location location) {
        NPC npc = mock(NPC.class);
        when(npc.getUniqueId()).thenReturn(UUID.randomUUID());
        when(npc.isSpawned()).thenReturn(spawned);
        when(npc.getStoredLocation()).thenReturn(location);
        return npc;
    }

    private static Location location(double x, double y, double z) {
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        return new Location(world, x, y, z, 0f, 0f);
    }

    private static NPCRegistry registry(NPC... npcs) {
        NPCRegistry registry = mock(NPCRegistry.class);
        Iterator<NPC> iterator = Arrays.asList(npcs).iterator();
        when(registry.iterator()).thenReturn(iterator);
        when(registry.spliterator()).thenCallRealMethod();
        return registry;
    }
}
