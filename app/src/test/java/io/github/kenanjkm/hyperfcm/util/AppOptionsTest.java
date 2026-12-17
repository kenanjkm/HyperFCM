package io.github.kenanjkm.hyperfcm.util;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class AppOptionsTest {
    private static final String LOCK = ConfigSchema.KEY_SHOW_ON_LOCK_SCREEN;
    private static final String ALERT = ConfigSchema.KEY_ALWAYS_ALERT;

    private static JSONObject config(String... entries) throws Exception {
        return new JSONObject().put("allowList", new JSONArray())
                .put(ConfigSchema.KEY_APP_OPTIONS, new JSONArray(Arrays.asList(entries)));
    }

    @Test public void appWithoutAChoiceFollowsTheGlobalSwitch() {
        Map<String, Object> values = new HashMap<>();
        assertFalse(new ConfigSnapshot(values).appOption(LOCK, "a"));
        values.put(LOCK, true);
        assertTrue(new ConfigSnapshot(values).appOption(LOCK, "a"));
    }

    @Test public void ownChoiceWinsOverTheGlobalSwitch() {
        Map<String, Object> values = new HashMap<>();
        values.put(LOCK, true);
        values.put(ConfigSchema.KEY_APP_OPTIONS,
                AppOptions.with(AppOptions.with(Collections.emptySet(), LOCK, "a", false), ALERT, "a", true));
        ConfigSnapshot snapshot = new ConfigSnapshot(values);
        assertFalse(snapshot.appOption(LOCK, "a"));
        assertTrue(snapshot.appOption(ALERT, "a"));
        assertTrue(snapshot.appOption(LOCK, "b"));
        assertFalse(snapshot.appOption(ALERT, "b"));
    }

    @Test public void changingAChoiceReplacesTheOldEntry() {
        Set<String> on = AppOptions.with(Collections.emptySet(), LOCK, "a", true);
        Set<String> off = AppOptions.with(on, LOCK, "a", false);
        assertEquals(1, off.size());
        assertEquals(Boolean.FALSE, AppOptions.choice(off, LOCK, "a"));
        assertNull(AppOptions.choice(off, LOCK, "ab"));
        assertNull(AppOptions.choice(off, ALERT, "a"));
    }

    @Test public void editsMergeWithConcurrentChanges() throws Exception {
        String aOff = "-" + LOCK + ":a", aOn = "+" + LOCK + ":a", b = "+" + LOCK + ":b";
        JSONObject merged = ConfigEdits.merge(config(aOff, b), config(aOff), config(aOn));
        assertEquals(Set.of(aOn, b), ConfigCodec.fromJson(merged).appOptions);
    }

    @Test public void storedChoicesTakePartInTheRemoteComparison() {
        Map<String, Object> values = new HashMap<>();
        values.put("init", true); values.put("revision", 1L);
        values.put("allowList", Set.of()); values.put("installEvents", Set.of());
        for (String key : ConfigSchema.OPTIONS) values.put(key, ConfigSchema.defaultValue(key));
        ConfigSnapshot snapshot = new ConfigSnapshot(values);
        assertTrue(snapshot.matchesPreferences(values));
        values.put(ConfigSchema.KEY_APP_OPTIONS, Set.of("+" + LOCK + ":a"));
        assertFalse(snapshot.matchesPreferences(values));
    }
}
