package net.citizensnpcs.api.npc;

import org.bukkit.plugin.Plugin;

/**
 * Exclusive claim on an NPC behavior channel. Close the lease to restore Citizens' built-in traits.
 */
public interface NPCBehaviorLease extends AutoCloseable {
    /**
     * @return the channel this lease controls
     */
    NPCBehaviorChannel getChannel();

    /**
     * @return the NPC this lease applies to
     */
    NPC getNPC();

    /**
     * @return the plugin that acquired the lease
     */
    Plugin getOwner();

    /**
     * @return whether this lease is still the active claim for its channel
     */
    boolean isActive();

    /**
     * Releases the lease if it is still active.
     */
    @Override
    void close();
}
