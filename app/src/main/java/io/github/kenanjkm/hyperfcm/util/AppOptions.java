package io.github.kenanjkm.hyperfcm.util;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Per-app choices for options that also have a global default ({@link ConfigSchema#PER_APP_OPTIONS}).
 * One string set holds them all: "+option:package" is on, "-option:package" is off, and an app
 * without an entry follows the global switch. Stores written by older versions have no entries,
 * so every app keeps the behaviour it had.
 */
public final class AppOptions {
    private AppOptions() {}

    private static String entry(boolean on, String option, String packageName) {
        return (on ? "+" : "-") + option + ":" + packageName;
    }

    /** The app's own choice, or null when it follows the global switch. */
    public static Boolean choice(Set<String> entries, String option, String packageName) {
        if (entries.isEmpty() || packageName == null) return null;
        if (entries.contains(entry(false, option, packageName))) return false;
        return entries.contains(entry(true, option, packageName)) ? Boolean.TRUE : null;
    }

    /** A copy with the app's choice replaced; never holds both entries for one app. */
    public static Set<String> with(Set<String> entries, String option, String packageName, boolean on) {
        Set<String> result = new LinkedHashSet<>(entries);
        result.remove(entry(!on, option, packageName));
        result.add(entry(on, option, packageName));
        return result;
    }
}
