package io.github.kenanjkm.hyperfcm.xposed;

import android.app.Notification;
import android.os.Handler;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.kenanjkm.hyperfcm.libxposed.XC_MethodHook;
import io.github.kenanjkm.hyperfcm.libxposed.XposedBridge;
import io.github.kenanjkm.hyperfcm.libxposed.XposedHelpers;
import io.github.kenanjkm.hyperfcm.util.AlwaysAlertPolicy;
import io.github.kenanjkm.hyperfcm.util.ConfigSchema;
import io.github.kenanjkm.hyperfcm.util.MiuiSoundDefaults;

/**
 * Runs in HyperOS SystemUI. MiuiAlertManager#buzzBeepBlink picks the effects of a new notification
 * and sends them to system_server; for allowed apps the lock-screen and "unimportant" fold rules are
 * dropped (see {@link AlwaysAlertPolicy}). system_server still applies Do Not Disturb, the ringer
 * mode and every other mute rule. Called once per new notification on SystemUI's own path; nothing
 * is scheduled, so deep sleep is unaffected.
 */
public class SystemUiAlert extends XposedModule {
    private static final String MANAGER = "com.android.systemui.statusbar.notification.policy.MiuiAlertManager";

    public SystemUiAlert(ClassLoader classLoader) {
        super(classLoader);
        HookInstaller.install("Always alert (SystemUI)", this::startHook);
        HookInstaller.install("Sound defaults (SystemUI)", this::hookSoundDefaults);
        HookInstaller.install("Lock screen default (SystemUI)", this::hookLockScreenDefault);
        HookInstaller.install("Pop-up default (SystemUI)", this::hookPopUpDefault);
        HookInstaller.install("Floating window (SystemUI)", this::hookFloatingWindow);
    }

    private static Field field(Class<?> clazz, String name) throws NoSuchFieldException {
        for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(clazz.getName() + "#" + name);
    }

    protected void startHook() throws Throwable {
        Class<?> manager = XposedHelpers.findClass(MANAGER, classLoader);
        Class<?> entryClass = XposedHelpers.findClass(
                "com.android.systemui.statusbar.notification.collection.NotificationEntry", classLoader);
        Class<?> sbnClass = XposedHelpers.findClass(
                "com.android.systemui.statusbar.notification.ExpandedNotification", classLoader);
        // Resolve everything up front: if this SystemUI build differs, the group fails visibly and
        // SystemUI keeps its own behaviour.
        Method buzz = manager.getDeclaredMethod("buzzBeepBlink", entryClass);
        Field nm = field(manager, "mNm");
        Field bgHandler = field(manager, "mBgHandler");
        Field keyguard = field(manager, "mKeyguardStateController");
        Field settings = field(manager, "mSettingsManager");
        Field showing = field(keyguard.getType(), "mShowing");
        Field mirrorDnd = field(settings.getType(), "miuiMirrorDndModeEnabled");
        Field sbnField = field(entryClass, "mSbn");
        Field keyField = field(entryClass, "key");
        Field folded = field(sbnClass, "mIsFold");
        Field canVibrate = field(sbnClass, "mCanVibrate");
        Field canSound = field(sbnClass, "mCanSound");
        Field canLights = field(sbnClass, "mCanLights");
        Field targetPackage = field(sbnClass, "mPkgName");
        Method canShowOnKeyguard = sbnClass.getDeclaredMethod("canShowOnKeyguard");
        canShowOnKeyguard.setAccessible(true);

        XposedBridge.hookMethod(buzz, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                Object entry = param.args[0];
                Object sbn = sbnField.get(entry);
                if (!(sbn instanceof android.service.notification.StatusBarNotification)) return;
                android.service.notification.StatusBarNotification status =
                        (android.service.notification.StatusBarNotification) sbn;
                Notification notification = status.getNotification();
                boolean appAllowsAlert = notification == null
                        || notification.extras.getBoolean("miui.focus.enableAlert", true);
                Object keyguardController = keyguard.get(param.thisObject);
                Object settingsManager = settings.get(param.thisObject);
                boolean override = AlwaysAlertPolicy.override(true,
                        alwaysAlerts(status.getPackageName())
                                || alwaysAlerts((String) targetPackage.get(sbn)),
                        appAllowsAlert,
                        settingsManager != null && mirrorDnd.getBoolean(settingsManager),
                        folded.getBoolean(sbn),
                        keyguardController != null && showing.getBoolean(keyguardController),
                        (Boolean) canShowOnKeyguard.invoke(sbn));
                if (!override) return;

                int bits = AlwaysAlertPolicy.bits(canVibrate.getBoolean(sbn), canSound.getBoolean(sbn),
                        canLights.getBoolean(sbn));
                String key = (String) keyField.get(entry);
                Object notificationManager = nm.get(param.thisObject);
                Handler handler = (Handler) bgHandler.get(param.thisObject);
                if (key == null || notificationManager == null || handler == null) return;
                // Same call and thread SystemUI uses itself.
                handler.post(() -> {
                    try {
                        notificationManager.getClass().getMethod("buzzBeepBlinkForNotification", String.class, int.class)
                                .invoke(notificationManager, key, bits);
                    } catch (Throwable error) {
                        printLog("always alert: buzzBeepBlinkForNotification failed: " + error);
                    }
                });
                param.setResult(null);
            }
        });
    }

    private static Boolean readSwitch(android.content.SharedPreferences prefs, String key, String suffix) {
        if (key == null || !prefs.contains(key)) return null;
        if (MiuiSoundDefaults.POP_UP.equals(suffix)) return prefs.getInt(key, 0) == MiuiSoundDefaults.POP_UP_ON;
        return prefs.getBoolean(key, false);
    }

    protected void hookSoundDefaults() throws Throwable {
        hookSwitchDefault("canSound", "sound", ConfigSchema.KEY_ALWAYS_ALERT);
        hookSwitchDefault("canVibrate", "vibrate", ConfigSchema.KEY_ALWAYS_ALERT);
    }

    protected void hookLockScreenDefault() throws Throwable {
        hookSwitchDefault("canShowOnKeyguard", "keyguard", ConfigSchema.KEY_SHOW_ON_LOCK_SCREEN);
    }

    protected void hookPopUpDefault() throws Throwable {
        hookSwitchDefault("canFloat", MiuiSoundDefaults.POP_UP, ConfigSchema.KEY_POP_UP);
    }

    /**
     * Pulling a pop-up down opens the app in a floating window, but only for apps on another
     * Xiaomi list. canNotificationSlide(String pkg, PendingIntent) reads that list and then makes
     * its own checks (split screen, already floating, ...), so the list alone is extended, for the
     * duration of the call.
     */
    protected void hookFloatingWindow() throws Throwable {
        Class<?> windows = XposedHelpers.findClass(
                "com.android.systemui.statusbar.notification.policy.AppMiniWindowManagerImpl", classLoader);
        Method canSlide = windows.getDeclaredMethod("canNotificationSlide",
                String.class, android.app.PendingIntent.class);
        Field settings = field(windows, "notificationSettingsManager");
        Field[] lists = {field(settings.getType(), "mAllowNotificationSlide"),
                field(settings.getType(), "mAllowNotificationSlideLocal")};
        XposedBridge.hookMethod(canSlide, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                String pkg = (String) param.args[0];
                if (!allowedWithOption(pkg, ConfigSchema.KEY_POP_UP)) return;
                Object manager = settings.get(param.thisObject);
                if (manager == null) return;
                for (Field list : lists) {
                    Object original = list.get(manager);
                    if (!(original instanceof java.util.List) || ((java.util.List<?>) original).contains(pkg)) continue;
                    java.util.List<Object> extended = new java.util.ArrayList<>((java.util.List<?>) original);
                    extended.add(pkg);
                    list.set(manager, extended);
                    param.addFinallyAction(() -> {
                        try {
                            // A cloud update during the call must not be overwritten.
                            if (list.get(manager) == extended) list.set(manager, original);
                        } catch (IllegalAccessException ignored) { }
                    });
                }
            }
        });
    }

    /**
     * NotificationSettingsManager#canSound/#canVibrate/#canShowOnKeyguard/#canFloat(Context, String pkg,
     * String channel): on the China ROM a channel the user never set is silent, hidden on the
     * lock screen and never pops up unless the app is on Xiaomi's whitelist. For allowed apps an unset switch counts
     * as on; a switch the user turned off stays off.
     */
    private void hookSwitchDefault(String methodName, String suffix, String option) throws Throwable {
        Method method = XposedHelpers.findClass(
                "com.miui.systemui.notification.NotificationSettingsManager", classLoader)
                .getDeclaredMethod(methodName, android.content.Context.class, String.class, String.class);
        XposedBridge.hookMethod(method, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(param.getResult())) return;
                android.content.Context context = (android.content.Context) param.args[0];
                String pkg = (String) param.args[1];
                String channel = (String) param.args[2];
                if (context == null || pkg == null
                        || !(ConfigSchema.KEY_ALWAYS_ALERT.equals(option)
                        ? alwaysAlerts(pkg) : allowedWithOption(pkg, option))) return;
                android.content.SharedPreferences prefs =
                        context.getSharedPreferences(MiuiSoundDefaults.PREFS, 4);
                boolean result = MiuiSoundDefaults.allow(true, true, false,
                        readSwitch(prefs, MiuiSoundDefaults.appKey(pkg, suffix), suffix),
                        readSwitch(prefs, MiuiSoundDefaults.channelKey(pkg, channel, suffix), suffix));
                if (result) param.setResult(true);
            }
        });
    }
}
