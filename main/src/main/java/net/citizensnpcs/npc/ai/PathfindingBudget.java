package net.citizensnpcs.npc.ai;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

import net.citizensnpcs.Settings.Setting;

/**
 * Shared per-tick pathfinding budget. Citizens A* searches continue across ticks through {@code AStarMachine} state, and
 * this scheduler grants each queued search a fair slice so simultaneous repaths cannot consume unbounded main-thread
 * time.
 */
public final class PathfindingBudget {
    public interface Job {
        boolean isCancelled();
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
        allocations.remove(job);
        queue.remove(job);
    }

    public synchronized int grantIterations(Job job, int requested) {
        if (job == null || job.isCancelled() || requested == 0)
            return 0;
        ensureTick();
        if (requested < 0) {
            requested = sliceLimit.getAsInt();
            if (requested <= 0) {
                requested = remainingIterations;
            }
        }
        Integer allocated = allocations.remove(job);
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
        if (remainingAsyncSlots <= 0)
            return false;
        remainingAsyncSlots--;
        asyncInFlight++;
        return true;
    }

    public synchronized boolean tryAcquireRepath() {
        ensureTick();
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
            if (remainingIterations <= 0) {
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
        return System.nanoTime() / 50_000_000L;
    }
}
