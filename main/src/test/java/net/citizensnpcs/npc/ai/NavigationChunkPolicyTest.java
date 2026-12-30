package net.citizensnpcs.npc.ai;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.Vector;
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
    public void defaultPolicyDoesNotUseAsyncPathfinder() {
        assertFalse(NavigationChunkPolicy.mayUseAsyncPathfinder(false));
    }

    @Test
    public void enablingLoadChunksRestoresAsyncPathfinder() {
        assertTrue(NavigationChunkPolicy.mayUseAsyncPathfinder(true));
    }

    @Test
    public void defaultPolicyUsesMinecraftPathfinderWhenRegionIsLoaded() {
        assertTrue(NavigationChunkPolicy.mayUseMinecraftPathfinder(false, true));
        assertFalse(NavigationChunkPolicy.shouldUseCitizensPathfinder(false, true, false, true));
    }

    @Test
    public void defaultPolicyFallsBackToCitizensWhenMinecraftRegionIsUnloaded() {
        assertFalse(NavigationChunkPolicy.mayUseMinecraftPathfinder(false, false));
        assertTrue(NavigationChunkPolicy.shouldUseCitizensPathfinder(false, true, false, false));
    }

    @Test
    public void enablingLoadChunksRestoresMinecraftPathfinderWithoutLoadedRegion() {
        assertTrue(NavigationChunkPolicy.mayUseMinecraftPathfinder(true, false));
        assertFalse(NavigationChunkPolicy.shouldUseCitizensPathfinder(false, true, true, false));
    }

    @Test
    public void citizensPathfinderAndNonLivingEntitiesSkipMinecraft() {
        assertTrue(NavigationChunkPolicy.shouldUseCitizensPathfinder(true, true, false, true));
        assertTrue(NavigationChunkPolicy.shouldUseCitizensPathfinder(false, false, false, true));
    }

    @Test
    public void minecraftRegionRequiresStartDestinationAndChunksBetween() {
        assertTrue(NavigationChunkPolicy.isMinecraftRegionAvailable(true, true, true));
        assertFalse(NavigationChunkPolicy.isMinecraftRegionAvailable(false, true, true));
        assertFalse(NavigationChunkPolicy.isMinecraftRegionAvailable(true, false, true));
        assertFalse(NavigationChunkPolicy.isMinecraftRegionAvailable(true, true, false));
    }

    @Test
    public void chunkSpanIncludesChunkBorders() {
        World world = mock(World.class);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        assertTrue(NavigationChunkPolicy.areChunksLoadedBetween(world, 15, 0, 16, 0));

        when(world.isChunkLoaded(1, 0)).thenReturn(false);
        assertFalse(NavigationChunkPolicy.areChunksLoadedBetween(world, 15, 0, 16, 0));
    }

    @Test
    public void chunkSpanHandlesNegativeCoordinates() {
        World world = mock(World.class);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        assertTrue(NavigationChunkPolicy.areChunksLoadedBetween(world, -1, -1, -16, -16));

        when(world.isChunkLoaded(-1, -1)).thenReturn(false);
        assertFalse(NavigationChunkPolicy.areChunksLoadedBetween(world, -1, -1, -16, -16));
    }

    @Test
    public void minecraftRegionAvailableUsesLoadedStartDestinationAndSpan() {
        World world = mock(World.class);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        Location from = new Location(world, 8, 64, 8);
        Location to = new Location(world, 24, 64, 8);
        assertTrue(NavigationChunkPolicy.isMinecraftRegionAvailable(from, to));

        when(world.isChunkLoaded(1, 0)).thenReturn(false);
        assertFalse(NavigationChunkPolicy.isMinecraftRegionAvailable(from, to));
    }

    @Test
    public void pathMustStayInsideLoadedChunks() {
        World world = mock(World.class);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        assertTrue(NavigationChunkPolicy.isPathInLoadedChunks(world,
                Arrays.asList(new Vector(0, 64, 0), new Vector(16, 64, 0))));

        when(world.isChunkLoaded(1, 0)).thenReturn(false);
        assertFalse(NavigationChunkPolicy.isPathInLoadedChunks(world,
                Arrays.asList(new Vector(0, 64, 0), new Vector(16, 64, 0))));
        assertTrue(NavigationChunkPolicy.isPathInLoadedChunks(world, Collections.emptyList()));
    }
}
