package io.github.kenanjkm.hyperfcm.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ArrivalAlertPolicyTest {
    private static final int SOUND = AlwaysAlertPolicy.BIT_SOUND;
    private static final int VIBRATE = AlwaysAlertPolicy.BIT_VIBRATE;

    /** WhatsApp, 2026-12-16: the first message after a restart was silent because its channel was not known yet. */
    @Test
    public void unknownChannelAlertsAtOnce() {
        assertEquals(ArrivalAlertPolicy.ALL_EFFECTS, new ArrivalAlertPolicy().bits("chat", "groups", 3, 0));
        assertEquals(0, new ArrivalAlertPolicy().bits("chat", "groups", 2, 0));
        assertEquals(0, new ArrivalAlertPolicy().bits("chat", "groups", 4, AlertUpdateGuard.FLAG_INSISTENT));
    }

    @Test
    public void effectsTheUserSwitchedOffAreStopped() {
        assertTrue(ArrivalAlertPolicy.unwanted(VIBRATE, SOUND));
        assertFalse(ArrivalAlertPolicy.unwanted(SOUND | VIBRATE, SOUND));
        assertTrue(ArrivalAlertPolicy.unwanted(SOUND, VIBRATE));
    }

    @Test
    public void knownChannelAlertsWithTheLearnedEffects() {
        ArrivalAlertPolicy policy = new ArrivalAlertPolicy();
        policy.learn("chat", "groups", SOUND | VIBRATE);
        assertEquals(SOUND | VIBRATE, policy.bits("chat", "groups", 3, 0));
        policy.learn("mail", "groups", 0);
        assertEquals(0, policy.bits("mail", "groups", 3, 0));
    }

    @Test
    public void switchingTheSoundOffIsFollowed() {
        ArrivalAlertPolicy policy = new ArrivalAlertPolicy();
        policy.learn("chat", "groups", SOUND);
        policy.learn("chat", "groups", VIBRATE);
        assertEquals(0, policy.bits("chat", "groups", 3, 0));
    }

    @Test
    public void quietChannelsAndRingingNotificationsAreLeftAlone() {
        ArrivalAlertPolicy policy = new ArrivalAlertPolicy();
        policy.learn("chat", "groups", SOUND);
        assertEquals(0, policy.bits("chat", "groups", 2, 0));
        assertEquals(0, policy.bits("chat", "groups", 4, AlertUpdateGuard.FLAG_INSISTENT));
    }

    @Test
    public void memoryIsBounded() {
        ArrivalAlertPolicy policy = new ArrivalAlertPolicy();
        policy.learn("chat", "first", 0);
        for (int i = 0; i < ArrivalAlertPolicy.MAX_CHANNELS; i++) policy.learn("chat", "c" + i, SOUND);
        assertEquals(ArrivalAlertPolicy.ALL_EFFECTS, policy.bits("chat", "first", 3, 0));
        assertEquals(SOUND, policy.bits("chat", "c0", 3, 0));
    }
}
