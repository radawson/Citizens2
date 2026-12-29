package net.citizensnpcs.trait.waypoint;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.metadata.FixedMetadataValue;

import com.google.common.collect.ForwardingList;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;

import ch.ethz.globis.phtree.PhTreeSolid;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.ai.goals.WanderGoal;
import net.citizensnpcs.api.astar.pathfinder.MinecraftBlockExaminer;
import net.citizensnpcs.api.command.CommandContext;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.npc.ai.NavigationChunkPolicy;
import net.citizensnpcs.api.persistence.Persist;
import net.citizensnpcs.api.util.DataKey;
import net.citizensnpcs.api.util.Messaging;
import net.citizensnpcs.api.util.SpigotUtil;
import net.citizensnpcs.util.Messages;
import net.citizensnpcs.util.Util;

/**
 * A wandering waypoint provider that wanders between either a box centered at the current location or inside a region
 * defined by a list of boxes.
 */
public class WanderWaypointProvider implements WaypointProvider {
    private WanderGoal currentGoal;
    @Persist
    private int delay = -1;
    private NPC npc;
    @Persist
    private boolean pathfind = true;
    private boolean paused;
    @Persist
    private final List<Location> regionCentres = new ArrayList<>();
    private PhTreeSolid<Boolean> tree = PhTreeSolid.create(3);
    @Persist
    private String worldguardRegion;
    private Object worldguardRegionCache;
    @Persist
    private int xrange = 25;
    @Persist
    private int yrange = 3;

    public void addRegionCentre(Location centre) {
        regionCentres.add(centre);
        recalculateTree();
    }

    public void addRegionCentres(Collection<Location> centre) {
        regionCentres.addAll(centre);
        recalculateTree();
    }

    @Override
    public WaypointEditor createEditor(CommandSender sender, CommandContext args) {
        return new WaypointEditor() {
            boolean editingRegions = false;
            EntityMarkers<Location> markers = new EntityMarkers<>();

            @Override
            public void begin() {
                Messaging.sendTr(sender, Messages.WANDER_WAYPOINTS_BEGIN, pathfind ? "<green>" : "<red>");
                setPaused(true);
            }

            @Override
            public void end() {
                Messaging.sendTr(sender, Messages.WANDER_WAYPOINTS_END);
                editingRegions = false;
                setPaused(false);
                markers.destroyMarkers();
            }

            private String formatLoc(Location location) {
                return String.format("[[%d]], [[%d]], [[%d]]", location.getBlockX(), location.getBlockY(),
                        location.getBlockZ());
            }

            @EventHandler(ignoreCancelled = true)
            public void onPlayerChat(AsyncPlayerChatEvent event) {
                if (!event.getPlayer().equals(sender))
                    return;
                String message = event.getMessage().toLowerCase();
                if (message.startsWith("xrange") || message.startsWith("yrange")) {
                    event.setCancelled(true);
                    int range = 0;
                    try {
                        range = Integer.parseInt(message.split(" ", 2)[1]);
                        if (range <= 0) {
                            range = 0;
                        }
                        if (message.startsWith("xrange")) {
                            setXYRange(range, yrange);
                        } else {
                            setXYRange(xrange, range);
                        }
                        recalculateTree();
                    } catch (NumberFormatException ex) {
                    }
                    CitizensAPI.getScheduler().runTask(
                            () -> Messaging.sendTr(sender, Messages.WANDER_WAYPOINTS_RANGE_SET, xrange, yrange));
                } else if (message.startsWith("regions")) {
                    event.setCancelled(true);
                    editingRegions = !editingRegions;
                    CitizensAPI.getScheduler().runTask(() -> {
                        if (editingRegions) {
                            for (Location regionCentre : regionCentres) {
                                CitizensAPI.getScheduler().runRegionTask(regionCentre, () -> {
                                    Entity entity = markers.createMarker(regionCentre, regionCentre);
                                    entity.setMetadata("wandermarker",
                                            new FixedMetadataValue(CitizensAPI.getPlugin(), regionCentre));
                                });
                            }
                            Messaging.sendTr(sender, Messages.WANDER_WAYPOINTS_REGION_EDITING_START);
                        } else {
                            markers.destroyMarkers();
                            Messaging.sendTr(sender, Messages.WANDER_WAYPOINTS_REGION_EDITING_STOP);
                        }
                    });
                } else if (message.startsWith("delay")) {
                    event.setCancelled(true);
                    setDelay(SpigotUtil.parseTicks(message.split(" ")[1]));
                    CitizensAPI.getScheduler()
                            .runTask(() -> Messaging.sendTr(sender, Messages.WANDER_WAYPOINTS_DELAY_SET, delay));
                } else if (message.startsWith("worldguardregion")) {
                    event.setCancelled(true);
                    CitizensAPI.getScheduler().runTask(() -> {
                        Object region = null;
                        String regionId = message.replace("worldguardregion", "").trim();
                        if (regionId.isEmpty()) {
                            setWorldGuardRegion(null);
                            Messaging.sendTr(sender, Messages.WANDER_WAYPOINTS_WORLDGUARD_REGION_SET, "");
                            return;
                        }
                        try {
                            RegionManager manager = WorldGuard.getInstance().getPlatform().getRegionContainer()
                                    .get(BukkitAdapter.adapt(npc.getStoredLocation().getWorld()));
                            region = manager.getRegion(regionId);
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                        if (region == null) {
                            Messaging.sendErrorTr(sender, Messages.WANDER_WAYPOINTS_WORLDGUARD_REGION_NOT_FOUND);
                            return;
                        }
                        setWorldGuardRegion(regionId);
                        Messaging.sendTr(sender, Messages.WANDER_WAYPOINTS_WORLDGUARD_REGION_SET, regionId);
                    });
                } else if (message.startsWith("pathfind")) {
                    event.setCancelled(true);
                    CitizensAPI.getScheduler().runTask(() -> {
                        pathfind = !pathfind;
                        if (currentGoal != null) {
                            currentGoal.setPathfind(pathfind);
                        }
                        begin();
                    });
                }
            }

            @EventHandler(ignoreCancelled = true)
            public void onPlayerInteract(PlayerInteractEvent event) {
                if (!event.getPlayer().equals(sender) || event.getAction() == Action.PHYSICAL || !npc.isSpawned()
                        || !editingRegions || event.getPlayer().getWorld() != npc.getEntity().getWorld()
                        || Util.isOffHand(event))
                    return;
                if (event.getAction() == Action.LEFT_CLICK_BLOCK || event.getAction() == Action.LEFT_CLICK_AIR) {
                    if (event.getClickedBlock() == null)
                        return;
                    event.setCancelled(true);
                    Location at = event.getClickedBlock().getLocation().add(0, 1, 0);
                    if (!regionCentres.contains(at)) {
                        regionCentres.add(at);
                        Entity entity = markers.createMarker(at, at);
                        entity.setMetadata("wandermarker", new FixedMetadataValue(CitizensAPI.getPlugin(), at));
                        Messaging.sendTr(sender, Messages.WANDER_WAYPOINTS_ADDED_REGION, formatLoc(at),
                                regionCentres.size());
                        recalculateTree();
                    }
                }
            }

            @EventHandler(ignoreCancelled = true)
            public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
                if (!sender.equals(event.getPlayer()) || !editingRegions || Util.isOffHand(event)
                        || !event.getRightClicked().hasMetadata("wandermarker"))
                    return;
                regionCentres.remove(event.getRightClicked().getMetadata("wandermarker").get(0).value());
                markers.removeMarker((Location) event.getRightClicked().getMetadata("wandermarker").get(0).value());
                Messaging.sendTr(sender, Messages.WANDER_WAYPOINTS_REMOVED_REGION,
                        formatLoc((Location) event.getRightClicked().getMetadata("wandermarker").get(0).value()),
                        regionCentres.size());
                recalculateTree();
            }

        };
    }

    public int getDelay() {
        return delay;
    }

    public List<Location> getRegionCentres() {
        return new RecalculateList();
    }

    public Object getWorldGuardRegion() {
        if (worldguardRegion == null)
            return null;

        if (worldguardRegionCache != null)
            return worldguardRegionCache;

        try {
            RegionManager manager = WorldGuard.getInstance().getPlatform().getRegionContainer()
                    .get(BukkitAdapter.adapt(npc.getStoredLocation().getWorld()));
            return worldguardRegionCache = manager.getRegion(worldguardRegion);
        } catch (Throwable t) {
            t.printStackTrace();
            return null;
        }
    }

    public int getXRange() {
        return xrange;
    }

    public int getYRange() {
        return yrange;
    }

    public boolean isPathfind() {
        return pathfind;
    }

    @Override
    public boolean isPaused() {
        return paused;
    }

    @Override
    public void load(DataKey key) {
        recalculateTree();
    }

    @Override
    public void onRemove() {
        worldguardRegionCache = null;
        if (currentGoal == null)
            return;
        currentGoal.pause();
        npc.getDefaultBehaviorController().removeBehavior(currentGoal);
        currentGoal = null;
    }

    @Override
    public void onSpawn(NPC npc) {
        this.npc = npc;
        if (currentGoal == null) {
            currentGoal = WanderGoal.builder(npc).xrange(xrange).yrange(yrange).pathfind(pathfind)
                    .tree(() -> regionCentres.isEmpty() ? null : tree).delay(delay)
                    .worldguardRegion(this::getWorldGuardRegion).destinationPicker(this::pickLoadedDestination).build();
            if (paused) {
                currentGoal.pause();
            }
        } else {
            npc.getDefaultBehaviorController().removeBehavior(currentGoal);
        }
        npc.getDefaultBehaviorController().addBehavior(currentGoal);
    }

    private Location pickLoadedDestination(NPC npc) {
        Location base = npc.getStoredLocation();
        if (base == null || base.getWorld() == null)
            return null;
        int xr = pathfind ? xrange : 1;
        int yr = pathfind ? yrange : 1;
        for (int i = 0; i < 10; i++) {
            int x = base.getBlockX() + RANDOM.nextInt(2 * xr + 1) - xr;
            int y = base.getBlockY() + RANDOM.nextInt(2 * yr + 1) - yr;
            int z = base.getBlockZ() + RANDOM.nextInt(2 * xr + 1) - xr;
            if (!NavigationChunkPolicy.mayWanderToChunk(base.getWorld().isChunkLoaded(x >> 4, z >> 4)))
                continue;
            Block block = base.getWorld().getBlockAt(x, y, z);
            if (!MinecraftBlockExaminer.canStandOn(block) || !isValidWanderBlock(npc, block))
                continue;
            return block.getLocation().add(0, 1, 0);
        }
        return null;
    }

    private boolean isValidWanderBlock(NPC npc, Block block) {
        if (npc.getNavigator().getDefaultParameters().avoidWater()
                && (MinecraftBlockExaminer.isLiquidOrWaterlogged(block.getRelative(BlockFace.UP))
                        || MinecraftBlockExaminer.isLiquidOrWaterlogged(block.getRelative(0, 2, 0))))
            return false;
        Object region = getWorldGuardRegion();
        if (region != null) {
            try {
                if (!((ProtectedRegion) region).contains(BukkitAdapter.asBlockVector(block.getLocation())))
                    return false;
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }
        if (!regionCentres.isEmpty()) {
            long[] pt = { block.getX(), block.getY(), block.getZ() };
            if (!tree.queryIntersect(pt, pt).hasNext())
                return false;
        }
        return true;
    }

    private void recalculateTree() {
        tree = PhTreeSolid.create(3);
        for (Location loc : regionCentres) {
            long[] lower = { loc.getBlockX() - xrange, loc.getBlockY() - yrange, loc.getBlockZ() - xrange };
            long[] upper = { loc.getBlockX() + xrange, loc.getBlockY() + yrange, loc.getBlockZ() + xrange };
            tree.put(lower, upper, true);
        }
    }

    public void removeRegionCentre(Location centre) {
        regionCentres.remove(centre);
        recalculateTree();
    }

    public void removeRegionCentres(Collection<Location> centre) {
        regionCentres.removeAll(centre);
        recalculateTree();
    }

    @Override
    public void save(DataKey key) {
    }

    public void setDelay(int delay) {
        this.delay = delay;
        if (currentGoal != null) {
            currentGoal.setDelay(delay);
        }
    }

    public void setPathfind(boolean pathfind) {
        this.pathfind = pathfind;
        if (currentGoal != null) {
            currentGoal.setPathfind(pathfind);
        }
    }

    @Override
    public void setPaused(boolean paused) {
        this.paused = paused;
        if (currentGoal != null) {
            if (paused) {
                currentGoal.pause();
            } else {
                currentGoal.unpause();
            }
        }
    }

    public void setWorldGuardRegion(String region) {
        worldguardRegion = region;
        worldguardRegionCache = null;
    }

    public void setXYRange(int xrange, int yrange) {
        this.xrange = xrange;
        this.yrange = yrange;
        if (currentGoal != null) {
            currentGoal.setXYRange(xrange, yrange);
        }
    }

    private static final Random RANDOM = new Random();

    private class RecalculateList extends ForwardingList<Location> {
        @Override
        public void add(int idx, Location loc) {
            super.add(idx, loc);
            recalculateTree();
        }

        @Override
        public boolean add(Location loc) {
            boolean val = super.add(loc);
            recalculateTree();
            return val;
        }

        @Override
        protected List<Location> delegate() {
            return regionCentres;
        }

        @Override
        public Location remove(int idx) {
            Location val = super.remove(idx);
            recalculateTree();
            return val;
        }

        @Override
        public Location set(int idx, Location idx2) {
            Location val = super.set(idx, idx2);
            recalculateTree();
            return val;
        }
    }
}