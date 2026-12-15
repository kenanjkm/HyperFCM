package io.github.kenanjkm.hyperfcm.xposed;

import android.content.res.Resources;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.kenanjkm.hyperfcm.libxposed.XC_MethodHook;
import io.github.kenanjkm.hyperfcm.libxposed.XposedBridge;
import io.github.kenanjkm.hyperfcm.libxposed.XposedHelpers;
import io.github.kenanjkm.hyperfcm.util.ConfigSchema;

/**
 * HyperOS SystemUI ships its own inline reply box, but NotificationContentView#applyRemoteInput only
 * uses it when the notification style is Xiaomi's and the notification has no standard Android
 * template. With the option on, the Xiaomi layout is inflated for every reply box, and SystemUI is
 * told so: the Xiaomi box is translucent, so its path also keeps the action buttons behind the box
 * hidden. Both layouts contain the same RemoteInputView, so sending stays SystemUI's own.
 *
 * Another module may do the same: a box that is already Xiaomi's is left alone.
 */
public class ReplyBox extends XposedModule {
    private static final String SYSTEM_UI = "com.android.systemui";

    /** Set while applyRemoteInput runs on this thread, so no other inflation is touched. */
    private final ThreadLocal<Boolean> applying = new ThreadLocal<>();
    /** Set while SystemUI looks up the action buttons; their view still follows the real template. */
    private final ThreadLocal<Boolean> locatingActions = new ThreadLocal<>();

    public ReplyBox(ClassLoader classLoader) {
        super(classLoader);
        HookInstaller.install("Reply box (SystemUI)", this::startHook);
    }

    private static int id(Resources resources, String name, String type) {
        return resources.getIdentifier(name, type, SYSTEM_UI);
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    protected void startHook() throws Throwable {
        Class<?> content = XposedHelpers.findClass(
                "com.android.systemui.statusbar.notification.row.NotificationContentView", classLoader);
        Class<?> replyView = XposedHelpers.findClass(
                "com.android.systemui.statusbar.policy.RemoteInputView", classLoader);
        // Resolve everything first: on a different SystemUI build the group fails as a whole.
        Method apply = null;
        for (Method method : content.getDeclaredMethods()) {
            if ("applyRemoteInput".equals(method.getName())) apply = method;
        }
        if (apply == null) throw new NoSuchMethodError("NotificationContentView#applyRemoteInput");
        Method actions = replyView.getDeclaredMethod("getActionsContainerLayout");
        Method active = replyView.getMethod("isActive");
        Field injector = field(replyView, "mInjector");
        Class<?> row = XposedHelpers.findClass(
                "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow", classLoader);
        Method xiaomiStyle = injector.getType().getDeclaredMethod("showMiuiStyle", row);
        Field boxView = field(apply.getReturnType(), "mView");
        Method inflate = LayoutInflater.class.getDeclaredMethod("inflate",
                int.class, ViewGroup.class, boolean.class);

        XposedBridge.hookMethod(apply, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!getBooleanConfig(ConfigSchema.KEY_REPLY_BOX, false)) return;
                applying.set(true);
                param.addFinallyAction(applying::remove);
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                if (applying.get() == null || param.getResult() == null) return;
                // An update while the user types brings new, visible action buttons.
                View box = (View) boxView.get(param.getResult());
                if (box == null || !(Boolean) active.invoke(box)) return;
                View buttons = (View) actions.invoke(box);
                if (buttons != null) buttons.setAlpha(0f);
            }
        });
        XposedBridge.hookMethod(inflate, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (applying.get() == null) return;
                Resources resources = ((LayoutInflater) param.thisObject).getContext().getResources();
                if ((Integer) param.args[0] != id(resources, "remote_input", "layout")) return;
                int xiaomi = id(resources, "miui_remote_input", "layout");
                if (xiaomi != 0) param.args[0] = xiaomi;
            }
        });
        XposedBridge.hookMethod(actions, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                locatingActions.set(true);
                param.addFinallyAction(locatingActions::remove);
            }
        });
        XposedBridge.hookMethod(xiaomiStyle, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (locatingActions.get() != null || Boolean.TRUE.equals(param.getResult())) return;
                if (getBooleanConfig(ConfigSchema.KEY_REPLY_BOX, false)) param.setResult(true);
            }
        });
        deoptimizeCallers(replyView);
    }

    /** showMiuiStyle and getActionsContainerLayout are short enough to be inlined into their callers. */
    private void deoptimizeCallers(Class<?> replyView) {
        int count = 0;
        for (Method method : replyView.getDeclaredMethods()) {
            String name = method.getName();
            if (("setFocusAnimationScaleY".equals(name) || "onDefocus".equals(name))
                    && XposedBridge.deoptimize(method)) count++;
        }
        // Animation listeners are anonymous classes.
        for (int i = 1; i < 10; i++) {
            Class<?> listener = XposedHelpers.findClassIfExists(replyView.getName() + "$" + i, classLoader);
            if (listener == null) continue;
            for (Method method : listener.getDeclaredMethods()) {
                if (method.getName().startsWith("onAnimationEnd") && XposedBridge.deoptimize(method)) count++;
            }
        }
        Class<?> manager = XposedHelpers.findClassIfExists(
                "com.android.systemui.statusbar.NotificationRemoteInputManager", classLoader);
        if (manager != null) for (Method method : manager.getDeclaredMethods()) {
            if (method.getName().startsWith("activateRemoteInput") && XposedBridge.deoptimize(method)) count++;
        }
        printLog("reply box callers deoptimized: " + count);
    }
}
