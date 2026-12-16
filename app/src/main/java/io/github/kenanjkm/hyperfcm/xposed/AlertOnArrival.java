package io.github.kenanjkm.hyperfcm.xposed;

import android.app.Notification;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

import io.github.kenanjkm.hyperfcm.libxposed.XC_MethodHook;
import io.github.kenanjkm.hyperfcm.libxposed.XposedBridge;
import io.github.kenanjkm.hyperfcm.libxposed.XposedHelpers;
import io.github.kenanjkm.hyperfcm.util.AlwaysAlertPolicy;
import io.github.kenanjkm.hyperfcm.util.ArrivalAlertPolicy;
import io.github.kenanjkm.hyperfcm.util.ConfigSchema;

/**
 * Lets an allowed app's notification sound when it arrives, as on stock Android.
 *
 * PostNotificationRunnable#postNotification calls buzzBeepBlinkLocked on stock Android; on a Xiaomi
 * build that branch is skipped and SystemUI asks for the alert after it has drawn the notification,
 * which is later or never. The request only carries the key, so system_server judges whatever the
 * notification is by then. The sound is lost when the app re-posted it on a silent channel or
 * removed it, or when SystemUI never draws it (e.g. a group summary that belongs to a chat bubble).
 *
 * Here the skipped call is made at its original place, under the same lock, with the effects
 * SystemUI last allowed for the channel, or all of them if it was not asked yet. Every mute rule of buzzBeepBlinkLocked still applies (Do Not
 * Disturb, ringer mode, silent channels, grouping, rate limit). SystemUI's later request for the same
 * post is dropped, so nothing sounds twice; it only stops an effect the user switched off for the
 * channel. The player needs about half a second to start, so such a sound is not heard.
 */
public class AlertOnArrival extends XposedModule {
    private static final String PKG = "com.android.server.notification.";
    private static final String MIRROR_DND = "miui_mirror_dnd_mode";

    /** Both are only used under NotificationManagerService's mNotificationLock. */
    private final ArrivalAlertPolicy policy = new ArrivalAlertPolicy();
    private final Map<Object, Boolean> alerted = new WeakHashMap<>();
    /** SystemUI sends no request while mirroring with "do not disturb" on, so neither do we alert. */
    private volatile boolean mirrorDnd;

    public AlertOnArrival(ClassLoader classLoader) {
        super(classLoader);
        HookInstaller.install("Alert on arrival", this::startHook);
    }

    @Override
    protected void onCanReadConfig() throws Throwable {
        super.onCanReadConfig();
        android.content.ContentResolver resolver = context.getContentResolver();
        ContentObserver observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                mirrorDnd = Settings.Secure.getInt(resolver, MIRROR_DND, 0) == 1;
            }
        };
        resolver.registerContentObserver(Settings.Secure.getUriFor(MIRROR_DND), false, observer);
        observer.onChange(false);
    }

    private static Field field(Class<?> clazz, String name) throws NoSuchFieldException {
        Field f = clazz.getDeclaredField(name);
        f.setAccessible(true);
        return f;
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
        Class<?> service = XposedHelpers.findClass(PKG + "NotificationManagerService", classLoader);
        Class<?> helper = XposedHelpers.findClass(PKG + "NotificationAttentionHelper", classLoader);
        Class<?> record = XposedHelpers.findClass(PKG + "NotificationRecord", classLoader);
        // Resolve everything first: if this build differs, the group fails visibly and nothing changes.
        Method arrived = method(helper, "calculateAudiblyAlerted", 2);
        Method post = method(XposedHelpers.findClass(
                PKG + "NotificationManagerService$PostNotificationRunnable", classLoader), "postNotification", 0);
        Method requested = method(XposedHelpers.findClass(
                PKG + "NotificationManagerServiceImpl", classLoader), "buzzBeepBlinkForNotification", 5);
        Method buzz = method(helper, "buzzBeepBlinkLocked", 2);
        Method clearSound = method(helper, "clearSoundLocked", 0);
        Method clearVibrate = method(helper, "clearVibrateLocked", 0);
        Field soundKey = field(helper, "mSoundNotificationKey");
        Field vibrateKey = field(helper, "mVibrateNotificationKey");
        Field attention = field(service, "mAttentionHelper");
        Constructor<?> signals = XposedHelpers.findClass(PKG + "NotificationAttentionHelper$Signals", classLoader)
                .getDeclaredConstructor(boolean.class, int.class);
        signals.setAccessible(true);
        Field implService = field(requested.getDeclaringClass(), "mNMS");
        Field byKey = field(service, "mNotificationsByKey");
        Field profiles = field(service, "mUserProfiles");
        Field hints = field(service, "mListenerHints");
        Field status = field(record, "mNRStatusStub");
        Method isCurrentProfile = method(profiles.getType(), "isCurrentProfile", 1);
        Method allowAlert = method(status.getType(), "setStatusBarAllowAlert", 1);
        Method getSbn = method(record, "getSbn", 0);
        Method getImportance = method(record, "getImportance", 0);
        Method getUserId = method(record, "getUserId", 0);

        // calculateAudiblyAlerted only forwards; ART may inline it into its caller.
        if (!XposedBridge.deoptimize(post)) printLog("postNotification not deoptimized");

        XposedBridge.hookMethod(requested, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                // Before this, SystemUI may not know yet which apps are allowed and would answer "off".
                if (!isBootComplete) return;
                synchronized (param.args[2]) {
                    Object nms = implService.get(param.thisObject);
                    Object key = param.args[0];
                    int bits = (int) param.args[1];
                    Object current = ((Map<?, ?>) byKey.get(nms)).get(key);
                    if (current == null) return;
                    StatusBarNotification sbn = (StatusBarNotification) getSbn.invoke(current);
                    policy.learn(sbn.getPackageName(), sbn.getNotification().getChannelId(), bits);
                    if (!alerted.containsKey(current)) return;
                    param.setResult(null);
                    Object owner = attention.get(nms);
                    if (ArrivalAlertPolicy.unwanted(bits, AlwaysAlertPolicy.BIT_SOUND) && key.equals(soundKey.get(owner))) {
                        clearSound.invoke(owner);
                    }
                    if (ArrivalAlertPolicy.unwanted(bits, AlwaysAlertPolicy.BIT_VIBRATE) && key.equals(vibrateKey.get(owner))) {
                        clearVibrate.invoke(owner);
                    }
                }
            }
        });
        XposedBridge.hookMethod(arrived, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                if (!isBootComplete || mirrorDnd) return;
                Object posted = param.args[0];
                StatusBarNotification sbn = (StatusBarNotification) getSbn.invoke(posted);
                if (!allowedWithOption(sbn.getPackageName(), ConfigSchema.KEY_ALWAYS_ALERT)) return;
                Notification notification = sbn.getNotification();
                if (!notification.extras.getBoolean("miui.focus.enableAlert", true)) return;
                int bits = policy.bits(sbn.getPackageName(), notification.getChannelId(),
                        (int) getImportance.invoke(posted), notification.flags);
                if (bits == 0) return;
                Object nms = param.args[1];
                Object signal = signals.newInstance(
                        isCurrentProfile.invoke(profiles.get(nms), getUserId.invoke(posted)), hints.getInt(nms));
                // Marked first: after a failure a missing sound is better than a double one.
                alerted.put(posted, Boolean.TRUE);
                allowAlert.invoke(status.get(posted), bits);
                buzz.invoke(param.thisObject, posted, signal);
            }
        });
    }
}
