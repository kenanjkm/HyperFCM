package io.github.kenanjkm.hyperfcm.util;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Decides whether system_server may alert as soon as a notification arrives instead of waiting for
 * SystemUI. The user's sound and vibration switches live in SystemUI, which sends them with every
 * request, so the last answer per channel is remembered. Not thread-safe: callers hold
 * NotificationManagerService's lock.
 */
public final class ArrivalAlertPolicy {
    static final int MAX_CHANNELS = 500;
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
     * The effects to use right away, or 0 to leave the notification to SystemUI: the channel is not
     * known yet, its sound is off, it is a quiet channel, or the alert would loop like a call.
     */
    public int bits(String pkg, String channel, int importance, int notificationFlags) {
        if (importance < IMPORTANCE_DEFAULT || AlertUpdateGuard.isLooping(notificationFlags)) return 0;
        Integer bits = effects.get(pkg + "|" + channel);
        return bits != null && (bits & AlwaysAlertPolicy.BIT_SOUND) != 0 ? bits : 0;
    }
}
