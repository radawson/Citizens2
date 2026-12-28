package net.citizensnpcs.npc;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.Before;
import org.junit.Test;

import net.citizensnpcs.trait.FollowTrait;

public class TraitEventBridgeTest {
    private TraitEventBridge bridge;
    private FollowTrait protecting;
    private FollowTrait idle;
    private UUID targetId;

    @Before
    public void setUp() {
        bridge = new TraitEventBridge();
        targetId = UUID.randomUUID();
        protecting = mock(FollowTrait.class);
        idle = mock(FollowTrait.class);
        when(protecting.isProtecting()).thenReturn(true);
        when(protecting.getFollowingUUID()).thenReturn(targetId);
        when(idle.isProtecting()).thenReturn(false);
        when(idle.getFollowingUUID()).thenReturn(targetId);
        bridge.registerFollowTrait(protecting);
        bridge.registerFollowTrait(idle);
    }

    @Test
    public void indexesOnlyProtectingFollowTraits() {
        assertTrue(bridge.protectorsOf(targetId).contains(protecting));
        assertFalse(bridge.protectorsOf(targetId).contains(idle));
    }

    @Test
    public void unregisterRemovesSharedProtectionHandler() {
        bridge.unregisterFollowTrait(protecting);
        assertFalse(bridge.protectorsOf(targetId).contains(protecting));
    }

    @Test
    public void changingProtectFlagUpdatesSharedIndex() {
        when(protecting.isProtecting()).thenReturn(false);
        bridge.refreshFollowTrait(protecting);
        assertFalse(bridge.protectorsOf(targetId).contains(protecting));
        when(protecting.isProtecting()).thenReturn(true);
        bridge.refreshFollowTrait(protecting);
        assertTrue(bridge.protectorsOf(targetId).contains(protecting));
    }
}
