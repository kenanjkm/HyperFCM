package io.github.kenanjkm.hyperfcm.util;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Decides whether system_server may alert as soon as a notification arrives instead of waiting for
 * SystemUI. The user's sound and vibration switches live in SystemUI, so it is asked for a channel's
 * switches when a notification is enqueued; the system posts it 200 ms later, which leaves time for
 * the answer. Without one the notification is left to SystemUI.
 */
public final class ArrivalAlertPolicy {
    static final int MAX_CHANNELS = 500;
    /** A changed switch is noticed with the next notification after this time. */
    static final long REFRESH_MS = 30_000;
    /** An unanswered question is repeated after this time. */
    static final long RETRY_MS = 2_000;
    /** Notification.FLAG_ONGOING_EVENT: SystemUI may hide these, and then they must not sound. */
    static final int FLAG_ONGOING = 2;
    /** NotificationManager.IMPORTANCE_DEFAULT: the lowest importance that makes a sound. */
    private static final int IMPORTANCE_DEFAULT = 3;

    private static final class Channel {
        long askedAt;
        /** Null until SystemUI answered. */
        Integer bits;
    }

    private final Map<String, Channel> channels = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Channel> eldest) {
            return size() > MAX_CHANNELS;
        }
    };

    private Channel channel(String pkg, String id) {
        return channels.computeIfAbsent(pkg + "|" + id, key -> new Channel());
    }

    /** Whether the caller should ask SystemUI now; the question is then taken as asked. */
    public synchronized boolean shouldAsk(String pkg, String id, long now) {
        String key = pkg + "|" + id;
        Channel known = channels.get(key);
        if (known != null && now - known.askedAt < (known.bits == null ? RETRY_MS : REFRESH_MS)) return false;
        channel(pkg, id).askedAt = now;
        return true;
    }

    public synchronized void answer(String pkg, String id, int bits) {
        channel(pkg, id).bits = bits;
    }

    /**
     * The effects to use right away, or 0 to leave the notification to SystemUI: its switches are not
     * known, the sound is off, the channel is quiet, the notification is ongoing, or the alert would
     * loop like a call.
     */
    public synchronized int bits(String pkg, String id, int importance, int notificationFlags) {
        if (importance < IMPORTANCE_DEFAULT || AlertUpdateGuard.isLooping(notificationFlags)
                || (notificationFlags & FLAG_ONGOING) != 0) return 0;
        Channel known = channels.get(pkg + "|" + id);
        if (known == null || known.bits == null) return 0;
        return (known.bits & AlwaysAlertPolicy.BIT_SOUND) != 0 ? known.bits : 0;
    }
}
