package net.citizensnpcs.npc.ai;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import net.citizensnpcs.Settings.Setting;

public class NavigationChunkPolicyTest {
    @Test
    public void loadChunksConfigDefaultsToFalse() {
        assertFalse(Setting.PATHFINDER_LOAD_CHUNKS.asBoolean());
    }

    @Test
    public void defaultPolicyDoesNotLoadOrTicketUnloadedChunks() {
        assertFalse(NavigationChunkPolicy.mayLoadChunks(false));
        assertFalse(NavigationChunkPolicy.shouldTicketDestination(false));
        assertFalse(NavigationChunkPolicy.mayNavigateTo(false, false));
        assertFalse(NavigationChunkPolicy.isChunkAvailable(false, false));
    }

    @Test
    public void defaultPolicyAllowsNavigationInsideLoadedChunks() {
        assertTrue(NavigationChunkPolicy.mayNavigateTo(false, true));
        assertTrue(NavigationChunkPolicy.isChunkAvailable(false, true));
    }

    @Test
    public void enablingLoadChunksRestoresTicketAndUnloadedNavigation() {
        assertTrue(NavigationChunkPolicy.mayLoadChunks(true));
        assertTrue(NavigationChunkPolicy.shouldTicketDestination(true));
        assertTrue(NavigationChunkPolicy.mayNavigateTo(true, false));
        assertTrue(NavigationChunkPolicy.isChunkAvailable(true, false));
    }

    @Test
    public void wanderOnlyConsidersAlreadyLoadedChunks() {
        assertTrue(NavigationChunkPolicy.mayWanderToChunk(true));
        assertFalse(NavigationChunkPolicy.mayWanderToChunk(false));
    }

    @Test
    public void defaultPolicyDoesNotUseChunkLoadingPathfinders() {
        assertFalse(NavigationChunkPolicy.mayUseAsyncPathfinder(false));
        assertFalse(NavigationChunkPolicy.mayUseMinecraftPathfinder(false));
    }

    @Test
    public void enablingLoadChunksRestoresAsyncAndMinecraftPathfinders() {
        assertTrue(NavigationChunkPolicy.mayUseAsyncPathfinder(true));
        assertTrue(NavigationChunkPolicy.mayUseMinecraftPathfinder(true));
    }
}
