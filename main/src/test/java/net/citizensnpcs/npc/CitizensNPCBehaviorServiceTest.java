package net.citizensnpcs.npc;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.bukkit.plugin.Plugin;
import org.junit.Before;
import org.junit.Test;

import net.citizensnpcs.api.ai.Navigator;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCBehaviorChannel;
import net.citizensnpcs.api.npc.NPCBehaviorLease;

public class CitizensNPCBehaviorServiceTest {
    private CitizensNPCBehaviorService service;
    private Navigator navigator;
    private NPC npc;
    private Plugin owner;

    @Before
    public void setUp() {
        service = new CitizensNPCBehaviorService();
        navigator = mock(Navigator.class);
        npc = mock(NPC.class);
        owner = mock(Plugin.class);
        when(npc.getUniqueId()).thenReturn(UUID.randomUUID());
        when(npc.isSpawned()).thenReturn(true);
        when(npc.getNavigator()).thenReturn(navigator);
        when(navigator.isNavigating()).thenReturn(true);
        when(navigator.isPaused()).thenReturn(false);
    }

    @Test
    public void movementLeasePausesAndRestoresOwnedPause() {
        when(navigator.isPaused()).thenReturn(false, true);

        NPCBehaviorLease lease = service.acquire(npc, NPCBehaviorChannel.MOVEMENT, owner);
        assertNotNull(lease);
        verify(navigator).setPaused(true);

        lease.close();
        verify(navigator).setPaused(false);
        assertFalse(service.isHeld(npc, NPCBehaviorChannel.MOVEMENT));
    }

    @Test
    public void releasingLeaseLeavesUnrelatedPauseInPlace() {
        when(navigator.isPaused()).thenReturn(true);

        NPCBehaviorLease lease = service.acquire(npc, NPCBehaviorChannel.MOVEMENT, owner);
        assertNotNull(lease);
        verify(navigator, never()).setPaused(true);

        lease.close();
        verify(navigator, never()).setPaused(false);
    }

    @Test
    public void pluginDisableReleasesOwnedLeases() {
        NPCBehaviorLease lease = service.acquire(npc, NPCBehaviorChannel.LOOK, owner);
        assertNotNull(lease);
        assertTrue(service.isHeld(npc, NPCBehaviorChannel.LOOK));

        service.releaseAll(owner);

        assertFalse(lease.isActive());
        assertFalse(service.isHeld(npc, NPCBehaviorChannel.LOOK));
    }
}
