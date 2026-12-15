package io.github.kenanjkm.hyperfcm.xposed;

import android.content.res.Resources;
import android.graphics.drawable.Drawable;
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
 * template. With the option on, the Xiaomi layout is inflated for every reply box. Both layouts
 * contain the same RemoteInputView, so sending and focus handling stay SystemUI's own.
 *
 * Another module may do the same: a box that is already Xiaomi's is left alone.
 */
public class ReplyBox extends XposedModule {
    private static final String SYSTEM_UI = "com.android.systemui";

    /** Set while applyRemoteInput runs on this thread, so no other inflation is touched. */
    private final ThreadLocal<Boolean> applying = new ThreadLocal<>();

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
        Method scale = replyView.getDeclaredMethod("setFocusAnimationScaleY", float.class);
        Field contentView = field(replyView, "mContentView");
        Field injector = field(replyView, "mInjector");
        Field background = field(injector.getType(), "miuiContentBackground");
        Method inflate = LayoutInflater.class.getDeclaredMethod("inflate",
                int.class, ViewGroup.class, boolean.class);

        XposedBridge.hookMethod(apply, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!getBooleanConfig(ConfigSchema.KEY_REPLY_BOX, false)) return;
                applying.set(true);
                param.addFinallyAction(applying::remove);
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
        // SystemUI picks the background by the same style check on every focus step.
        XposedBridge.hookMethod(scale, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                if (!getBooleanConfig(ConfigSchema.KEY_REPLY_BOX, false)) return;
                View view = (View) param.thisObject;
                // Only the Android layout has the attachment container.
                int android = id(view.getResources(), "remote_input_content_container", "id");
                if (android == 0 || view.findViewById(android) != null) return;
                View box = (View) contentView.get(view);
                Drawable xiaomi = (Drawable) background.get(injector.get(view));
                if (box != null && xiaomi != null && box.getBackground() != xiaomi) box.setBackground(xiaomi);
            }
        });
    }
}
