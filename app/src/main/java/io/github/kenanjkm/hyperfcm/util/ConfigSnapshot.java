package io.github.kenanjkm.hyperfcm.util;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** One immutable view of one RemotePreferences read; partial updates are never published. */
public final class ConfigSnapshot {
    public final long revision;
    public final Set<String> allowList;
    public final Set<String> installEvents;
    public final Set<String> protectedApps;
    public final Set<String> appOptions;
    public final Map<String, Boolean> options;

    public ConfigSnapshot(Map<String, ?> values) {
        Object stamp = values.get("revision");
        if (stamp != null && (!(stamp instanceof Number) || ((Number) stamp).longValue() < 0)) throw new IllegalArgumentException("Invalid revision");
        revision = stamp == null ? 0 : ((Number) stamp).longValue();
        allowList = readStringSet(values, "allowList");
        installEvents = readStringSet(values, ConfigSchema.KEY_INSTALL_EVENTS);
        protectedApps = readStringSet(values, ConfigSchema.KEY_PROTECTED_APPS);
        appOptions = readStringSet(values, ConfigSchema.KEY_APP_OPTIONS);
        Map<String, Boolean> flags = new HashMap<>();
        for (String key : ConfigSchema.OPTIONS) {
            Object value = values.get(key);
            if (value != null && !(value instanceof Boolean)) throw new IllegalArgumentException("Invalid " + key);
            flags.put(key, value == null ? ConfigSchema.defaultValue(key) : Boolean.TRUE.equals(value));
        }
        options = Collections.unmodifiableMap(flags);
    }

    /** A no-op write must also preserve initialization and finish schema migration. */
    public boolean matchesPreferences(Map<String, ?> values) {
        if (!Boolean.TRUE.equals(values.get("init"))
                || !Long.valueOf(revision).equals(values.get("revision"))
                || !allowList.equals(values.get("allowList"))
                || !installEvents.equals(values.get(ConfigSchema.KEY_INSTALL_EVENTS))) return false;
        // Older stores lack these keys; that is the same as an empty set.
        if (!matchesSet(protectedApps, values.get(ConfigSchema.KEY_PROTECTED_APPS))
                || !matchesSet(appOptions, values.get(ConfigSchema.KEY_APP_OPTIONS))) return false;
        for (String key : ConfigSchema.OPTIONS)
            if (!options.get(key).equals(values.get(key))) return false;
        return Collections.disjoint(values.keySet(), ConfigSchema.RETIRED_KEYS);
    }

    private static boolean matchesSet(Set<String> expected, Object stored) {
        return expected.equals(stored == null ? Collections.emptySet() : stored);
    }

    /** Value of a per-app option: the app's own choice, else the global switch. */
    /**
     * Whether no alert of the app may be lost: an allowed app follows its own choice; the long
     * vibration covers every other app too, since HyperOS drops their alerts the same way.
     */
    public boolean alwaysAlerts(String packageName) {
        return packageName != null && (allowList.contains(packageName)
                ? appOption(ConfigSchema.KEY_ALWAYS_ALERT, packageName)
                : Boolean.TRUE.equals(options.get(ConfigSchema.KEY_LONG_VIBRATION)));
    }

    public boolean appOption(String option, String packageName) {
        Boolean choice = AppOptions.choice(appOptions, option, packageName);
        return choice != null ? choice : Boolean.TRUE.equals(options.get(option));
    }

    private static Set<String> readStringSet(Map<String, ?> values, String key) {
        Set<String> strings = new LinkedHashSet<>();
        Object raw = values.get(key);
        if (raw != null) {
            if (!(raw instanceof Set<?>)) throw new IllegalArgumentException("Invalid " + key);
            for (Object name : (Set<?>) raw) {
                if (!(name instanceof String)) throw new IllegalArgumentException("Invalid string in " + key);
                strings.add((String) name);
            }
        }
        return Collections.unmodifiableSet(strings);
    }
}
