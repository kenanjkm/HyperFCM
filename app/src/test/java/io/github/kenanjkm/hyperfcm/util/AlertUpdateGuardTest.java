package io.github.kenanjkm.hyperfcm.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AlertUpdateGuardTest {
    @Test
    public void loopingAlertsAlwaysStop() {
        assertTrue(AlertUpdateGuard.keepRunningAlert(true, false));
        assertFalse(AlertUpdateGuard.keepRunningAlert(true, true));
        assertFalse(AlertUpdateGuard.keepRunningAlert(false, false));
    }

    @Test
    public void insistentFlagMeansLooping() {
        assertTrue(AlertUpdateGuard.isLooping(AlertUpdateGuard.FLAG_INSISTENT));
        assertTrue(AlertUpdateGuard.isLooping(AlertUpdateGuard.FLAG_INSISTENT | 0x40));
        assertFalse(AlertUpdateGuard.isLooping(0x10 | 0x8));
    }
}
