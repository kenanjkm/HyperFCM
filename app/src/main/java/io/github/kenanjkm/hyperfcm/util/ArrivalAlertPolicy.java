package io.github.kenanjkm.hyperfcm.util;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Decides whether system_server may alert as soon as a notification arrives instead of waiting for
 * SystemUI. The user's sound and vibration switches live in SystemUI, which sends them with every
 * request, so the last answer per channel is remembered. A channel without an answer alerts at once:
 * for an allowed app an unset switch counts as on, and waiting would lose the first sound after every
 * restart. If the answer then says off, the caller stops the effect. Not thread-safe: callers hold
 * NotificationManagerService's lock.
 */
public final class ArrivalAlertPolicy {
    static final int MAX_CHANNELS = 500;
    static final int ALL_EFFECTS = AlwaysAlertPolicy.bits(true, true, true);
    /** NotificationManager.IMPORTANCE_DEFAULT: the lowest importance that makes a sound. */
    private static final int IMPORTANCE_DEFAULT = 3;

    private final Map<String, Integer> effects = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
            return size() > MAX_CHANNELS;
        }
    };

    public void learn(String pkg, String channel, int bits) {
        effects.put(pkg + "|" + channel, bits);
    }

    /**
     * The effects to use right away, or 0 to leave the notification to SystemUI: the channel's sound
     * is off, it is a quiet channel, or the alert would loop like a call.
     */
    public int bits(String pkg, String channel, int importance, int notificationFlags) {
        if (importance < IMPORTANCE_DEFAULT || AlertUpdateGuard.isLooping(notificationFlags)) return 0;
        Integer bits = effects.get(pkg + "|" + channel);
        if (bits == null) return ALL_EFFECTS;
        return (bits & AlwaysAlertPolicy.BIT_SOUND) != 0 ? bits : 0;
    }

    /** Whether SystemUI's answer leaves out an effect that may already have started. */
    public static boolean unwanted(int requested, int effect) {
        return (requested & effect) == 0;
    }
}
