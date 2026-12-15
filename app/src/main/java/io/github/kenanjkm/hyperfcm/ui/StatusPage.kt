package io.github.kenanjkm.hyperfcm.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.kenanjkm.hyperfcm.HookEntry
import io.github.kenanjkm.hyperfcm.HookReport
import io.github.kenanjkm.hyperfcm.InstalledApp
import io.github.kenanjkm.hyperfcm.ModuleUiState
import io.github.kenanjkm.hyperfcm.R
import io.github.kenanjkm.hyperfcm.util.RomInfo
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Error1
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Apps listed under "latest pushes" before the link to all apps. */
private const val RECENT_PUSHES = 4

@Composable
internal fun StatusPage(
    bottomPadding: Dp,
    state: ModuleUiState,
    apps: List<InstalledApp>,
    versionName: String,
    onOpenApps: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHooks: () -> Unit,
    onRefreshStatus: () -> Unit,
    onLeaveSafeMode: () -> Unit,
    onShareReport: () -> Unit
) {
    val report = state.hookReport
    // The LSPosed service and the first report after boot arrive a moment after the app opens.
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1_500)
        settled = true
    }
    val allowed = state.config.allowedPackages
    val verdict = verdictOf(state.xposedConnected, settled, report, report?.currentBoot == true, versionName, allowed.size)
    val byPackage = remember(apps) { apps.associateBy(InstalledApp::packageName) }
    // Only apps the list knows: an uninstalled one has neither name nor icon.
    val recent = report?.takeIf { it.currentBoot }?.pushes.orEmpty().filter { it.packageName in byPackage }
    val supported = remember { RomInfo.isSupported() }
    val current = report?.takeIf { it.currentBoot && it.hooks.isNotEmpty() }

    Page(
        title = stringResource(R.string.app_name),
        bottomPadding = bottomPadding,
        actions = {
            IconButton(onClick = onRefreshStatus) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                    contentDescription = stringResource(R.string.refresh),
                    tint = MiuixTheme.colorScheme.onSurface
                )
            }
        }
    ) {
        item(key = "verdict") {
            VerdictHeader(verdict, report, recent.firstOrNull()?.let { byPackage[it.packageName]?.label to it.last })
        }
        when (verdict) {
            Verdict.SAFE_MODE -> item(key = "action") { PrimaryAction(R.string.safe_mode_leave, onLeaveSafeMode) }
            Verdict.NO_APPS -> item(key = "action") { PrimaryAction(R.string.choose_apps, onOpenApps) }
            Verdict.HOOK_FAILED, Verdict.HOOK_SILENT -> {
                item(key = "broken") {
                    Card(modifier = CardModifier) {
                        val broken = if (verdict == Verdict.HOOK_FAILED) report?.hooks.orEmpty().filter { !it.ok }
                            else report?.silent().orEmpty()
                        broken.forEach { hook ->
                            ArrowPreference(
                                title = hookTitle(hook.name),
                                titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.error),
                                summary = if (hook.ok) stringResource(R.string.hook_never_called)
                                    else stringResource(R.string.hook_not_installed),
                                onClick = onOpenHooks
                            )
                        }
                    }
                }
                item(key = "action") { PrimaryAction(R.string.share_report, onShareReport) }
            }
            else -> Unit
        }
        if (!supported) item(key = "rom") {
            Card(modifier = CardModifier) {
                BasicComponent(
                    title = stringResource(R.string.not_hyperos_title),
                    summary = stringResource(R.string.not_hyperos_summary)
                )
            }
        }
        if (recent.isNotEmpty()) item(key = "recent") {
            SmallTitle(stringResource(R.string.recent_pushes))
            Card(modifier = CardModifier) {
                recent.take(RECENT_PUSHES).forEach { push ->
                    val app = byPackage.getValue(push.packageName)
                    BasicComponent(
                        title = app.label,
                        summary = relativeTime(push.last),
                        startAction = { AppIcon(app, 40) },
                        endActions = { ValueText(push.count.toString()) }
                    )
                }
                ArrowPreference(title = stringResource(R.string.all_apps), onClick = onOpenApps)
            }
        }
        if (current != null) item(key = "system") {
            SmallTitle(stringResource(R.string.system_group))
            Card(modifier = CardModifier) {
                ArrowPreference(
                    title = stringResource(R.string.hooks_title),
                    endActions = { ValueText(stringResource(R.string.hooks_count, current.okCount, current.hooks.size)) },
                    onClick = onOpenHooks
                )
                ArrowPreference(
                    title = stringResource(R.string.google_services),
                    endActions = {
                        ValueText(stringResource(if (state.config.keepGmsAwake) R.string.kept_awake else R.string.not_kept_awake))
                    },
                    onClick = onOpenSettings
                )
            }
        }
    }
}

@Composable
private fun VerdictHeader(verdict: Verdict, report: HookReport?, latest: Pair<String?, Long>?) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp).padding(top = 12.dp, bottom = 24.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.padding(bottom = 10.dp).size(72.dp), contentAlignment = Alignment.Center) {
            if (verdict == Verdict.CHECKING) InfiniteProgressIndicator() else {
                val quiet = verdict == Verdict.RESTART || verdict == Verdict.NO_APPS
                Box(
                    Modifier.size(72.dp).clip(CircleShape).background(when {
                        verdict.problem -> colors.error
                        quiet -> colors.secondaryVariant
                        else -> colors.primary
                    }),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = rememberSymbolPainter(
                            when {
                                verdict == Verdict.RESTART -> MiuixIcons.Symbol.Refresh
                                verdict.problem || quiet -> MiuixIcons.Symbol.Error1
                                else -> MiuixIcons.Symbol.Ok
                            },
                            weight = SymbolWeights.Demibold
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = if (quiet) colors.onSurface else Color.White
                    )
                }
            }
        }
        Text(
            text = stringResource(when (verdict) {
                Verdict.SAFE_MODE -> R.string.safe_mode_title
                Verdict.NOT_ACTIVE -> R.string.status_inactive
                Verdict.RESTART -> R.string.verdict_restart
                Verdict.HOOK_FAILED -> R.string.verdict_hook_failed
                Verdict.HOOK_SILENT -> R.string.verdict_hook_silent
                Verdict.NO_APPS -> R.string.verdict_no_apps
                Verdict.WAITING -> R.string.verdict_waiting
                Verdict.DELIVERING -> R.string.verdict_delivering
                Verdict.CHECKING -> R.string.verdict_checking
            }),
            style = MiuixTheme.textStyles.title2,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
            textAlign = TextAlign.Center
        )
        val detail = when (verdict) {
            Verdict.SAFE_MODE -> stringResource(R.string.safe_mode_summary)
            Verdict.NOT_ACTIVE -> stringResource(R.string.status_inactive_hint)
            Verdict.RESTART -> stringResource(R.string.verdict_restart_detail)
            Verdict.HOOK_FAILED -> stringResource(R.string.verdict_hook_failed_detail)
            Verdict.HOOK_SILENT -> stringResource(R.string.verdict_hook_silent_detail)
            Verdict.NO_APPS -> stringResource(R.string.verdict_no_apps_detail)
            Verdict.WAITING -> stringResource(R.string.verdict_waiting_detail)
            Verdict.DELIVERING -> {
                val last = latest?.second ?: report?.pushes?.firstOrNull()?.last
                val label = latest?.first
                when {
                    last == null -> null
                    label == null -> stringResource(R.string.last_push, relativeTime(last))
                    else -> stringResource(R.string.last_push_from, label, relativeTime(last))
                }
            }
            Verdict.CHECKING -> null
        }
        if (detail != null) Text(
            text = detail,
            style = MiuixTheme.textStyles.body2,
            color = colors.onSurfaceVariantSummary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PrimaryAction(label: Int, onClick: () -> Unit) {
    TextButton(
        text = stringResource(label),
        onClick = onClick,
        modifier = CardModifier.fillMaxWidth(),
        colors = ButtonDefaults.textButtonColorsPrimary()
    )
}

@Composable
internal fun ValueText(text: String) {
    Text(text = text, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
}

@Composable
internal fun relativeTime(millis: Long): String {
    val now = System.currentTimeMillis()
    return if (now - millis < DateUtils.MINUTE_IN_MILLIS) stringResource(R.string.just_now)
        else DateUtils.getRelativeTimeSpanString(millis, now, DateUtils.MINUTE_IN_MILLIS).toString()
}

/** Every hook group of the running boot, broken ones first. */
@Composable
internal fun HooksPage(bottomPadding: Dp, report: HookReport?, onBack: () -> Unit, onShareReport: () -> Unit) {
    val silent = report?.silent().orEmpty()
    val hooks = report?.hooks.orEmpty().sortedBy { it.ok && it !in silent }
    Page(title = stringResource(R.string.hooks_title), bottomPadding = bottomPadding, onBack = onBack) {
        if (hooks.isEmpty()) item(key = "none") {
            Card(modifier = CardModifier.padding(top = 12.dp)) {
                BasicComponent(
                    title = stringResource(R.string.hook_status_waiting),
                    summary = stringResource(R.string.hook_status_none)
                )
            }
        } else item(key = "hooks") {
            Card(modifier = CardModifier.padding(top = 12.dp)) {
                hooks.forEach { hook -> HookRow(hook, broken = !hook.ok || hook in silent) }
            }
            Text(
                text = stringResource(R.string.hook_status_calls_hint),
                modifier = Modifier.padding(horizontal = 28.dp).padding(bottom = 16.dp),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        item(key = "share") {
            Card(modifier = CardModifier) {
                ArrowPreference(title = stringResource(R.string.share_report), onClick = onShareReport)
            }
        }
    }
}

@Composable
private fun HookRow(hook: HookEntry, broken: Boolean) {
    val error = MiuixTheme.colorScheme.error
    BasicComponent(
        title = hookTitle(hook.name),
        titleColor = if (broken) BasicComponentDefaults.titleColor(color = error) else BasicComponentDefaults.titleColor(),
        summary = when {
            !hook.ok -> hook.detail.ifBlank { stringResource(R.string.hook_not_installed) }
            hook.calls < 0 -> null
            hook.calls == 0L -> stringResource(R.string.hook_calls_none)
            else -> stringResource(R.string.hook_calls, hook.calls, relativeTime(hook.last))
        },
        endActions = {
            Icon(
                painter = rememberSymbolPainter(if (broken) MiuixIcons.Symbol.Error1 else MiuixIcons.Symbol.Ok),
                contentDescription = stringResource(if (broken) R.string.hook_broken else R.string.hook_working),
                modifier = Modifier.size(22.dp),
                tint = if (broken) error else MiuixTheme.colorScheme.primary
            )
        }
    )
}

/** Groups are recorded under fixed English names; an unknown one is shown as it is. */
@Composable
private fun hookTitle(name: String): String = when (name) {
    "Boot guard" -> R.string.hook_boot_guard
    "Broadcast entry" -> R.string.hook_broadcast_entry
    "Broadcast dispatch" -> R.string.hook_broadcast_dispatch
    "Keep notifications" -> R.string.hook_keep_notifications
    "Keep alert on update" -> R.string.hook_keep_alert
    "Alert on arrival" -> R.string.hook_arrival_alert
    "Install receiver" -> R.string.hook_install_receiver
    "Greeze global policy" -> R.string.hook_greeze_policy
    "Auto-start" -> R.string.hook_auto_start
    "Service auto-start" -> R.string.hook_service_auto_start
    "Greeze receiver" -> R.string.hook_greeze_receiver
    "Greeze background action" -> R.string.hook_greeze_background
    "Greeze freeze" -> R.string.hook_greeze_freeze
    "Greeze GMS limit" -> R.string.hook_greeze_gms
    "Local notification" -> R.string.hook_local_notification
    "Memory killer" -> R.string.hook_memory_killer
    "Sleep-mode mobile data" -> R.string.hook_sleep_data
    "GMS DNS block" -> R.string.hook_gms_dns
    "Always alert (SystemUI)" -> R.string.hook_always_alert
    "Sound defaults (SystemUI)" -> R.string.hook_sound_defaults
    "Lock screen default (SystemUI)" -> R.string.hook_lock_screen
    "Pop-up default (SystemUI)" -> R.string.hook_pop_up
    "Floating window (SystemUI)" -> R.string.hook_floating_window
    "Reply box (SystemUI)" -> R.string.hook_reply_box
    else -> null
}?.let { stringResource(it) } ?: name
