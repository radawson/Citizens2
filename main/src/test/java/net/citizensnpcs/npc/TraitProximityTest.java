package net.citizensnpcs.npc;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TraitProximityTest {
    @Test
    public void nearbyPlayersKeepFullTickRate() {
        assertTrue(TraitProximity.shouldRunIdleWork(7, 3, true, false, 10));
    }

    @Test
    public void navigationAndLeasesBypassIdleThrottle() {
        assertTrue(TraitProximity.shouldRunIdleWork(7, 3, false, true, 10));
    }

    @Test
    public void distantIdleTraitsAreStaggered() {
        int interval = 10;
        int npcId = 4;
        boolean ran = false;
        boolean skipped = false;
        for (int tick = 0; tick < interval; tick++) {
            if (TraitProximity.shouldRunIdleWork(npcId, tick, false, false, interval)) {
                ran = true;
            } else {
                skipped = true;
            }
        }
        assertTrue(ran);
        assertTrue(skipped);
        assertFalse(TraitProximity.shouldRunIdleWork(npcId, 1, false, false, interval)
                && TraitProximity.shouldRunIdleWork(npcId, 2, false, false, interval));
    }
}
