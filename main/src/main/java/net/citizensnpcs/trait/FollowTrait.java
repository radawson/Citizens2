package net.citizensnpcs.trait;

import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

import net.citizensnpcs.Settings.Setting;
import net.citizensnpcs.api.ai.flocking.Flocker;
import net.citizensnpcs.api.ai.flocking.RadiusNPCFlock;
import net.citizensnpcs.api.ai.flocking.SeparationBehavior;
import net.citizensnpcs.api.npc.NPCBehaviorChannel;
import net.citizensnpcs.api.persistence.Persist;
import net.citizensnpcs.api.trait.Trait;
import net.citizensnpcs.api.trait.TraitName;
import net.citizensnpcs.npc.CitizensNPCBehaviorService;
import net.citizensnpcs.npc.NPCPersistenceTracker;
import net.citizensnpcs.util.Util;

/**
 * Persists a {@link Player} to follow while spawned. Optionally allows protecting of the player as well.
 */
@TraitName("followtrait")
public class FollowTrait extends Trait {
    private Entity entity;
    private Flocker flock;
    @Persist
    private UUID followingUUID;
    @Persist
    private double margin = -1;
    @Persist
    private boolean protect;

    public FollowTrait() {
        super("followtrait");
    }

    private void cancelNavigationIfActive() {
        if (npc.getNavigator().isNavigating() && entity != null && npc.getNavigator().getEntityTarget() != null
                && entity == npc.getNavigator().getEntityTarget().getTarget()) {
            npc.getNavigator().cancelNavigation();
        }
    }

    /**
     * Sets the {@link Entity} to follow
     */
    public void follow(Entity follow) {
        cancelNavigationIfActive();
        followingUUID = follow == null ? null : follow.getUniqueId();
        entity = null;
        NPCPersistenceTracker.markDirty(npc);
        refreshProtectionIndex();
    }

    public Entity getFollowing() {
        return entity;
    }

    public UUID getFollowingUUID() {
        return followingUUID;
    }

    public double getFollowingMargin() {
        return margin;
    }

    /**
     * Returns whether the trait is actively following a {@link Entity}.
     */
    public boolean isActive() {
        return npc.isSpawned() && entity != null;
    }

    public boolean isEnabled() {
        return followingUUID != null;
    }

    public boolean isProtecting() {
        return protect;
    }

    @Override
    public void onDespawn() {
        flock = null;
        unregister();
    }

    @Override
    public void onRemove() {
        unregister();
    }

    /**
     * Protects the followed entity. Invoked from the shared trait event bridge.
     */
    public void handleProtectedDamage(Entity damaged, Entity damager) {
        if (CitizensNPCBehaviorService.isChannelHeld(npc, NPCBehaviorChannel.MOVEMENT))
            return;
        if (isActive() && protect && damaged.equals(entity) && damager != null) {
            npc.getNavigator().setTarget(damager, true);
        }
    }

    @Override
    public void onSpawn() {
        flock = new Flocker(npc, new RadiusNPCFlock(4, 4), new SeparationBehavior(1));
        register();
    }

    private void refreshProtectionIndex() {
        net.citizensnpcs.npc.TraitEventBridge bridge = net.citizensnpcs.npc.TraitEventBridge.get();
        if (bridge != null) {
            bridge.refreshFollowTrait(this);
        }
    }

    private void register() {
        net.citizensnpcs.npc.TraitEventBridge bridge = net.citizensnpcs.npc.TraitEventBridge.get();
        if (bridge != null) {
            bridge.registerFollowTrait(this);
        }
    }

    private void unregister() {
        net.citizensnpcs.npc.TraitEventBridge bridge = net.citizensnpcs.npc.TraitEventBridge.get();
        if (bridge != null) {
            bridge.unregisterFollowTrait(this);
        }
    }

    @Override
    public void run() {
        if (CitizensNPCBehaviorService.isChannelHeld(npc, NPCBehaviorChannel.MOVEMENT))
            return;
        if (entity == null || !entity.isValid()) {
            if (followingUUID == null)
                return;
            entity = Bukkit.getPlayer(followingUUID);
            if (entity == null) {
                entity = Util.getEntity(followingUUID);
            }
            if (entity == null)
                return;
        }
        if (!isActive())
            return;

        if (!npc.getEntity().getWorld().equals(entity.getWorld())) {
            if (Setting.FOLLOW_ACROSS_WORLDS.asBoolean()) {
                npc.teleport(entity.getLocation(), TeleportCause.PLUGIN);
            }
            return;
        }
        if (!npc.getNavigator().isNavigating()) {
            npc.getNavigator().setTarget(entity, false);
            if (margin > 0) {
                npc.getNavigator().getLocalParameters().distanceMargin(margin);
            }
        } else {
            flock.run();
        }
    }

    public void setFollowingMargin(double margin) {
        this.margin = margin;
        cancelNavigationIfActive();
        NPCPersistenceTracker.markDirty(npc);
    }

    /**
     * Sets whether to protect the followed Entity (similar to wolves in Minecraft, attack whoever attacks the entity).
     */
    public void setProtect(boolean protect) {
        this.protect = protect;
        cancelNavigationIfActive();
        NPCPersistenceTracker.markDirty(npc);
        refreshProtectionIndex();
    }
}
