package io.github.kenanjkm.hyperfcm.util;

/** Which notifications get the long vibration, and when HyperOS may still refuse it. */
public final class LongVibrationPolicy {
    private LongVibrationPolicy() {}

    /** NotificationManager.IMPORTANCE_DEFAULT: the lowest importance that alerts. */
    private static final int IMPORTANCE_DEFAULT = 3;
    /** AudioManager.RINGER_MODE_SILENT. */
    private static final int RINGER_MODE_SILENT = 0;

    /** Wait, vibrate, pause, vibrate. HyperOS (adjustVibration) drops everything after four steps. */
    public static long[] pattern() {
        return new long[]{0, 1_200, 300, 1_200};
    }

    /** Anything that would sound or vibrate, except alerts that loop like a call. */
    public static boolean applies(int importance, int notificationFlags, boolean hasSound, boolean hasVibration) {
        return importance >= IMPORTANCE_DEFAULT && (hasSound || hasVibration)
                && !AlertUpdateGuard.isLooping(notificationFlags);
    }

    /**
     * Replaces HyperOS's own answer, which also refuses channels without vibration and an app's
     * repeated vibrations within 15 seconds. A notification whose sound and vibration the user both
     * turned off stays still.
     */
    public static boolean denied(int ringerMode, boolean soundAllowed, boolean vibrationAllowed) {
        return ringerMode == RINGER_MODE_SILENT || !(soundAllowed || vibrationAllowed);
    }
}
