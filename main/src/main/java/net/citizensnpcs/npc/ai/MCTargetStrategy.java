package net.citizensnpcs.npc.ai;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import net.citizensnpcs.api.ai.AttackStrategy;
import net.citizensnpcs.api.ai.EntityTarget;
import net.citizensnpcs.api.ai.NavigatorParameters;
import net.citizensnpcs.api.ai.PathStrategy;
import net.citizensnpcs.api.ai.PathfinderType;
import net.citizensnpcs.api.ai.TargetType;
import net.citizensnpcs.api.ai.event.CancelReason;
import net.citizensnpcs.api.astar.pathfinder.MinecraftBlockExaminer;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.util.BoundingBox;
import net.citizensnpcs.util.NMS;

public class MCTargetStrategy implements PathStrategy, EntityTarget {
    private final boolean aggressive;
    private final TargetNavigator astarNavigator;
    private int attackDelay;
    private CancelReason cancelReason;
    private final Entity handle;
    private final TargetNavigator nmsNavigator;
    private final NPC npc;
    private final NavigatorParameters parameters;
    private boolean pathStarted;
    private final Entity target;
    private TargetNavigator targetNavigator;
    private int updateCounter = -1;

    public MCTargetStrategy(NPC npc, org.bukkit.entity.Entity target, boolean aggressive, NavigatorParameters params) {
        this.npc = npc;
        parameters = params;
        handle = npc.getEntity();
        this.target = target;
        TargetNavigator nms = NMS.getTargetNavigator(npc.getEntity(), target, params);
        this.nmsNavigator = nms;
        this.astarNavigator = new AStarTargeter();
        targetNavigator = selectNavigator();
        this.aggressive = aggressive;
    }

    private boolean canAttack() {
        BoundingBox handleBB = NMS.getBoundingBox(handle), targetBB = NMS.getBoundingBox(target);
        return attackDelay <= 0 && handleBB.maxY > targetBB.minY && handleBB.minY < targetBB.maxY
                && handle.getLocation().distance(target.getLocation()) <= parameters.attackRange()
                && ((LivingEntity) handle).hasLineOfSight(target);
    }

    @Override
    public void clearCancelReason() {
        cancelReason = null;
    }

    @Override
    public CancelReason getCancelReason() {
        return cancelReason;
    }

    @Override
    public Location getCurrentDestination() {
        return targetNavigator.getCurrentDestination();
    }

    @Override
    public Iterable<Vector> getPath() {
        return targetNavigator.getPath();
    }

    boolean hasStartedPath() {
        return pathStarted && !isComputingCitizensPath();
    }

    private boolean isComputingCitizensPath() {
        TargetNavigator navigator = targetNavigator;
        if (navigator instanceof StraightLineTargeter) {
            StraightLineTargeter straight = (StraightLineTargeter) navigator;
            if (straight.active != null)
                return false;
            navigator = straight.fallback;
        }
        return navigator instanceof AStarTargeter && navigator.getPath() == null;
    }

    @Override
    public Entity getTarget() {
        return target;
    }

    @Override
    public Location getTargetAsLocation() {
        return getTarget().getLocation();
    }

    @Override
    public TargetType getTargetType() {
        return TargetType.ENTITY;
    }

    @Override
    public boolean isAggressive() {
        return aggressive;
    }

    private TargetNavigator selectNavigator() {
        if (nmsNavigator != null && parameters.pathfinderType() == PathfinderType.MINECRAFT
                && target != null && target.isValid()
                && NavigationChunkPolicy.mayUseMinecraftPathfinder(npc.getStoredLocation(), target.getLocation())) {
            return nmsNavigator;
        }
        return astarNavigator;
    }

    @Override
    public void stop() {
        targetNavigator.stop();
        if (nmsNavigator != null && nmsNavigator != targetNavigator) {
            nmsNavigator.stop();
        }
        if (astarNavigator != targetNavigator) {
            astarNavigator.stop();
        }
    }

    @Override
    public String toString() {
        return "MCTargetStrategy [target=" + target + "]";
    }

    @Override
    public boolean update() {
        if (target == null || !target.isValid()) {
            cancelReason = CancelReason.TARGET_DIED;
            return true;
        }
        if (target.getWorld() != handle.getWorld()) {
            cancelReason = CancelReason.TARGET_MOVED_WORLD;
            return true;
        }
        if (cancelReason != null)
            return true;

        if (parameters.straightLineTargetingDistance() > 0 && !(targetNavigator instanceof StraightLineTargeter)) {
            targetNavigator = new StraightLineTargeter(targetNavigator);
        }
        if (!aggressive && parameters.withinMargin(handle.getLocation(), target.getLocation())) {
            stop();
            return false;
        } else if (updateCounter == -1 || updateCounter++ > parameters.updatePathRate()) {
            if (!PathfindingBudget.get().tryAcquireRepath()) {
                updateCounter = parameters.updatePathRate() + 1;
            } else {
                TargetNavigator next = selectNavigator();
                if (targetNavigator instanceof StraightLineTargeter) {
                    StraightLineTargeter straight = (StraightLineTargeter) targetNavigator;
                    if (straight.fallback != next) {
                        targetNavigator.stop();
                        targetNavigator = new StraightLineTargeter(next);
                    }
                } else if (next != targetNavigator) {
                    targetNavigator.stop();
                    targetNavigator = next;
                }
                targetNavigator.setPath();
                pathStarted = true;
                updateCounter = 0;
            }
        }
        if (pathStarted) {
            targetNavigator.update();
        }

        NMS.look(handle, target);
        if (aggressive && canAttack()) {
            AttackStrategy strategy = parameters.attackStrategy();
            if (strategy != null && !strategy.handle((LivingEntity) handle, (LivingEntity) getTarget())
                    && strategy != parameters.defaultAttackStrategy()) {
                parameters.defaultAttackStrategy().handle((LivingEntity) handle, (LivingEntity) getTarget());
            }
            attackDelay = parameters.attackDelayTicks();
        }
        attackDelay--;
        return false;
    }

    private class AStarTargeter implements TargetNavigator {
        private int failureTimes = 0;
        private PathStrategy strategy;

        @Override
        public Location getCurrentDestination() {
            if (strategy == null)
                return null;
            return strategy.getCurrentDestination();
        }

        @Override
        public Iterable<Vector> getPath() {
            return strategy == null ? null : strategy.getPath();
        }

        @Override
        public void setPath() {
            // TODO: should use fallback-style pathfinding
            setStrategy();
            strategy.update();
            CancelReason subReason = strategy.getCancelReason();
            if (subReason == CancelReason.STUCK) {
                if (failureTimes++ > 10) {
                    cancelReason = strategy.getCancelReason();
                }
            } else {
                failureTimes = 0;
                cancelReason = strategy.getCancelReason();
            }
        }

        private void setStrategy() {
            Location location = parameters.entityTargetLocationMapper().apply(target);
            if (location == null)
                throw new IllegalStateException("mapper should not return null");
            if (!npc.isFlyable() && NavigationChunkPolicy.mayNavigateTo(location)
                    && NavigationChunkPolicy.isChunkLoaded(location)) {
                Block block = location.getBlock();
                while (!MinecraftBlockExaminer.canStandOn(block.getRelative(BlockFace.DOWN))) {
                    block = block.getRelative(BlockFace.DOWN);
                    if (block.getY() <= 0) {
                        block = location.getBlock();
                        break;
                    }
                }
                location = block.getLocation();
            }
            if (strategy != null) {
                strategy.stop();
            }
            strategy = npc.isFlyable() ? new FlyingAStarNavigationStrategy(npc, location, parameters)
                    : new AStarNavigationStrategy(npc, location, parameters);
        }

        @Override
        public void stop() {
            if (strategy != null) {
                strategy.stop();
            }
        }

        @Override
        public void update() {
            strategy.update();
        }
    }

    private class StraightLineTargeter implements TargetNavigator {
        private PathStrategy active;
        private final TargetNavigator fallback;

        public StraightLineTargeter(TargetNavigator navigator) {
            fallback = navigator;
        }

        @Override
        public Location getCurrentDestination() {
            return active == null ? null : active.getCurrentDestination();
        }

        @Override
        public Iterable<Vector> getPath() {
            return active != null ? active.getPath() : fallback.getPath();
        }

        @Override
        public void setPath() {
            Location location = parameters.entityTargetLocationMapper().apply(target);
            if (location == null)
                throw new IllegalStateException("mapper should not return null");

            if (parameters.straightLineTargetingDistance() > 0
                    && npc.getStoredLocation().distance(location) <= parameters.straightLineTargetingDistance()) {
                active = new StraightLineNavigationStrategy(npc, target, parameters);
                return;
            }
            active = null;
            fallback.setPath();
        }

        @Override
        public void stop() {
            if (active != null) {
                active.stop();
            }
            fallback.stop();
        }

        @Override
        public void update() {
            if (active != null) {
                active.update();
            } else {
                fallback.update();
            }
        }
    }

    public static interface TargetNavigator {
        Location getCurrentDestination();

        Iterable<Vector> getPath();

        void setPath();

        void stop();

        void update();
    }
}
