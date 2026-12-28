package net.citizensnpcs.npc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.WorldLoadEvent;

import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCAddTraitEvent;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCRegistry;
import net.citizensnpcs.api.trait.trait.PlayerFilter;
import net.citizensnpcs.trait.Anchors;
import net.citizensnpcs.trait.ClickRedirectTrait;
import net.citizensnpcs.trait.Controllable;
import net.citizensnpcs.trait.FollowTrait;
import net.citizensnpcs.util.Anchor;

/**
 * Shared Bukkit listeners for traits that previously registered one handler per NPC instance.
 */
public class TraitEventBridge implements Listener {
    private static volatile TraitEventBridge INSTANCE;
    private final Set<FollowTrait> followTraits = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Set<FollowTrait>> protectorsByTarget = new ConcurrentHashMap<>();

    public TraitEventBridge() {
        INSTANCE = this;
    }

    public static TraitEventBridge get() {
        return INSTANCE;
    }

    public void registerFollowTrait(FollowTrait trait) {
        if (trait != null) {
            followTraits.add(trait);
            refreshFollowTrait(trait);
        }
    }

    public void refreshFollowTrait(FollowTrait trait) {
        if (trait == null)
            return;
        unindexFollowTrait(trait);
        if (!trait.isProtecting() || trait.getFollowingUUID() == null)
            return;
        protectorsByTarget.computeIfAbsent(trait.getFollowingUUID(), ignored -> ConcurrentHashMap.newKeySet()).add(trait);
    }

    public void unregisterFollowTrait(FollowTrait trait) {
        followTraits.remove(trait);
        unindexFollowTrait(trait);
    }

    Set<FollowTrait> protectorsOf(UUID target) {
        Set<FollowTrait> indexed = protectorsByTarget.get(target);
        return indexed == null ? java.util.Collections.emptySet() : indexed;
    }

    private void unindexFollowTrait(FollowTrait trait) {
        for (Set<FollowTrait> indexed : protectorsByTarget.values()) {
            indexed.remove(trait);
        }
        protectorsByTarget.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        for (NPC npc : allNPCs()) {
            Anchors anchors = npc.getTraitNullable(Anchors.class);
            if (anchors == null)
                continue;
            for (Anchor anchor : anchors.getAnchors()) {
                if (!anchor.isLoaded()) {
                    anchor.load();
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Entity vehicle = player.getVehicle();
        if (vehicle == null)
            return;
        NPC npc = CitizensAPI.getNPCRegistry().getNPC(vehicle);
        if (npc == null) {
            for (NPCRegistry registry : CitizensAPI.getNPCRegistries()) {
                npc = registry.getNPC(vehicle);
                if (npc != null)
                    break;
            }
        }
        if (npc == null)
            return;
        Controllable controllable = npc.getTraitNullable(Controllable.class);
        if (controllable != null) {
            controllable.handleMountedInteract(event);
        }
    }

    @EventHandler
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (followTraits.isEmpty())
            return;
        Entity damaged = event.getEntity();
        Entity damager = event.getDamager();
        if (damager instanceof Projectile) {
            Projectile projectile = (Projectile) damager;
            if (projectile.getShooter() instanceof Entity) {
                damager = (Entity) projectile.getShooter();
            }
        }
        Set<FollowTrait> protectors = protectorsByTarget.get(damaged.getUniqueId());
        if (protectors == null || protectors.isEmpty())
            return;
        for (FollowTrait trait : protectors) {
            trait.handleProtectedDamage(damaged, damager);
        }
    }

    @EventHandler
    public void onTraitAdd(NPCAddTraitEvent event) {
        if (!(event.getTrait() instanceof PlayerFilter))
            return;
        NPC target = event.getNPC();
        PlayerFilter filter = (PlayerFilter) event.getTrait();
        for (NPC npc : allNPCs()) {
            ClickRedirectTrait redirect = npc.getTraitNullable(ClickRedirectTrait.class);
            if (redirect != null && target.equals(redirect.getRedirectToNPC())) {
                filter.addChildNPC(npc);
            }
        }
    }

    private static List<NPC> allNPCs() {
        List<NPC> npcs = new ArrayList<>();
        for (NPCRegistry registry : CitizensAPI.getNPCRegistries()) {
            if (registry == null)
                continue;
            for (NPC npc : registry) {
                npcs.add(npc);
            }
        }
        return npcs;
    }
}
