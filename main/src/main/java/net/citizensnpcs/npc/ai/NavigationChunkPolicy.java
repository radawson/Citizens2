package net.citizensnpcs.npc.ai;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.Vector;

import net.citizensnpcs.Settings.Setting;

/**
 * Controls whether navigation may load chunks or keep destination chunks loaded.
 * Idle navigation such as wander should stay inside already-loaded chunks unless
 * {@link Setting#PATHFINDER_LOAD_CHUNKS} is enabled.
 * <p>
 * Paper's Minecraft pathfinder reads chunks with {@code getChunkNow} and does not
 * load them. When chunk loading is disabled, Minecraft pathfinding is still used
 * if the start and destination chunks are already loaded. Citizens A* remains
 * the fallback when those chunks are unavailable, and it treats unloaded chunks
 * as blocked.
 */
public final class NavigationChunkPolicy {
    private NavigationChunkPolicy() {
    }

    public static boolean isChunkAvailable(World world, int chunkX, int chunkZ) {
        return isChunkAvailable(mayLoadChunks(), world != null && world.isChunkLoaded(chunkX, chunkZ));
    }

    static boolean isChunkAvailable(boolean loadChunks, boolean chunkLoaded) {
        return loadChunks || chunkLoaded;
    }

    public static boolean isChunkLoaded(Location location) {
        if (location == null)
            return false;
        World world = location.getWorld();
        if (world == null)
            return false;
        return world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4);
    }

    public static boolean isChunkLoaded(World world, Vector vector) {
        if (world == null || vector == null)
            return false;
        return world.isChunkLoaded(vector.getBlockX() >> 4, vector.getBlockZ() >> 4);
    }

    public static boolean mayLoadChunks() {
        return mayLoadChunks(Setting.PATHFINDER_LOAD_CHUNKS.asBoolean());
    }

    static boolean mayLoadChunks(boolean configured) {
        return configured;
    }

    /**
     * Async pathfinding snapshots chunks through {@code getChunkAt}/{@code getChunkAtAsync}, which loads them.
     */
    public static boolean mayUseAsyncPathfinder() {
        return mayUseAsyncPathfinder(mayLoadChunks());
    }

    static boolean mayUseAsyncPathfinder(boolean loadChunks) {
        return loadChunks;
    }

    /**
     * Minecraft pathfinding may run when chunk loading is enabled, or when the
     * start and destination chunks are already loaded.
     */
    public static boolean mayUseMinecraftPathfinder() {
        return mayUseMinecraftPathfinder(mayLoadChunks(), true);
    }

    public static boolean mayUseMinecraftPathfinder(Location from, Location to) {
        return mayUseMinecraftPathfinder(mayLoadChunks(), isMinecraftRegionAvailable(from, to));
    }

    static boolean mayUseMinecraftPathfinder(boolean loadChunks) {
        return mayUseMinecraftPathfinder(loadChunks, loadChunks);
    }

    static boolean mayUseMinecraftPathfinder(boolean loadChunks, boolean minecraftRegionAvailable) {
        return loadChunks || minecraftRegionAvailable;
    }

    public static boolean isMinecraftRegionAvailable(Location from, Location to) {
        if (from == null || to == null)
            return false;
        World world = from.getWorld();
        if (world == null || to.getWorld() == null || !world.equals(to.getWorld()))
            return false;
        return isMinecraftRegionAvailable(isChunkLoaded(from), isChunkLoaded(to),
                areChunksLoadedBetween(world, from.getBlockX(), from.getBlockZ(), to.getBlockX(), to.getBlockZ()));
    }

    static boolean isMinecraftRegionAvailable(boolean startChunkLoaded, boolean destinationChunkLoaded,
            boolean chunksBetweenLoaded) {
        return startChunkLoaded && destinationChunkLoaded && chunksBetweenLoaded;
    }

    public static boolean areChunksLoadedBetween(World world, int fromBlockX, int fromBlockZ, int toBlockX,
            int toBlockZ) {
        if (world == null)
            return false;
        int minChunkX = Math.min(fromBlockX, toBlockX) >> 4;
        int maxChunkX = Math.max(fromBlockX, toBlockX) >> 4;
        int minChunkZ = Math.min(fromBlockZ, toBlockZ) >> 4;
        int maxChunkZ = Math.max(fromBlockZ, toBlockZ) >> 4;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (!world.isChunkLoaded(chunkX, chunkZ))
                    return false;
            }
        }
        return true;
    }

    public static boolean isPathInLoadedChunks(World world, Iterable<Vector> path) {
        if (world == null || path == null)
            return false;
        for (Vector node : path) {
            if (!isChunkLoaded(world, node))
                return false;
        }
        return true;
    }

    static boolean shouldUseCitizensPathfinder(boolean citizensPathfinder, boolean livingEntity, boolean loadChunks,
            boolean minecraftRegionAvailable) {
        return citizensPathfinder || !livingEntity || !mayUseMinecraftPathfinder(loadChunks, minecraftRegionAvailable);
    }

    public static boolean mayNavigateTo(Location dest) {
        if (dest == null)
            return false;
        World world = dest.getWorld();
        if (world == null)
            return false;
        return mayNavigateTo(mayLoadChunks(), world.isChunkLoaded(dest.getBlockX() >> 4, dest.getBlockZ() >> 4));
    }

    static boolean mayNavigateTo(boolean loadChunks, boolean destinationChunkLoaded) {
        return loadChunks || destinationChunkLoaded;
    }

    public static boolean mayWanderToChunk(boolean chunkLoaded) {
        return chunkLoaded;
    }

    public static boolean shouldTicketDestination() {
        return shouldTicketDestination(mayLoadChunks());
    }

    static boolean shouldTicketDestination(boolean loadChunks) {
        return loadChunks;
    }
}
