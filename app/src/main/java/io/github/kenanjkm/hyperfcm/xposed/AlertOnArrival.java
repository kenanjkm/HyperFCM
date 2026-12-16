package io.github.kenanjkm.hyperfcm.xposed;

import android.app.Notification;
import android.database.ContentObserver;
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

/**
 * Lets an allowed app's notification sound when it arrives, as on stock Android.
 *
 * PostNotificationRunnable#postNotification calls buzzBeepBlinkLocked on stock Android; on a Xiaomi
 * build that branch is skipped and SystemUI asks for the alert after it has drawn the notification,
 * which is later or never. The request only carries the key, so system_server judges whatever the
 * notification is by then. The sound is lost when the app re-posted it on a silent channel or
 * removed it, or when SystemUI never draws it (e.g. a group summary that belongs to a chat bubble).
 *
 * Here the skipped call is made at its original place, under the same lock, with the effects the
 * user's switches allow. They are read from SystemUI's provider while the notification waits its
 * 200 ms between enqueue and post. Every mute rule of buzzBeepBlinkLocked still applies (Do Not
 * Disturb, ringer mode, silent channels, grouping, rate limit). SystemUI's later request for the same
 * post is dropped, so nothing sounds twice. Without an answer the post is left to SystemUI.
 */
public class AlertOnArrival extends XposedModule {
    private static final String PKG = "com.android.server.notification.";
    private static final String MIRROR_DND = "miui_mirror_dnd_mode";

    private static final String SWITCHES = "statusbar.notification";

    private final ArrivalAlertPolicy policy = new ArrivalAlertPolicy();
    /** Only used under NotificationManagerService's mNotificationLock. */
    private final Map<Object, Boolean> alerted = new WeakHashMap<>();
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
        Method getImportance = method(record, "getImportance", 0);
        Method getUserId = method(record, "getUserId", 0);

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
                StatusBarNotification sbn = (StatusBarNotification) getSbn.invoke(enqueuedRecord.get(param.thisObject));
                // An ongoing one, e.g. a download's progress, never alerts here: do not ask for each update.
                if (sbn.isOngoing()) return;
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
            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                if (!isBootComplete || mirrorDnd) return;
                Object posted = param.args[0];
                StatusBarNotification sbn = (StatusBarNotification) getSbn.invoke(posted);
                if (!alwaysAlerts(sbn.getPackageName())) return;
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
