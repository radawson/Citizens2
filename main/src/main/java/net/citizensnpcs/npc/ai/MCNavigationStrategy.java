package net.citizensnpcs.npc.ai;

import java.util.List;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.util.Vector;

import com.google.common.collect.Lists;

import net.citizensnpcs.api.ai.AbstractPathStrategy;
import net.citizensnpcs.api.ai.NavigatorParameters;
import net.citizensnpcs.api.ai.PathStrategy;
import net.citizensnpcs.api.ai.TargetType;
import net.citizensnpcs.api.ai.event.CancelReason;
import net.citizensnpcs.api.astar.pathfinder.MinecraftBlockExaminer;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.util.NMS;

public class MCNavigationStrategy extends AbstractPathStrategy {
    private final Entity entity;
    private PathStrategy fallback;
    private final MCNavigator navigator;
    private final NPC npc;
    private final NavigatorParameters parameters;
    private boolean pathStarted;
    private final Location target;

    MCNavigationStrategy(NPC npc, Iterable<Vector> path, NavigatorParameters params) {
        super(TargetType.LOCATION);
        List<Vector> list = Lists.newArrayList(path);
        target = list.get(list.size() - 1).toLocation(npc.getStoredLocation().getWorld());
        parameters = params;
        this.npc = npc;
        entity = npc.getEntity();
        navigator = NMS.getTargetNavigator(npc.getEntity(), list, params);
    }

    MCNavigationStrategy(NPC npc, Location dest, NavigatorParameters params) {
        super(TargetType.LOCATION);
        if (NavigationChunkPolicy.mayNavigateTo(dest) && !MinecraftBlockExaminer.canStandIn(dest.getBlock())) {
            dest = MinecraftBlockExaminer.findValidLocationAbove(dest, 2);
        }
        target = dest;
        parameters = params;
        this.npc = npc;
        entity = npc.getEntity();
        navigator = NMS.getTargetNavigator(entity, target, params);
    }

    boolean hasStartedPath() {
        return fallback != null ? fallbackPathStarted() : pathStarted;
    }

    private boolean fallbackPathStarted() {
        if (fallback instanceof AStarNavigationStrategy) {
            return fallback.getPath() != null;
        }
        return true;
    }

    @Override
    public Location getCurrentDestination() {
        if (fallback != null)
            return fallback.getCurrentDestination();
        Location dest = NMS.getDestination(entity);
        return dest != null ? dest : target.clone();
    }

    @Override
    public Iterable<Vector> getPath() {
        return fallback != null ? fallback.getPath() : navigator.getPath();
    }

    @Override
    public Location getTargetAsLocation() {
        return target;
    }

    @Override
    public TargetType getTargetType() {
        return TargetType.LOCATION;
    }

    @Override
    public void stop() {
        if (fallback != null) {
            fallback.stop();
            fallback = null;
        }
        navigator.stop();
    }

    @Override
    public String toString() {
        return "MCNavigationStrategy [target=" + target + "]";
    }

    @Override
    public boolean update() {
        if (fallback != null) {
            boolean finished = fallback.update();
            if (fallback.getCancelReason() != null) {
                setCancelReason(fallback.getCancelReason());
            }
            return finished;
        }
        if (navigator.getCancelReason() != null) {
            setCancelReason(navigator.getCancelReason());
        }
        if (getCancelReason() != null)
            return true;
        if (!pathStarted) {
            if (!PathfindingBudget.get().tryAcquireRepath())
                return false;
            pathStarted = true;
        }
        boolean wasFinished = navigator.update();
        if (!NavigationChunkPolicy.mayLoadChunks() && shouldFallbackFromMinecraftPath()) {
            return startCitizensFallback();
        }
        if (parameters.withinMargin(entity.getLocation(), target)) {
            stop();
            return true;
        }
        if (navigator.getCancelReason() != null) {
            setCancelReason(navigator.getCancelReason());
            return true;
        }
        return wasFinished;
    }

    private boolean shouldFallbackFromMinecraftPath() {
        if (navigator.getPath() != null
                && !NavigationChunkPolicy.isPathInLoadedChunks(entity.getWorld(), navigator.getPath())) {
            return true;
        }
        Location currentDest = getCurrentDestination();
        return currentDest != null && !NavigationChunkPolicy.mayNavigateTo(currentDest);
    }

    private boolean startCitizensFallback() {
        navigator.stop();
        NMS.cancelMoveDestination(entity);
        fallback = new AStarNavigationStrategy(npc, target, parameters);
        boolean finished = fallback.update();
        if (fallback.getCancelReason() != null) {
            setCancelReason(fallback.getCancelReason());
        }
        return finished;
    }

    public static interface MCNavigator {
        CancelReason getCancelReason();

        Iterable<Vector> getPath();

        void stop();

        boolean update();
    }
}
