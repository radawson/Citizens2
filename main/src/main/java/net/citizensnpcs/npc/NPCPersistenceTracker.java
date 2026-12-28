package net.citizensnpcs.npc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import net.citizensnpcs.api.event.NPCAddTraitEvent;
import net.citizensnpcs.api.event.NPCDeathEvent;
import net.citizensnpcs.api.event.NPCDespawnEvent;
import net.citizensnpcs.api.event.NPCRemoveEvent;
import net.citizensnpcs.api.event.NPCRemoveTraitEvent;
import net.citizensnpcs.api.event.NPCRenameEvent;
import net.citizensnpcs.api.event.NPCSpawnEvent;
import net.citizensnpcs.api.event.NPCTeleportEvent;
import net.citizensnpcs.api.npc.NPC;

/**
 * Tracks NPCs whose persisted state has changed since the last successful store.
 */
public class NPCPersistenceTracker implements Listener {
    private static volatile NPCPersistenceTracker INSTANCE;

    private final Map<UUID, Boolean> dirty = new ConcurrentHashMap<>();
    private final Map<UUID, LocationSnapshot> lastLocations = new ConcurrentHashMap<>();
    private volatile boolean forceAll = true;

    public NPCPersistenceTracker() {
        INSTANCE = this;
    }

    public static NPCPersistenceTracker get() {
        return INSTANCE;
    }

    public static void markDirty(NPC npc) {
        NPCPersistenceTracker tracker = INSTANCE;
        if (tracker != null) {
            tracker.mark(npc);
        }
    }

    public void mark(NPC npc) {
        if (npc == null)
            return;
        dirty.put(npc.getUniqueId(), Boolean.TRUE);
    }

    public void markClean(NPC npc) {
        if (npc == null)
            return;
        dirty.remove(npc.getUniqueId());
        snapshotLocation(npc);
    }

    public void forget(NPC npc) {
        if (npc == null)
            return;
        dirty.remove(npc.getUniqueId());
        lastLocations.remove(npc.getUniqueId());
    }

    public boolean shouldStore(NPC npc) {
        if (forceAll || npc == null)
            return true;
        if (dirty.containsKey(npc.getUniqueId()))
            return true;
        return locationChanged(npc);
    }

    public void setForceAll(boolean forceAll) {
        this.forceAll = forceAll;
    }

    public boolean isForceAll() {
        return forceAll;
    }

    public void snapshotLocation(NPC npc) {
        if (npc == null)
            return;
        Location location = safeLocation(npc);
        if (location == null) {
            lastLocations.remove(npc.getUniqueId());
            return;
        }
        lastLocations.put(npc.getUniqueId(), LocationSnapshot.from(location));
    }

    private boolean locationChanged(NPC npc) {
        Location location = safeLocation(npc);
        LocationSnapshot previous = lastLocations.get(npc.getUniqueId());
        if (location == null)
            return previous != null;
        if (previous == null)
            return true;
        return !previous.matches(location);
    }

    private static Location safeLocation(NPC npc) {
        try {
            return npc.getStoredLocation();
        } catch (Throwable t) {
            return null;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(NPCSpawnEvent event) {
        mark(event.getNPC());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDespawn(NPCDespawnEvent event) {
        mark(event.getNPC());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRename(NPCRenameEvent event) {
        mark(event.getNPC());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAddTrait(NPCAddTraitEvent event) {
        mark(event.getNPC());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRemoveTrait(NPCRemoveTraitEvent event) {
        mark(event.getNPC());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(NPCTeleportEvent event) {
        mark(event.getNPC());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(NPCDeathEvent event) {
        mark(event.getNPC());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRemove(NPCRemoveEvent event) {
        forget(event.getNPC());
    }

    static final class LocationSnapshot {
        final String world;
        final double x;
        final double y;
        final double z;
        final float yaw;
        final float pitch;

        private LocationSnapshot(String world, double x, double y, double z, float yaw, float pitch) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
        }

        static LocationSnapshot from(Location location) {
            String world = location.getWorld() == null ? null : location.getWorld().getName();
            return new LocationSnapshot(world, location.getX(), location.getY(), location.getZ(), location.getYaw(),
                    location.getPitch());
        }

        boolean matches(Location location) {
            String currentWorld = location.getWorld() == null ? null : location.getWorld().getName();
            if (world == null ? currentWorld != null : !world.equals(currentWorld))
                return false;
            return Double.doubleToLongBits(x) == Double.doubleToLongBits(location.getX())
                    && Double.doubleToLongBits(y) == Double.doubleToLongBits(location.getY())
                    && Double.doubleToLongBits(z) == Double.doubleToLongBits(location.getZ())
                    && Float.floatToIntBits(yaw) == Float.floatToIntBits(location.getYaw())
                    && Float.floatToIntBits(pitch) == Float.floatToIntBits(location.getPitch());
        }
    }
}
