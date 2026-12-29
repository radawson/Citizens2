package net.citizensnpcs.npc.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.Before;
import org.junit.Test;

import net.citizensnpcs.api.astar.AStarGoal;
import net.citizensnpcs.api.astar.AStarMachine;
import net.citizensnpcs.api.astar.AStarMachine.AStarState;
import net.citizensnpcs.api.astar.AStarNode;
import net.citizensnpcs.api.astar.Plan;

public class PathfindingBudgetTest {
    private PathfindingBudget budget;
    private AtomicLong tick;

    @Before
    public void setUp() {
        tick = new AtomicLong(1);
        budget = new PathfindingBudget(() -> 10, () -> 4, () -> 2, () -> 1, tick::get);
        budget.beginTick();
    }

    @Test
    public void enforcesSharedIterationBudget() {
        TestJob a = new TestJob();
        TestJob b = new TestJob();
        TestJob c = new TestJob();
        budget.register(a);
        budget.register(b);
        budget.register(c);

        int granted = budget.grantIterations(a, 4) + budget.grantIterations(b, 4) + budget.grantIterations(c, 4);
        assertEquals(10, granted);
        assertEquals(10, budget.usedIterations());
        assertEquals(0, budget.grantIterations(c, 4));
    }

    @Test
    public void roundRobinsAcrossTicksSoNoJobStarves() {
        budget = new PathfindingBudget(() -> 4, () -> 4, () -> 8, () -> 1, tick::get);
        budget.beginTick();
        TestJob a = new TestJob();
        TestJob b = new TestJob();
        TestJob c = new TestJob();
        budget.register(a);
        budget.register(b);
        budget.register(c);

        Set<TestJob> served = new HashSet<>();
        for (int i = 0; i < 3; i++) {
            tick.incrementAndGet();
            budget.beginTick();
            int grantedA = budget.grantIterations(a, 4);
            int grantedB = budget.grantIterations(b, 4);
            int grantedC = budget.grantIterations(c, 4);
            assertEquals(4, grantedA + grantedB + grantedC);
            if (grantedA > 0)
                served.add(a);
            if (grantedB > 0)
                served.add(b);
            if (grantedC > 0)
                served.add(c);
        }
        assertEquals(3, served.size());
    }

    @Test
    public void cancellationRemovesJobFromLaterTicks() {
        TestJob a = new TestJob();
        TestJob b = new TestJob();
        budget.register(a);
        budget.register(b);
        a.cancelled.set(true);
        budget.cancel(a);

        tick.incrementAndGet();
        budget.beginTick();
        assertEquals(0, budget.grantIterations(a, 4));
        assertTrue(budget.grantIterations(b, 4) > 0);
        assertFalse(budget.isQueued(a));
    }

    @Test
    public void repathAndAsyncCapsAreEnforced() {
        assertTrue(budget.tryAcquireRepath());
        assertTrue(budget.tryAcquireRepath());
        assertFalse(budget.tryAcquireRepath());
        assertTrue(budget.tryAcquireAsyncSlot());
        assertFalse(budget.tryAcquireAsyncSlot());
        budget.releaseAsyncSlot();
        tick.incrementAndGet();
        budget.beginTick();
        assertTrue(budget.tryAcquireAsyncSlot());
    }

    @Test
    public void monotonicBeginTickResetsBudgetWithoutWallClock() {
        budget = new PathfindingBudget(() -> 4, () -> 4, () -> 8, () -> 1, null);
        budget.beginTick();
        assertEquals(1L, budget.currentTick());
        TestJob job = new TestJob();
        budget.register(job);
        assertEquals(4, budget.grantIterations(job, 4));
        assertEquals(4, budget.usedIterations());

        budget.beginTick();
        assertEquals(2L, budget.currentTick());
        assertEquals(0, budget.usedIterations());
        assertEquals(4, budget.grantIterations(job, 4));
        assertEquals(4, budget.usedIterations());
    }

    @Test
    public void pausedJobsDoNotReserveBudget() {
        budget = new PathfindingBudget(() -> 4, () -> 4, () -> 8, () -> 1, tick::get);
        budget.beginTick();
        TestJob paused = new TestJob();
        paused.active.set(false);
        TestJob active = new TestJob();
        budget.register(paused);
        budget.register(active);

        tick.incrementAndGet();
        budget.beginTick();
        assertEquals(0, budget.grantIterations(paused, 4));
        assertEquals(4, budget.grantIterations(active, 4));
        assertTrue(budget.isQueued(paused));
        assertEquals(4, budget.usedIterations());
    }

    @Test
    public void midTickPauseRefundsReservedSlice() {
        budget = new PathfindingBudget(() -> 4, () -> 4, () -> 8, () -> 1, tick::get);
        budget.beginTick();
        TestJob first = new TestJob();
        TestJob second = new TestJob();
        budget.register(first);
        budget.register(second);

        tick.incrementAndGet();
        budget.beginTick();
        first.active.set(false);
        budget.reclaimInactive();
        assertEquals(4, budget.grantIterations(second, 4));
        assertEquals(4, budget.usedIterations());
        assertTrue(budget.isQueued(first));
    }

    @Test
    public void sameTickIdDoesNotResetBudget() {
        TestJob job = new TestJob();
        budget.register(job);
        assertEquals(4, budget.grantIterations(job, 4));
        budget.beginTick();
        assertEquals(4, budget.usedIterations());
        assertEquals(4, budget.grantIterations(job, 4));
        assertEquals(8, budget.usedIterations());
    }

    @Test
    public void budgetedAStarContinuationCompletesPath() {
        AStarMachine<LineNode, LinePlan> machine = AStarMachine.createWithDefaultStorage();
        LineGoal goal = new LineGoal(6);
        AStarState<LineNode> state = machine.getStateFor(goal, new LineNode(null, 0));
        TestJob job = new TestJob();
        budget.register(job);

        LinePlan plan = null;
        int ticks = 0;
        while (plan == null && ticks < 20) {
            tick.incrementAndGet();
            budget.beginTick();
            int granted = budget.grantIterations(job, 2);
            if (granted > 0) {
                plan = machine.run(state, granted);
            }
            ticks++;
        }
        assertNotNull(plan);
        assertEquals(6, plan.steps);
        budget.cancel(job);
        assertFalse(budget.isQueued(job));
    }

    private static final class TestJob implements PathfindingBudget.Job {
        private final AtomicBoolean active = new AtomicBoolean(true);
        private final AtomicBoolean cancelled = new AtomicBoolean();

        @Override
        public boolean isActive() {
            return active.get();
        }

        @Override
        public boolean isCancelled() {
            return cancelled.get();
        }
    }

    private static final class LineGoal implements AStarGoal<LineNode> {
        private final int target;

        private LineGoal(int target) {
            this.target = target;
        }

        @Override
        public float g(LineNode from, LineNode to) {
            return 1;
        }

        @Override
        public float getInitialCost(LineNode node) {
            return 0;
        }

        @Override
        public float h(LineNode from) {
            return Math.abs(target - from.value);
        }

        @Override
        public boolean isFinished(LineNode node) {
            return node.value == target;
        }
    }

    private static final class LineNode extends AStarNode {
        private final int value;

        private LineNode(AStarNode parent, int value) {
            super(parent);
            this.value = value;
        }

        @Override
        public Plan buildPlan() {
            return new LinePlan(value);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof LineNode && ((LineNode) other).value == value;
        }

        @Override
        public Iterable<AStarNode> getNeighbours() {
            List<AStarNode> neighbours = new ArrayList<>();
            neighbours.add(new LineNode(this, value + 1));
            if (value > 0) {
                neighbours.add(new LineNode(this, value - 1));
            }
            return neighbours;
        }

        @Override
        public int hashCode() {
            return value;
        }
    }

    private static final class LinePlan implements Plan {
        private final int steps;

        private LinePlan(int steps) {
            this.steps = steps;
        }

        @Override
        public boolean isComplete() {
            return true;
        }

        @Override
        public void update(net.citizensnpcs.api.astar.Agent agent) {
        }
    }
}
