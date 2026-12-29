package net.citizensnpcs.npc.ai;

import org.bukkit.Location;
import org.bukkit.World;

import net.citizensnpcs.Settings.Setting;

/**
 * Controls whether navigation may load chunks or keep destination chunks loaded.
 * Idle navigation such as wander should stay inside already-loaded chunks unless
 * {@link Setting#PATHFINDER_LOAD_CHUNKS} is enabled.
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
     * Minecraft pathfinding reads world blocks while searching and can load chunks along the route.
     */
    public static boolean mayUseMinecraftPathfinder() {
        return mayUseMinecraftPathfinder(mayLoadChunks());
    }

    static boolean mayUseMinecraftPathfinder(boolean loadChunks) {
        return loadChunks;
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
