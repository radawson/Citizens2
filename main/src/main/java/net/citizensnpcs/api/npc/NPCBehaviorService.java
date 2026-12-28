package net.citizensnpcs.api.npc;

import org.bukkit.plugin.Plugin;

/**
 * Coordinates exclusive movement and look control so conversations, waypoints, and {@code LookClose} do not override
 * each other. Registered with Bukkit's {@link org.bukkit.plugin.ServicesManager}.
 */
public interface NPCBehaviorService {
    /**
     * Attempts to acquire exclusive control of a channel.
     *
     * @param npc
     *            the NPC to control
     * @param channel
     *            the channel to lease
     * @param owner
     *            the plugin acquiring the lease
     * @return the lease, or {@code null} if another owner already holds the channel
     */
    NPCBehaviorLease acquire(NPC npc, NPCBehaviorChannel channel, Plugin owner);

    /**
     * @return whether any owner currently holds the given channel, or {@link NPCBehaviorChannel#SCENE} which covers
     *         both movement and look
     */
    boolean isHeld(NPC npc, NPCBehaviorChannel channel);

    /**
     * @return the active lease for the channel, or {@code null}
     */
    NPCBehaviorLease getLease(NPC npc, NPCBehaviorChannel channel);

    /**
     * Releases every lease owned by the given plugin.
     */
    void releaseAll(Plugin owner);

    /**
     * Releases every lease for the given NPC.
     */
    void releaseAll(NPC npc);
}
