package net.citizensnpcs.npc;

import org.bukkit.Location;

import net.citizensnpcs.Settings.Setting;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.LocationLookup;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCBehaviorChannel;

/**
 * Shared player-proximity checks used to throttle idle trait work. Navigation, waypoints, and behavior leases still run
 * at full rate.
 */
public final class TraitProximity {
    private TraitProximity() {
    }

    public static boolean hasNearbyPlayers(NPC npc, double range) {
        if (npc == null || !npc.isSpawned())
            return false;
        Location location = npc.getStoredLocation();
        if (location == null || location.getWorld() == null)
            return false;
        try {
            LocationLookup lookup = CitizensAPI.getLocationLookup();
            if (lookup == null)
                return true;
            return lookup.getNearbyPlayers(location, range).iterator().hasNext();
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static boolean mustRunAtFullRate(NPC npc) {
        if (npc == null)
            return true;
        if (CitizensNPCBehaviorService.isChannelHeld(npc, NPCBehaviorChannel.MOVEMENT)
                || CitizensNPCBehaviorService.isChannelHeld(npc, NPCBehaviorChannel.LOOK)
                || CitizensNPCBehaviorService.isChannelHeld(npc, NPCBehaviorChannel.SCENE)) {
            return true;
        }
        return npc.getNavigator() != null && (npc.getNavigator().isNavigating() || npc.getNavigator().isPaused());
    }

    public static boolean shouldRunIdleWork(NPC npc, int tick, double range) {
        return shouldRunIdleWork(npc == null ? 0 : npc.getId(), tick, hasNearbyPlayers(npc, range), mustRunAtFullRate(npc),
                idleInterval());
    }

    public static boolean shouldRunIdleWork(int npcId, int tick, boolean nearbyPlayers, boolean mustRun,
            int idleInterval) {
        if (mustRun || nearbyPlayers)
            return true;
        if (idleInterval <= 1)
            return true;
        return Math.floorMod(npcId + tick, idleInterval) == 0;
    }

    public static double defaultRange() {
        double configured = Setting.TRAIT_PROXIMITY_RANGE.asDouble();
        return configured > 0 ? configured : 48;
    }

    public static int idleInterval() {
        int configured = Setting.TRAIT_IDLE_TICK_INTERVAL.asInt();
        return configured > 0 ? configured : 10;
    }
}
