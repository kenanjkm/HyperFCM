package io.github.kenanjkm.hyperfcm.xposed;

import android.content.Intent;


import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import io.github.kenanjkm.hyperfcm.libxposed.XC_MethodHook;
import io.github.kenanjkm.hyperfcm.libxposed.XposedBridge;
import io.github.kenanjkm.hyperfcm.libxposed.XposedHelpers;

import io.github.kenanjkm.hyperfcm.util.IceboxUtils;
import io.github.kenanjkm.hyperfcm.util.FcmTrust;
import io.github.kenanjkm.hyperfcm.util.HookStatus;

public class BroadcastFix extends XposedModule {
    public BroadcastFix(ClassLoader classLoader) {
        super(classLoader);
        HookInstaller.install("Broadcast entry", this::startHookBroadcastEntryPoints);
        HookInstaller.install("Broadcast dispatch", this::startHookBroadcastIntentLocked);
        try{
            this.deoptimizeBroadcastCallers();
        }catch (Throwable e) {
            printLog("hook error broadcast deoptimize:" + e.getMessage());
        }
    }

    /**
     * Android 16-17 validates and may clone the incoming Intent
     * before entering broadcastIntentLocked. Hook the Binder-facing entry so
     * FLAG_INCLUDE_STOPPED_PACKAGES survives that copy.
     */
    protected void startHookBroadcastEntryPoints(){
        String[] candidateClasses = new String[]{
                "com.android.server.am.ActivityManagerService",
                "com.android.server.am.BroadcastController"
        };
        Set<String> hookedSignatures = new HashSet<>();
        int hookCount = 0;

        for (String className : candidateClasses) {
            Class<?> clazz = XposedHelpers.findClassIfExists(className, classLoader);
            if (clazz == null) {
                continue;
            }
            for (Method method : clazz.getDeclaredMethods()) {
                if (!"broadcastIntentWithFeature".equals(method.getName())) {
                    continue;
                }
                int intentArgsIndex = findIntentParameterIndex(method);
                if (intentArgsIndex < 0) {
                    continue;
                }
                String signature = describeMethod(method);
                if (!hookedSignatures.add(signature)) {
                    continue;
                }
                try {
                    createBroadcastIntentHooker(intentArgsIndex, method, "entry");
                    hookCount++;
                } catch (Throwable e) {
                    printLog("hook broadcast entry failed: " + signature + ": " + e.getMessage());
                }
            }
            // AMS delegates to BroadcastController; do not install a second entry there.
            if (hookCount > 0) break;
        }
        if (hookCount == 0) throw new NoSuchMethodError("broadcastIntentWithFeature");
        printLog("broadcast entry hooks active: " + hookCount);
    }

    protected void startHookBroadcastIntentLocked(){
        String[] candidateClasses = new String[]{
                "com.android.server.am.BroadcastController",
                "com.android.server.am.ActivityManagerService"
        };
        Set<String> hookedSignatures = new HashSet<>();
        int hookCount = 0;

        for (String className : candidateClasses) {
            Class<?> clazz = XposedHelpers.findClassIfExists(className, classLoader);
            if (clazz == null) {
                printLog("broadcast hook class missing: " + className);
                continue;
            }

            for (Method method : clazz.getDeclaredMethods()) {
                // Android 15+ moved the body into broadcastIntentLockedTraced; on Android 17
                // the thin broadcastIntentLocked wrapper may be inlined away.
                if (!"broadcastIntentLocked".equals(method.getName())
                        && !"broadcastIntentLockedTraced".equals(method.getName())) {
                    continue;
                }
                int intentArgsIndex = findIntentParameterIndex(method);
                if (intentArgsIndex < 0) {
                    printLog("skip broadcast candidate without Intent: " + describeMethod(method));
                    continue;
                }

                String signature = describeMethod(method);
                if (!hookedSignatures.add(signature)) {
                    continue;
                }

                try {
                    createBroadcastIntentHooker(intentArgsIndex, method, "locked");
                    hookCount++;
                } catch (Throwable e) {
                    printLog("hook broadcast candidate failed: " + signature + ": " + e.getMessage());
                }
            }
        }

        // Without this hook stopped apps never receive FCM; report it as a failed group.
        if (hookCount == 0) throw new NoSuchMethodError("broadcastIntentLocked");
        printLog("broadcastIntentLocked hooks active: " + hookCount);
    }

    /**
     * AOT-compiled services.jar may inline the short broadcast wrappers into their callers,
     * so hooks on those wrappers never run. Deoptimize only the framework-side broadcast
     * chain (not the Binder stub) to keep the extra interpreter cost confined to it.
     */
    protected void deoptimizeBroadcastCallers() {
        String[] classes = new String[]{
                "com.android.server.am.ActivityManagerService",
                "com.android.server.am.BroadcastController"
        };
        Set<String> callers = new HashSet<>(java.util.Arrays.asList(
                "broadcastIntentWithFeature",
                "broadcastIntentInPackage",
                "broadcastIntentLocked"));
        int count = 0;
        for (String className : classes) {
            Class<?> clazz = XposedHelpers.findClassIfExists(className, classLoader);
            if (clazz == null) continue;
            for (Method method : clazz.getDeclaredMethods()) {
                if (callers.contains(method.getName()) && XposedBridge.deoptimize(method)) count++;
            }
        }
        printLog("broadcast callers deoptimized: " + count);
    }

    private int findIntentParameterIndex(Method method) {
        Class<?>[] parameterTypes = method.getParameterTypes();
        for (int i = 0; i < parameterTypes.length; i++) {
            if (Intent.class.isAssignableFrom(parameterTypes[i])) {
                return i;
            }
        }
        return -1;
    }

    private String describeMethod(Method method) {
        StringBuilder result = new StringBuilder(method.getDeclaringClass().getName())
                .append('#').append(method.getName()).append('(');
        Class<?>[] types = method.getParameterTypes();
        for (int i = 0; i < types.length; i++) {
            if (i > 0) result.append(',');
            result.append(types[i].getSimpleName());
        }
        return result.append(')').toString();
    }

    protected void createBroadcastIntentHooker(int intentIndex, Method method, String stage) {
        printLog("hook target [" + stage + "]: " + describeMethod(method));
        final boolean entry = "entry".equals(stage);
        XposedBridge.hookMethod(method, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                // Mask before even resolving config/UID: a failing nested validation must
                // not expose the outer trusted scope while the original call continues.
                if (entry) param.addFinallyAction(FcmTrust.enter(null, -1));
                try {
                    Intent intent = param.args[intentIndex] instanceof Intent ? (Intent) param.args[intentIndex] : null;
                    String target = explicitTarget(intent);
                    boolean allowed = isBootComplete && targetIsAllow(target);
                    int callerUid = android.os.Binder.getCallingUid();
                    boolean trusted = entry && intent != null && allowed
                            && FcmTrust.allowsEntry(intent.getAction(), target, true, isGmsUid(callerUid));
                    if (entry) {
                        // Mask even null/invalid nested entries; the bridge restores this in finally.
                        if (trusted) param.addFinallyAction(FcmTrust.enter(target, callerUid));
                        if (!trusted && allowed && intent != null && FcmTrust.RECEIVE.equals(intent.getAction())) {
                            logOnce("FCM rejected: untrusted sender uid=" + callerUid + ", target=" + target);
                        }
                    }
                    if (!allowed || intent == null || !FcmTrust.matches(intent.getAction(), target)) return;
                    if (entry) {
                        printLog("FCM trusted sender: uid=" + callerUid + ", target=" + target, true);
                        HookStatus.recordPush(target);
                        int targetUid = DeliveryWindow.begin(target);
                        if (getBooleanConfig("includeIceBoxDisableApp", false)
                                && !IceboxUtils.isAppEnabled(context, target)) {
                            // Activation uses the module's SDK permission and finishes before dispatch.
                            // Wait is bounded; no original Binder call is retained or replayed.
                            if (!IceboxUtils.activateBeforeDelivery(context, target)) {
                                logOnce("Ice Box activation failed or timed out: " + target);
                            }
                            // Activation may wait; refresh attribution after that wait.
                            targetUid = DeliveryWindow.begin(target);
                        }
                        // Thaw the target in Greeze before the broadcast is dispatched.
                        HyperOsFix.thaw(targetUid);
                    }
                    intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                    // Framework AppOps arguments are deliberately left untouched.
                } catch (Throwable error) {
                    // Keep the failure mask until the original invocation has finished.
                    param.addFinallyAction(FcmTrust.enter(null, -1));
                    logOnce("FCM broadcast hook failed: " + method + ": " + error);
                }
            }
        });
    }

}
