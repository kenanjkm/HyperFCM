package io.github.kenanjkm.hyperfcm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.kenanjkm.hyperfcm.ModuleConfig
import io.github.kenanjkm.hyperfcm.R
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
internal fun SettingsPage(
    bottomPadding: Dp,
    config: ModuleConfig,
    onConfigChange: (ModuleConfig) -> Unit,
    onOpenAdvanced: () -> Unit
) {
    Page(title = stringResource(R.string.tab_settings), bottomPadding = bottomPadding) {
        item(key = "defaults") {
            SmallTitle(stringResource(R.string.defaults_group))
            Card(modifier = CardModifier) {
                SwitchPreference(
                    title = stringResource(R.string.auto_allow_title),
                    summary = stringResource(R.string.auto_allow_summary),
                    checked = config.autoAllowNewApps,
                    onCheckedChange = { onConfigChange(config.copy(autoAllowNewApps = it)) }
                )
                SwitchPreference(
                    title = stringResource(R.string.lock_screen_title),
                    summary = stringResource(R.string.lock_screen_summary),
                    checked = config.showOnLockScreen,
                    onCheckedChange = { onConfigChange(config.copy(showOnLockScreen = it)) }
                )
                SwitchPreference(
                    title = stringResource(R.string.pop_up_title),
                    summary = stringResource(R.string.pop_up_summary),
                    checked = config.popUp,
                    onCheckedChange = { onConfigChange(config.copy(popUp = it)) }
                )
                SwitchPreference(
                    title = stringResource(R.string.always_alert_title),
                    summary = stringResource(R.string.always_alert_summary),
                    checked = config.alwaysAlert,
                    onCheckedChange = { onConfigChange(config.copy(alwaysAlert = it)) }
                )
            }
        }
        item(key = "notifications") {
            SmallTitle(stringResource(R.string.notifications_group))
            Card(modifier = CardModifier) {
                SwitchPreference(
                    title = stringResource(R.string.reply_box_title),
                    summary = stringResource(R.string.reply_box_summary),
                    checked = config.xiaomiReplyBox,
                    onCheckedChange = { onConfigChange(config.copy(xiaomiReplyBox = it)) }
                )
                SwitchPreference(
                    title = stringResource(R.string.keep_notif_title),
                    summary = stringResource(R.string.keep_notif_summary),
                    checked = config.disableAutoCleanNotification,
                    onCheckedChange = { onConfigChange(config.copy(disableAutoCleanNotification = it)) }
                )
                SwitchPreference(
                    title = stringResource(R.string.keep_alert_title),
                    summary = stringResource(R.string.keep_alert_summary),
                    checked = config.keepAlertOnUpdate,
                    onCheckedChange = { onConfigChange(config.copy(keepAlertOnUpdate = it)) }
                )
            }
        }
        item(key = "connection") {
            SmallTitle(stringResource(R.string.connection_group))
            Card(modifier = CardModifier) {
                SwitchPreference(
                    title = stringResource(R.string.keep_gms_title),
                    summary = stringResource(R.string.keep_gms_summary),
                    checked = config.keepGmsAwake,
                    onCheckedChange = { onConfigChange(config.copy(keepGmsAwake = it)) }
                )
                SwitchPreference(
                    title = stringResource(R.string.sleep_keep_data_title),
                    summary = stringResource(R.string.sleep_keep_data_summary),
                    checked = config.sleepModeKeepMobileData,
                    onCheckedChange = { onConfigChange(config.copy(sleepModeKeepMobileData = it)) }
                )
            }
        }
        item(key = "advanced") {
            Card(modifier = CardModifier) {
                ArrowPreference(
                    title = stringResource(R.string.advanced_title),
                    summary = stringResource(R.string.advanced_summary),
                    onClick = onOpenAdvanced
                )
            }
        }
    }
}

/** Rarely needed switches, tools and information about the module. */
@Composable
internal fun AdvancedPage(
    bottomPadding: Dp,
    config: ModuleConfig,
    versionName: String,
    appListGeneration: Int,
    launcherIconHidden: Boolean,
    onConfigChange: (ModuleConfig) -> Unit,
    onLauncherIconHiddenChange: (Boolean) -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenProject: () -> Unit,
    onShareReport: () -> Unit,
    onBack: () -> Unit
) {
    var showHideIcon by rememberSaveable { mutableStateOf(false) }
    var showProtected by rememberSaveable { mutableStateOf(false) }

    Page(title = stringResource(R.string.advanced_title), bottomPadding = bottomPadding, onBack = onBack) {
        item(key = "greeze") {
            SmallTitle(stringResource(R.string.greeze_group))
            Card(modifier = CardModifier) {
                SwitchPreference(
                    title = stringResource(R.string.greeze_global_title),
                    summary = stringResource(R.string.greeze_global_summary),
                    checked = config.greezeGlobalPolicy,
                    onCheckedChange = { onConfigChange(config.copy(greezeGlobalPolicy = it)) }
                )
                ArrowPreference(
                    title = stringResource(R.string.protected_title),
                    summary = if (config.protectedApps.isEmpty()) stringResource(R.string.protected_summary_none)
                        else stringResource(R.string.protected_summary_some, config.protectedApps.size),
                    onClick = { showProtected = true }
                )
            }
        }
        item(key = "module") {
            SmallTitle(stringResource(R.string.other_group))
            Card(modifier = CardModifier) {
                SwitchPreference(
                    title = stringResource(R.string.icebox_title),
                    summary = stringResource(R.string.icebox_summary),
                    checked = config.includeIceBoxDisabledApps,
                    onCheckedChange = { onConfigChange(config.copy(includeIceBoxDisabledApps = it)) }
                )
                SwitchPreference(
                    title = stringResource(R.string.hide_icon_setting_title),
                    summary = stringResource(R.string.hide_icon_setting_summary),
                    checked = launcherIconHidden,
                    onCheckedChange = { hidden ->
                        if (hidden) showHideIcon = true else onLauncherIconHiddenChange(false)
                    }
                )
            }
        }
        item(key = "tools") {
            SmallTitle(stringResource(R.string.home_tools))
            Card(modifier = CardModifier) {
                ArrowPreference(
                    title = stringResource(R.string.home_diagnostics),
                    summary = stringResource(R.string.home_diagnostics_summary),
                    onClick = onOpenDiagnostics
                )
                ArrowPreference(title = stringResource(R.string.share_report), onClick = onShareReport)
                ArrowPreference(
                    title = stringResource(R.string.home_about),
                    summary = stringResource(R.string.version_format, versionName),
                    onClick = onOpenProject
                )
            }
        }
    }

    OverlayDialog(
        show = showHideIcon,
        title = stringResource(R.string.hide_icon_title),
        summary = stringResource(R.string.hide_icon_text),
        onDismissRequest = { showHideIcon = false }
    ) {
        DialogButtons(
            confirm = stringResource(R.string.hide),
            onCancel = { showHideIcon = false },
            onConfirm = {
                showHideIcon = false
                onLauncherIconHiddenChange(true)
            }
        )
    }

    ProtectedAppsDialog(
        show = showProtected,
        generation = appListGeneration,
        selected = config.protectedApps,
        onConfirm = { chosen ->
            showProtected = false
            onConfigChange(config.copy(protectedApps = chosen))
        },
        onDismiss = { showProtected = false }
    )
}

@Composable
internal fun DialogButtons(confirm: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Row(horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(text = stringResource(R.string.cancel), onClick = onCancel, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(20.dp))
        TextButton(
            text = confirm,
            onClick = onConfirm,
            modifier = Modifier.weight(1f),
            colors = ButtonDefaults.textButtonColorsPrimary()
        )
    }
}
