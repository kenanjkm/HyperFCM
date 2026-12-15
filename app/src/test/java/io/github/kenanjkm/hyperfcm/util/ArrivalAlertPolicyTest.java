package io.github.kenanjkm.hyperfcm.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ArrivalAlertPolicyTest {
    private static final int SOUND = AlwaysAlertPolicy.BIT_SOUND;
    private static final int VIBRATE = AlwaysAlertPolicy.BIT_VIBRATE;

    @Test
    public void unknownChannelIsLeftToSystemUi() {
        assertEquals(0, new ArrivalAlertPolicy().bits("chat", "groups", 3, 0));
    }

    @Test
    public void knownChannelAlertsWithTheLearnedEffects() {
        ArrivalAlertPolicy policy = new ArrivalAlertPolicy();
        policy.learn("chat", "groups", SOUND | VIBRATE);
        assertEquals(SOUND | VIBRATE, policy.bits("chat", "groups", 3, 0));
        assertEquals(0, policy.bits("chat", "other", 3, 0));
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
        policy.learn("chat", "first", SOUND);
        for (int i = 0; i < ArrivalAlertPolicy.MAX_CHANNELS; i++) policy.learn("chat", "c" + i, SOUND);
        assertEquals(0, policy.bits("chat", "first", 3, 0));
        assertEquals(SOUND, policy.bits("chat", "c0", 3, 0));
    }
}
