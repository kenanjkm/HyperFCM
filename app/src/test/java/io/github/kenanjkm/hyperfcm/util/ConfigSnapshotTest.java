package io.github.kenanjkm.hyperfcm.util;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class ConfigSnapshotTest {
    private static Map<String, Object> storedValues() {
        Map<String, Object> values = new HashMap<>();
        values.put("init", true);
        values.put("revision", 7L);
        values.put("allowList", Set.of("target"));
        values.put("installEvents", Set.of("installation"));
        for (String key : ConfigSchema.OPTIONS) values.put(key, ConfigSchema.defaultValue(key));
        return values;
    }

    @Test public void matchingRemoteValuesCanSkipWriting() {
        Map<String, Object> values = storedValues();
        ConfigSnapshot snapshot = new ConfigSnapshot(values);
        assertTrue(snapshot.matchesPreferences(values));
        values.put("unrelated", "preserve");
        assertTrue(snapshot.matchesPreferences(values));
    }

    @Test public void matchingRevisionStillRequiresAllConfigurationContent() {
        Map<String, Object> values = storedValues();
        ConfigSnapshot snapshot = new ConfigSnapshot(values);
        Map<String, Object> changed = new HashMap<>(values);
        changed.put("allowList", Set.of("other"));
        assertFalse(snapshot.matchesPreferences(changed));
        changed = new HashMap<>(values);
        changed.put("installEvents", Set.of("another installation"));
        assertFalse(snapshot.matchesPreferences(changed));
        for (String key : ConfigSchema.OPTIONS) {
            changed = new HashMap<>(values);
            changed.put(key, !snapshot.options.get(key));
            assertFalse(key, snapshot.matchesPreferences(changed));
        }
        changed = new HashMap<>(values);
        changed.put("revision", 8L);
        assertFalse(snapshot.matchesPreferences(changed));
    }

    @Test public void uninitializedAndPartialPreferencesMustBeWritten() {
        Map<String, Object> values = storedValues();
        ConfigSnapshot snapshot = new ConfigSnapshot(values);
        for (String key : values.keySet()) {
            Map<String, Object> partial = new HashMap<>(values);
            partial.remove(key);
            assertFalse(key, snapshot.matchesPreferences(partial));
        }
        values.put("init", false);
        assertFalse(snapshot.matchesPreferences(values));
    }

    @Test public void revisionIsPreservedAndInvalidValuesRejected() {
        assertEquals(0, new ConfigSnapshot(Collections.emptyMap()).revision);
        assertEquals(123, new ConfigSnapshot(Collections.singletonMap("revision", 123L)).revision);
        assertThrows(IllegalArgumentException.class, () -> new ConfigSnapshot(Collections.singletonMap("revision", -1L)));
        assertThrows(IllegalArgumentException.class, () -> new ConfigSnapshot(Collections.singletonMap("revision", "123")));
    }
    @Test public void optionsKeepDefaultsAndRespectOverrides() {
        ConfigSnapshot defaults = new ConfigSnapshot(Collections.emptyMap());
        assertTrue(defaults.options.get("autoAllowNewApps"));
        assertFalse(defaults.options.get("greezeGlobalPolicy"));
        Map<String, Object> values = new HashMap<>();
        values.put("autoAllowNewApps", false);
        values.put("greezeGlobalPolicy", true);
        ConfigSnapshot custom = new ConfigSnapshot(values);
        assertFalse(custom.options.get("autoAllowNewApps"));
        assertTrue(custom.options.get("greezeGlobalPolicy"));
        values.put("autoAllowNewApps", "true");
        assertThrows(IllegalArgumentException.class, () -> new ConfigSnapshot(values));
    }
    @Test public void missingOptionsUseSafeDefaults() {
        ConfigSnapshot snapshot = new ConfigSnapshot(Collections.emptyMap());
        assertTrue(snapshot.allowList.isEmpty());
        assertFalse(snapshot.options.get("disableAutoCleanNotification"));
        assertFalse(snapshot.options.get("xiaomiReplyBox"));
    }
    @Test public void snapshotDoesNotShareMutableState() {
        Set<String> packages = new HashSet<>(Collections.singleton("target"));
        Map<String, Object> values = new HashMap<>();
        values.put("allowList", packages); values.put("xiaomiReplyBox", true);
        ConfigSnapshot snapshot = new ConfigSnapshot(values);
        packages.clear(); values.put("xiaomiReplyBox", false);
        assertTrue(snapshot.allowList.contains("target"));
        assertTrue(snapshot.options.get("xiaomiReplyBox"));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.allowList.add("evil"));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.options.put("disableAutoCleanNotification", true));
    }
    @Test public void corruptConfigIsNotPublished() {
        assertThrows(IllegalArgumentException.class,
                () -> new ConfigSnapshot(Collections.singletonMap("allowList", "not a set")));
        assertThrows(IllegalArgumentException.class,
                () -> new ConfigSnapshot(Collections.singletonMap("xiaomiReplyBox", "true")));
    }

    @Test
    public void everyAppAlertsLikeStockAndroidExceptTheOnesTheUserExcluded() {
        java.util.Map<String, Object> values = new java.util.HashMap<>();
        values.put("allowList", java.util.Set.of("listed"));
        org.junit.Assert.assertFalse(new ConfigSnapshot(values).alwaysAlerts("listed"));
        values.put(ConfigSchema.KEY_ALWAYS_ALERT, true);
        values.put(ConfigSchema.KEY_APP_OPTIONS,
                AppOptions.with(java.util.Set.of(), ConfigSchema.KEY_ALWAYS_ALERT, "excluded", false));
        ConfigSnapshot on = new ConfigSnapshot(values);
        org.junit.Assert.assertTrue(on.alwaysAlerts("listed"));
        org.junit.Assert.assertTrue(on.alwaysAlerts("other"));
        org.junit.Assert.assertFalse(on.alwaysAlerts("excluded"));
        org.junit.Assert.assertFalse("posts for other apps", on.alwaysAlerts("com.xiaomi.xmsf"));
        org.junit.Assert.assertFalse(on.alwaysAlerts(null));
    }
}
