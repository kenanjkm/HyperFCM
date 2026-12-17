package io.github.kenanjkm.hyperfcm.xposed;

import android.media.AudioManager;
import android.net.Uri;
import android.os.VibrationEffect;
import android.service.notification.StatusBarNotification;

import java.lang.reflect.Method;

import io.github.kenanjkm.hyperfcm.libxposed.XC_MethodHook;
import io.github.kenanjkm.hyperfcm.libxposed.XposedBridge;
import io.github.kenanjkm.hyperfcm.libxposed.XposedHelpers;
import io.github.kenanjkm.hyperfcm.util.ConfigSchema;
import io.github.kenanjkm.hyperfcm.util.LongVibrationPolicy;

/**
 * Makes every notification that alerts vibrate long enough to be felt in a pocket.
 *
 * Apps choose the pattern (often 2 x 0.2 s) or none, and HyperOS refuses some of the rest. Here
 * buzzBeepBlinkLocked is given a long vibration and HyperOS's refusal is narrowed to silent mode and
 * notifications the user turned off. Everything else it checks still applies: Do Not Disturb, silent
 * updates, grouping, the one-second limit and calls. The user's vibration settings are checked later
 * by the vibrator service.
 */
public class LongVibration extends XposedModule {
    private static final String PKG = "com.android.server.notification.";

    public LongVibration(ClassLoader classLoader) {
        super(classLoader);
        HookInstaller.install("Long vibration", this::startHook);
    }

    private static Method method(Class<?> clazz, String name, int params) {
        for (Method m : clazz.getDeclaredMethods()) {
            if (name.equals(m.getName()) && m.getParameterCount() == params) {
                m.setAccessible(true);
                return m;
            }
        }
        throw new NoSuchMethodError(clazz.getName() + "#" + name);
    }

    protected void startHook() throws Throwable {
        Class<?> record = XposedHelpers.findClass(PKG + "NotificationRecord", classLoader);
        Class<?> statusType = record.getDeclaredField("mNRStatusStub").getType();
        // Resolve everything first: if this build differs, the group fails visibly and nothing changes.
        Method buzz = method(XposedHelpers.findClass(PKG + "NotificationAttentionHelper", classLoader),
                "buzzBeepBlinkLocked", 2);
        Method denied = method(XposedHelpers.findClass(PKG + "NotificationManagerServiceImpl", classLoader),
                "isDeniedPlayVibration", 3);
        Method getVibration = method(record, "getVibration", 0);
        Method getSound = method(record, "getSound", 0);
        Method getImportance = method(record, "getImportance", 0);
        Method getSbn = method(record, "getSbn", 0);
        Method soundAllowed = method(statusType, "isStatusBarAllowSound", 0);
        Method vibrationAllowed = method(statusType, "isStatusBarAllowVibration", 0);
        VibrationEffect effect = VibrationEffect.createWaveform(LongVibrationPolicy.pattern(), -1);

        // getVibration only returns a field; ART may inline it into its caller.
        if (!XposedBridge.deoptimize(buzz)) printLog("buzzBeepBlinkLocked not deoptimized");

        XposedBridge.hookMethod(getVibration, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                if (!isBootComplete || !getBooleanConfig(ConfigSchema.KEY_LONG_VIBRATION, false)) return;
                Uri sound = (Uri) getSound.invoke(param.thisObject);
                StatusBarNotification sbn = (StatusBarNotification) getSbn.invoke(param.thisObject);
                if (LongVibrationPolicy.applies((int) getImportance.invoke(param.thisObject),
                        sbn.getNotification().flags, sound != null && !Uri.EMPTY.equals(sound),
                        param.getResult() != null)) {
                    param.setResult(effect);
                }
            }
        });
        XposedBridge.hookMethod(denied, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                if (!isBootComplete || !getBooleanConfig(ConfigSchema.KEY_LONG_VIBRATION, false)) return;
                Object status = XposedHelpers.getObjectField(param.args[1], "mNRStatusStub");
                param.setResult(LongVibrationPolicy.denied(((AudioManager) param.args[0]).getRingerMode(),
                        (boolean) soundAllowed.invoke(status), (boolean) vibrationAllowed.invoke(status)));
            }
        });
    }
}
