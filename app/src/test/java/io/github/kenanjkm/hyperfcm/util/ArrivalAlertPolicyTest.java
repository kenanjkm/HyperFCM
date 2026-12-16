package io.github.kenanjkm.hyperfcm.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ArrivalAlertPolicyTest {
    private static final int SOUND = AlwaysAlertPolicy.BIT_SOUND;
    private static final int VIBRATE = AlwaysAlertPolicy.BIT_VIBRATE;

    private final ArrivalAlertPolicy policy = new ArrivalAlertPolicy();

    @Test
    public void withoutAnAnswerTheNotificationIsLeftToSystemUi() {
        assertEquals(0, policy.bits("chat", "groups", 3, 0));
        policy.shouldAsk("chat", "groups", 1_000);
        assertEquals(0, policy.bits("chat", "groups", 3, 0));
    }

    /** WhatsApp, 2026-12-16: already the first message after a restart has to sound. */
    @Test
    public void anAnswerBetweenEnqueueAndPostIsUsedForThatNotification() {
        assertTrue(policy.shouldAsk("chat", "groups", 1_000));
        policy.answer("chat", "groups", SOUND | VIBRATE);
        assertEquals(SOUND | VIBRATE, policy.bits("chat", "groups", 3, 0));
        assertEquals(0, policy.bits("chat", "other", 3, 0));
        assertEquals(0, policy.bits("mail", "groups", 3, 0));
    }

    @Test
    public void switchedOffSoundStaysWithSystemUi() {
        policy.answer("chat", "groups", SOUND);
        policy.answer("chat", "groups", VIBRATE);
        assertEquals(0, policy.bits("chat", "groups", 3, 0));
    }

    @Test
    public void aBurstAsksOnceAndALaterNotificationAsksAgain() {
        assertTrue(policy.shouldAsk("chat", "groups", 1_000));
        assertFalse(policy.shouldAsk("chat", "groups", 1_013));
        policy.answer("chat", "groups", SOUND);
        assertFalse(policy.shouldAsk("chat", "groups", 1_000 + ArrivalAlertPolicy.REFRESH_MS - 1));
        assertTrue(policy.shouldAsk("chat", "groups", 1_000 + ArrivalAlertPolicy.REFRESH_MS));
        assertEquals("the old answer holds until the new one arrives", SOUND, policy.bits("chat", "groups", 3, 0));
    }

    @Test
    public void aLostQuestionIsRepeatedSoon() {
        assertTrue(policy.shouldAsk("chat", "groups", 1_000));
        assertTrue(policy.shouldAsk("chat", "groups", 1_000 + ArrivalAlertPolicy.REFRESH_MS));
    }

    @Test
    public void quietRingingAndOngoingNotificationsAreLeftAlone() {
        policy.answer("chat", "groups", SOUND);
        assertEquals(0, policy.bits("chat", "groups", 2, 0));
        assertEquals(0, policy.bits("chat", "groups", 4, AlertUpdateGuard.FLAG_INSISTENT));
        assertEquals(0, policy.bits("chat", "groups", 4, ArrivalAlertPolicy.FLAG_ONGOING));
    }

    @Test
    public void memoryIsBounded() {
        policy.answer("chat", "first", SOUND);
        for (int i = 0; i < ArrivalAlertPolicy.MAX_CHANNELS; i++) policy.answer("chat", "c" + i, SOUND);
        assertEquals(0, policy.bits("chat", "first", 3, 0));
        assertEquals(SOUND, policy.bits("chat", "c0", 3, 0));
    }
}
