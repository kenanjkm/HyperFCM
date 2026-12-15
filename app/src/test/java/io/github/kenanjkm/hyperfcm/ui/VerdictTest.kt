package io.github.kenanjkm.hyperfcm.ui

import io.github.kenanjkm.hyperfcm.HookEntry
import io.github.kenanjkm.hyperfcm.HookReport
import io.github.kenanjkm.hyperfcm.PushEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class VerdictTest {
    private val ok = HookEntry("Auto-start", true, "", 3, 1)
    private val push = PushEntry("com.example", 2, 5)

    private fun report(version: String = "1.1.0", safeMode: Boolean = false,
                       hooks: List<HookEntry> = listOf(ok), pushes: List<PushEntry> = listOf(push)) =
        HookReport(0, 0, safeMode, version, hooks, pushes)

    private fun verdict(report: HookReport?, connected: Boolean = true, settled: Boolean = true,
                        current: Boolean = true, apps: Int = 1) =
        verdictOf(connected, settled, report, current, "1.1.0", apps)

    @Test fun healthyModuleIsDelivering() = assertEquals(Verdict.DELIVERING, verdict(report()))

    @Test fun reportProvesTheModuleRunsEvenBeforeTheServiceConnects() =
        assertEquals(Verdict.DELIVERING, verdict(report(), connected = false, settled = false))

    @Test fun nothingIsClaimedBeforeAnswersArrive() {
        assertEquals(Verdict.CHECKING, verdict(null, connected = false, settled = false))
        assertEquals(Verdict.NOT_ACTIVE, verdict(null, connected = false))
        assertEquals(Verdict.RESTART, verdict(null))
        assertEquals(Verdict.RESTART, verdict(report(), current = false))
    }

    @Test fun olderHooksNeedAReboot() {
        assertEquals(Verdict.RESTART, verdict(report(version = "")))
        assertEquals(Verdict.RESTART, verdict(report(version = "1.0.6")))
    }

    @Test fun problemsComeBeforeSetupAndPushes() {
        val failed = HookEntry("Greeze receiver", false, "missing", -1, 0)
        assertEquals(Verdict.SAFE_MODE, verdict(report(safeMode = true, hooks = listOf(failed))))
        assertEquals(Verdict.HOOK_FAILED, verdict(report(hooks = listOf(ok, failed)), apps = 0))
    }

    @Test fun setupStates() {
        assertEquals(Verdict.NO_APPS, verdict(report(), apps = 0))
        assertEquals(Verdict.WAITING, verdict(report(pushes = emptyList())))
    }
}
