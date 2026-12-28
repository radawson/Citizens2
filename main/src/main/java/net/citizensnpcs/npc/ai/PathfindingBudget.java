package net.citizensnpcs.npc.ai;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

import org.bukkit.Bukkit;
import org.bukkit.World;

import net.citizensnpcs.Settings.Setting;

/**
 * Shared per-tick pathfinding budget. Citizens A* searches continue across ticks through {@code AStarMachine} state, and
 * this scheduler grants each queued search a fair slice so simultaneous repaths cannot consume unbounded main-thread
 * time.
 */
public final class PathfindingBudget {
    public interface Job {
        boolean isCancelled();

        /**
         * @return whether this search should receive a slice of the current tick budget. Paused navigators stay queued
         *         without reserving iterations.
         */
        default boolean isActive() {
            return true;
        }
    }

    private static final PathfindingBudget INSTANCE = new PathfindingBudget(PathfindingBudget::defaultIterations,
            PathfindingBudget::defaultSlice, PathfindingBudget::defaultRepaths, PathfindingBudget::defaultAsyncSlots,
            PathfindingBudget::defaultTick);

    private final IntSupplier asyncSlotLimit;
    private final Map<Job, Integer> allocations = new IdentityHashMap<>();
    private int asyncInFlight;
    private final IntSupplier iterationLimit;
    private final Deque<Job> queue = new ArrayDeque<>();
    private int remainingAsyncSlots;
    private int remainingIterations;
    private int remainingRepaths;
    private final IntSupplier repathLimit;
    private final IntSupplier sliceLimit;
    private final LongSupplier tickClock;
    private long tickId = Long.MIN_VALUE;
    private int usedIterations;

    PathfindingBudget(IntSupplier iterationLimit, IntSupplier sliceLimit, IntSupplier repathLimit,
            IntSupplier asyncSlotLimit, LongSupplier tickClock) {
        this.iterationLimit = iterationLimit;
        this.sliceLimit = sliceLimit;
        this.repathLimit = repathLimit;
        this.asyncSlotLimit = asyncSlotLimit;
        this.tickClock = tickClock;
    }

    public static PathfindingBudget get() {
        return INSTANCE;
    }

    public synchronized void beginTick() {
        beginTick(tickClock.getAsLong());
    }

    synchronized void beginTick(long tick) {
        if (tick == tickId)
            return;
        tickId = tick;
        usedIterations = 0;
        allocations.clear();
        purgeCancelled();
        int limit = iterationLimit.getAsInt();
        remainingIterations = limit <= 0 ? Integer.MAX_VALUE : limit;
        int repaths = repathLimit.getAsInt();
        remainingRepaths = repaths <= 0 ? Integer.MAX_VALUE : repaths;
        int async = asyncSlotLimit.getAsInt();
        remainingAsyncSlots = async <= 0 ? Integer.MAX_VALUE : Math.max(0, async - asyncInFlight);
        allocateQueuedJobs();
    }

    public synchronized void cancel(Job job) {
        if (job == null)
            return;
        Integer allocated = allocations.remove(job);
        if (allocated != null) {
            remainingIterations += allocated;
        }
        queue.remove(job);
    }

    public synchronized int grantIterations(Job job, int requested) {
        if (job == null || job.isCancelled() || requested == 0)
            return 0;
        ensureTick();
        reclaimInactive();
        Integer allocated = allocations.remove(job);
        if (!job.isActive()) {
            if (allocated != null) {
                remainingIterations += allocated;
            }
            return 0;
        }
        if (requested < 0) {
            requested = sliceLimit.getAsInt();
            if (requested <= 0) {
                requested = remainingIterations;
            }
        }
        if (allocated != null) {
            int grant = Math.min(requested, allocated);
            usedIterations += grant;
            return grant;
        }
        enqueue(job);
        if (remainingIterations <= 0)
            return 0;
        int slice = sliceLimit.getAsInt();
        int grant = requested;
        if (slice > 0) {
            grant = Math.min(grant, slice);
        }
        grant = Math.min(grant, remainingIterations);
        remainingIterations -= grant;
        usedIterations += grant;
        return grant;
    }

    public synchronized boolean isQueued(Job job) {
        return queue.contains(job);
    }

    public synchronized void reclaimInactive() {
        Iterator<Map.Entry<Job, Integer>> iterator = allocations.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Job, Integer> entry = iterator.next();
            Job job = entry.getKey();
            if (job.isCancelled() || !job.isActive()) {
                remainingIterations += entry.getValue();
                iterator.remove();
            }
        }
    }

    public synchronized void register(Job job) {
        if (job == null || job.isCancelled())
            return;
        ensureTick();
        enqueue(job);
    }

    public synchronized void releaseAsyncSlot() {
        if (asyncInFlight > 0) {
            asyncInFlight--;
        }
    }

    public synchronized void reset() {
        queue.clear();
        allocations.clear();
        remainingIterations = 0;
        remainingRepaths = 0;
        remainingAsyncSlots = 0;
        asyncInFlight = 0;
        usedIterations = 0;
        tickId = Long.MIN_VALUE;
    }

    public synchronized boolean tryAcquireAsyncSlot() {
        ensureTick();
        reclaimInactive();
        if (remainingAsyncSlots <= 0)
            return false;
        remainingAsyncSlots--;
        asyncInFlight++;
        return true;
    }

    public synchronized boolean tryAcquireRepath() {
        ensureTick();
        reclaimInactive();
        if (remainingRepaths <= 0)
            return false;
        remainingRepaths--;
        return true;
    }

    public synchronized int usedIterations() {
        return usedIterations;
    }

    private void allocateQueuedJobs() {
        if (queue.isEmpty())
            return;
        int slice = sliceLimit.getAsInt();
        Deque<Job> unserved = new ArrayDeque<>();
        Deque<Job> served = new ArrayDeque<>();
        while (!queue.isEmpty()) {
            Job job = queue.removeFirst();
            if (job.isCancelled())
                continue;
            if (!job.isActive() || remainingIterations <= 0) {
                unserved.addLast(job);
                continue;
            }
            int grant = remainingIterations;
            if (slice > 0) {
                grant = Math.min(grant, slice);
            }
            allocations.put(job, grant);
            remainingIterations -= grant;
            served.addLast(job);
        }
        queue.addAll(unserved);
        queue.addAll(served);
    }

    private void enqueue(Job job) {
        if (!queue.contains(job)) {
            queue.addLast(job);
        }
    }

    private void ensureTick() {
        long tick = tickClock.getAsLong();
        if (tick != tickId) {
            beginTick(tick);
        }
    }

    private void purgeCancelled() {
        Iterator<Job> iterator = queue.iterator();
        while (iterator.hasNext()) {
            if (iterator.next().isCancelled()) {
                iterator.remove();
            }
        }
    }

    private static int defaultAsyncSlots() {
        return Setting.CITIZENS_PATHFINDER_GLOBAL_ASYNC_SEARCHES.asInt();
    }

    private static int defaultIterations() {
        return Setting.CITIZENS_PATHFINDER_GLOBAL_ASTAR_ITERATIONS_PER_TICK.asInt();
    }

    private static int defaultRepaths() {
        return Setting.PATHFINDER_GLOBAL_REPATHS_PER_TICK.asInt();
    }

    private static int defaultSlice() {
        return Setting.CITIZENS_PATHFINDER_ASTAR_ITERATIONS_PER_TICK.asInt();
    }

    private static long defaultTick() {
        Long paperTick = paperCurrentTick();
        if (paperTick != null) {
            return paperTick;
        }
        try {
            List<World> worlds = Bukkit.getWorlds();
            if (worlds != null && !worlds.isEmpty()) {
                return worlds.get(0).getGameTime();
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    private static Long paperCurrentTick() {
        if (!PAPER_TICK_RESOLVED) {
            synchronized (PathfindingBudget.class) {
                if (!PAPER_TICK_RESOLVED) {
                    try {
                        PAPER_TICK_METHOD = Bukkit.class.getMethod("getCurrentTick");
                    } catch (Throwable ignored) {
                        PAPER_TICK_METHOD = null;
                    }
                    PAPER_TICK_RESOLVED = true;
                }
            }
        }
        if (PAPER_TICK_METHOD == null)
            return null;
        try {
            Object value = PAPER_TICK_METHOD.invoke(null);
            return value instanceof Number ? ((Number) value).longValue() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static volatile Method PAPER_TICK_METHOD;
    private static volatile boolean PAPER_TICK_RESOLVED;
}
