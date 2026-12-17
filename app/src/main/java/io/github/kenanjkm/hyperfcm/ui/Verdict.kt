package io.github.kenanjkm.hyperfcm.ui

import io.github.kenanjkm.hyperfcm.HookReport

/** The one answer the status page gives, from most to least urgent. */
internal enum class Verdict {
    SAFE_MODE, NOT_ACTIVE, RESTART, HOOK_FAILED, HOOK_SILENT, NO_APPS, WAITING, DELIVERING,
    /** Not known yet: the Xposed service or the first report after boot has not arrived. */
    CHECKING;

    val problem: Boolean get() = this == SAFE_MODE || this == NOT_ACTIVE || this == HOOK_FAILED || this == HOOK_SILENT
}

/**
 * @param connected LSPosed handed the app its service, so the module is enabled
 * @param settled   enough time passed for the service and the report to arrive
 * @param current   [report] was written during the running boot
 */
internal fun verdictOf(
    connected: Boolean,
    settled: Boolean,
    report: HookReport?,
    current: Boolean,
    installedVersion: String,
    allowedApps: Int
): Verdict = when {
    report == null || !current -> when {
        !settled -> Verdict.CHECKING
        connected -> Verdict.RESTART
        else -> Verdict.NOT_ACTIVE
    }
    report.safeMode -> Verdict.SAFE_MODE
    report.version != installedVersion -> Verdict.RESTART
    report.okCount != report.hooks.size -> Verdict.HOOK_FAILED
    report.silent().isNotEmpty() -> Verdict.HOOK_SILENT
    allowedApps == 0 -> Verdict.NO_APPS
    report.pushes.isEmpty() -> Verdict.WAITING
    else -> Verdict.DELIVERING
}
