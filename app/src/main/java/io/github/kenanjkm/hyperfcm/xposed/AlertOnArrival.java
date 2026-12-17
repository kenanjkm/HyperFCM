package io.github.kenanjkm.hyperfcm.xposed;

import android.app.Notification;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import io.github.kenanjkm.hyperfcm.libxposed.XC_MethodHook;
import io.github.kenanjkm.hyperfcm.libxposed.XposedBridge;
import io.github.kenanjkm.hyperfcm.libxposed.XposedHelpers;
import io.github.kenanjkm.hyperfcm.util.AlwaysAlertPolicy;
import io.github.kenanjkm.hyperfcm.util.ArrivalAlertPolicy;
import io.github.kenanjkm.hyperfcm.util.ConfigSchema;
import io.github.kenanjkm.hyperfcm.util.LongVibrationPolicy;

/**
 * Runs stock Android's own alert step, which HyperOS skips, for every app.
 *
 * PostNotificationRunnable#postNotification still contains Android's branch, but Build.IS_MIUI jumps
 * over it: SystemUI asks for the alert after it has drawn the notification, which is later or never.
 * The request only carries the key, so system_server judges whatever the notification is by then, and
 * SystemUI does not ask for folded notifications or for apps hidden on the lock screen.
 *
 * Here the skipped branch runs at its original place and under the same lock: a summary whose children
 * are all bundled is marked silent, then buzzBeepBlinkLocked decides. HyperOS's additions to the
 * sound and vibration steps (its quiet mode, the 15 s vibration limit, the cut after four vibration
 * steps) are undone, and SystemUI's later request for the same post is dropped, so nothing sounds
 * twice. All of Android's own rules apply: Do Not Disturb, ringer mode, importance, silent updates,
 * grouping and the one-second limit.
 *
 * Three things differ from stock Android on purpose. The sound and vibration switches of HyperOS's
 * notification settings have no counterpart there; what the user turned off stays off (read from
 * SystemUI's provider while the notification waits its 200 ms between enqueue and post; without an
 * answer Android's rule, on, applies). A running service's status is left to SystemUI: Xiaomi's own
 * services post such notifications on loud channels and SystemUI never shows them, so they would ring
 * for nothing. So are Xiaomi's focus (island) notifications, e.g. the flashlight or a delivery: they
 * are updated all the time, and only SystemUI works out from their data whether they may alert.
 */
public class AlertOnArrival extends XposedModule {
    private static final String PKG = "com.android.server.notification.";
    private static final String MIRROR_DND = "miui_mirror_dnd_mode";

    private static final String SWITCHES = "statusbar.notification";
    /** Notification.FLAG_SILENT. */
    private static final int FLAG_SILENT = 0x20000;

    private final ArrivalAlertPolicy policy = new ArrivalAlertPolicy();
    /** Only used under NotificationManagerService's mNotificationLock. */
    private final Map<Object, Boolean> alerted = new WeakHashMap<>();
    /** Only used under mNotificationLock: adjustVibration is not told whose vibration it cuts. */
    private boolean stockAlertRunning;
    /** Asks SystemUI off the notification thread; the thread ends when idle. */
    private final ThreadPoolExecutor questions = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(64), action -> {
                Thread thread = new Thread(action, "hyperfcm-switches");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.DiscardPolicy());
    /** SystemUI sends no request while mirroring with "do not disturb" on, so neither do we alert. */
    private volatile boolean mirrorDnd;

    public AlertOnArrival(ClassLoader classLoader) {
        super(classLoader);
        questions.allowCoreThreadTimeOut(true);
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

    /** SystemUI's own answer, so the rules of SystemUiAlert for allowed apps are included. */
    private void askSwitches(String pkg, String channel) {
        try {
            Bundle extras = new Bundle();
            extras.putString("package", pkg);
            extras.putString("channel_id", channel);
            Bundle reply = context.getContentResolver().call(SWITCHES, "getNotificationSettings", null, extras);
            if (reply == null || !reply.containsKey("canSound")) {
                logOnce("alert on arrival: no switches from SystemUI");
                return;
            }
            policy.answer(pkg, channel, AlwaysAlertPolicy.bits(reply.getBoolean("canVibrate"),
                    reply.getBoolean("canSound"), reply.getBoolean("canLights")));
        } catch (Throwable error) {
            logOnce("alert on arrival: switches unavailable: " + error);
        }
    }

    private static boolean leftToSystemUi(Notification notification) {
        return (notification.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0
                || notification.extras.containsKey("miui.focus.param")
                || notification.extras.containsKey("miui.focus.param.custom")
                || !notification.extras.getBoolean("miui.focus.enableAlert", true);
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
        Class<?> enqueue = XposedHelpers.findClass(
                PKG + "NotificationManagerService$EnqueueNotificationRunnable", classLoader);
        Method enqueued = method(enqueue, "run", 0);
        Field enqueuedRecord = field(enqueue, "r");
        Method requested = method(XposedHelpers.findClass(
                PKG + "NotificationManagerServiceImpl", classLoader), "buzzBeepBlinkForNotification", 5);
        Method buzz = method(helper, "buzzBeepBlinkLocked", 2);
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
        Method getUserId = method(record, "getUserId", 0);
        Method setCode = method(record, "setBuzzBeepBlinkCode", 1);
        Method getSound = method(record, "getSound", 0);
        Method getVibration = method(record, "getVibration", 0);
        Field groupHelper = field(service, "mGroupHelper");
        Method childrenBundled = method(groupHelper.getType(), "isSummaryWithAllChildrenBundled", 3);
        Field posted = field(service, "mNotificationList");
        Field waiting = field(service, "mEnqueuedNotifications");
        Method deniedSound = method(requested.getDeclaringClass(), "isDeniedPlaySound", 2);
        Method deniedVibration = method(requested.getDeclaringClass(), "isDeniedPlayVibration", 3);
        Method cutVibration = method(requested.getDeclaringClass(), "adjustVibration", 1);
        Method soundAllowed = method(status.getType(), "isStatusBarAllowSound", 0);
        Method vibrationAllowed = method(status.getType(), "isStatusBarAllowVibration", 0);

        // calculateAudiblyAlerted only forwards; ART may inline it into its caller.
        if (!XposedBridge.deoptimize(post)) printLog("postNotification not deoptimized");

        XposedBridge.hookMethod(requested, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                synchronized (param.args[2]) {
                    Object current = ((Map<?, ?>) byKey.get(implService.get(param.thisObject))).get(param.args[0]);
                    if (current != null && alerted.containsKey(current)) param.setResult(null);
                }
            }
        });
        XposedBridge.hookMethod(enqueued, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                if (!isBootComplete || context == null) return;
                Object arriving = enqueuedRecord.get(param.thisObject);
                // Nothing to switch off, e.g. a download's progress: do not ask for each update.
                if (getSound.invoke(arriving) == null && getVibration.invoke(arriving) == null) return;
                StatusBarNotification sbn = (StatusBarNotification) getSbn.invoke(arriving);
                if (leftToSystemUi(sbn.getNotification())) return;
                String pkg = sbn.getPackageName();
                String channel = sbn.getNotification().getChannelId();
                if (alwaysAlerts(pkg)
                        && policy.shouldAsk(pkg, channel, SystemClock.elapsedRealtime())) {
                    questions.execute(() -> askSwitches(pkg, channel));
                }
            }
        });
        XposedBridge.hookMethod(arrived, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                if (!isBootComplete || mirrorDnd) return;
                Object arriving = param.args[0];
                StatusBarNotification sbn = (StatusBarNotification) getSbn.invoke(arriving);
                if (!alwaysAlerts(sbn.getPackageName())) return;
                Notification notification = sbn.getNotification();
                if (leftToSystemUi(notification)) return;
                Object nms = param.args[1];
                Object signal = signals.newInstance(
                        isCurrentProfile.invoke(profiles.get(nms), getUserId.invoke(arriving)), hints.getInt(nms));
                if ((boolean) childrenBundled.invoke(groupHelper.get(nms), arriving, posted.get(nms), waiting.get(nms))) {
                    notification.flags |= FLAG_SILENT;
                }
                allowAlert.invoke(status.get(arriving), policy.bits(sbn.getPackageName(), notification.getChannelId()));
                // Marked first: after a failure a missing sound is better than a double one.
                alerted.put(arriving, Boolean.TRUE);
                param.setResult(null);
                // HyperOS hands an update the code of the post before it, which can make a silent update ring.
                setCode.invoke(arriving, 0);
                stockAlertRunning = true;
                try {
                    buzz.invoke(param.thisObject, arriving, signal);
                } finally {
                    stockAlertRunning = false;
                }
            }
        });
        XposedBridge.hookMethod(deniedSound, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                // Stock Android has no such check; its volume check, which covers the ringer mode, ran before.
                if (alerted.containsKey(param.args[1])) {
                    param.setResult(!(boolean) soundAllowed.invoke(status.get(param.args[1])));
                }
            }
        });
        XposedBridge.hookMethod(deniedVibration, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                // With the long vibration on, its own rule applies.
                if (alerted.containsKey(param.args[1]) && !getBooleanConfig(ConfigSchema.KEY_LONG_VIBRATION, false)) {
                    param.setResult(LongVibrationPolicy.denied(((AudioManager) param.args[0]).getRingerMode(),
                            false, (boolean) vibrationAllowed.invoke(status.get(param.args[1]))));
                }
            }
        });
        XposedBridge.hookMethod(cutVibration, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (stockAlertRunning) param.setResult(param.args[0]);
            }
        });
    }
}
