package io.github.kenanjkm.hyperfcm.util;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Remembers the sound and vibration switches of HyperOS's notification settings for system_server.
 * They live in SystemUI, so it is asked for a channel's switches when a notification is enqueued; the
 * system posts it 200 ms later, which leaves time for the answer.
 */
public final class ArrivalAlertPolicy {
    static final int MAX_CHANNELS = 500;
    /** A burst asks once; a later notification asks again, so a changed switch is followed at once. */
    static final long REFRESH_MS = 1_000;
    /** Stock Android's rule while SystemUI has not answered: nothing is switched off. */
    static final int ALL = AlwaysAlertPolicy.bits(true, true, true);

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
        Channel known = channels.get(pkg + "|" + id);
        if (known != null && now - known.askedAt < REFRESH_MS) return false;
        channel(pkg, id).askedAt = now;
        return true;
    }

    public synchronized void answer(String pkg, String id, int bits) {
        channel(pkg, id).bits = bits;
    }

    /** The effects the user's switches allow. */
    public synchronized int bits(String pkg, String id) {
        Channel known = channels.get(pkg + "|" + id);
        return known == null || known.bits == null ? ALL : known.bits;
    }
}
