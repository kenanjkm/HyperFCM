package io.github.kenanjkm.hyperfcm.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LongVibrationPolicyTest {
    private static final int FLAG_INSISTENT = 4;

    @Test
    public void everyNotificationThatSoundsVibrates() {
        assertTrue(LongVibrationPolicy.applies(3, 0, true, false));
        assertTrue(LongVibrationPolicy.applies(4, 0, true, true));
    }

    @Test
    public void aVibrateOnlyNotificationIsLengthened() {
        assertTrue(LongVibrationPolicy.applies(3, 0, false, true));
    }

    @Test
    public void quietNotificationsStayQuiet() {
        assertFalse(LongVibrationPolicy.applies(2, 0, true, true));
        // A download's progress: important enough, but without sound or vibration.
        assertFalse(LongVibrationPolicy.applies(3, 0, false, false));
    }

    @Test
    public void loopingAlertsKeepTheirOwnPattern() {
        assertFalse(LongVibrationPolicy.applies(4, FLAG_INSISTENT, true, true));
    }

    @Test
    public void deniedOnlyInSilentModeOrWhenTheUserTurnedBothOff() {
        assertTrue(LongVibrationPolicy.denied(0, true, true));
        assertTrue(LongVibrationPolicy.denied(2, false, false));
        assertFalse(LongVibrationPolicy.denied(2, true, false));
        assertFalse(LongVibrationPolicy.denied(2, false, true));
        assertFalse(LongVibrationPolicy.denied(1, true, false));
    }

    @Test
    public void patternSurvivesTheSystemsCutAfterFourSteps() {
        long[] pattern = LongVibrationPolicy.pattern();
        assertEquals(4, pattern.length);
        assertTrue(pattern[1] >= 1_000 && pattern[3] >= 1_000);
    }
}
