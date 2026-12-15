package io.github.kenanjkm.hyperfcm.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.kenanjkm.hyperfcm.InstalledApp
import io.github.kenanjkm.hyperfcm.ModuleConfig
import io.github.kenanjkm.hyperfcm.ModuleUiState
import io.github.kenanjkm.hyperfcm.PushEntry
import io.github.kenanjkm.hyperfcm.R
import io.github.kenanjkm.hyperfcm.util.ConfigSchema
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AppsPage(
    bottomPadding: Dp,
    session: AppListSession,
    state: ModuleUiState,
    apps: List<InstalledApp>,
    onConfigChange: (ModuleConfig) -> Unit,
    onReloadApps: () -> Unit,
    onOpenNotificationSettings: (String) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val config = state.config
    val allowed = config.allowedPackages
    val groups = session.grouping(allowed)
    val pushes = remember(state.hookReport) {
        state.hookReport?.takeIf { it.currentBoot }?.pushes.orEmpty().associateBy(PushEntry::packageName)
    }
    val (woken, others) = remember(apps, query, groups) {
        apps.filter {
            query.isBlank() || it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }.partition { it.packageName in groups }
    }
    val toggle: (String) -> Unit = { name ->
        onConfigChange(config.copy(allowedPackages = if (name in allowed) allowed - name else allowed + name))
    }

    Page(
        title = stringResource(R.string.tab_apps),
        bottomPadding = bottomPadding,
        actions = {
            IconButton(
                onClick = {
                    onConfigChange(config.copy(allowedPackages = allowed + apps.filter(InstalledApp::hasFcm).map(InstalledApp::packageName)))
                },
                enabled = apps.isNotEmpty()
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.SelectAll),
                    contentDescription = stringResource(R.string.select_all),
                    tint = MiuixTheme.colorScheme.onSurface
                )
            }
        },
        header = {
            InputField(
                query = query,
                onQueryChange = { query = it },
                onSearch = { searching = false },
                expanded = searching,
                onExpandedChange = { searching = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp),
                label = stringResource(R.string.search_hint)
            )
        }
    ) {
        when {
            state.appsLoading && apps.isEmpty() -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    InfiniteProgressIndicator()
                }
            }
            state.appsLoadFailed && apps.isEmpty() -> item(key = "failed") {
                EmptyState(R.string.fcm_apps_load_failed_title, R.string.fcm_apps_load_failed_msg, onReloadApps)
            }
            woken.isEmpty() && others.isEmpty() -> item(key = "empty") {
                if (query.isBlank()) EmptyState(R.string.empty_all_title, R.string.empty_all_msg, onReloadApps)
                else EmptyState(R.string.empty_search_title, R.string.empty_search_msg, null)
            }
            else -> {
                appGroup("woken", R.string.group_woken, woken, allowed, pushes, toggle) { selected = it }
                appGroup("others", R.string.group_not_woken, others, allowed, pushes, toggle) { selected = it }
            }
        }
    }

    AppSheet(
        app = apps.firstOrNull { it.packageName == selected },
        config = config,
        pushes = pushes,
        onConfigChange = onConfigChange,
        onToggleAllowed = toggle,
        onOpenNotificationSettings = onOpenNotificationSettings,
        onDismiss = { selected = null }
    )
}

/** One card drawn row by row, so long lists stay lazy. */
private fun LazyListScope.appGroup(
    key: String,
    title: Int,
    apps: List<InstalledApp>,
    allowed: Set<String>,
    pushes: Map<String, PushEntry>,
    onToggle: (String) -> Unit,
    onOpen: (String) -> Unit
) {
    if (apps.isEmpty()) return
    item(key = key) { SmallTitle(stringResource(title, apps.size)) }
    itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
        val top = if (index == 0) 16.dp else 0.dp
        val bottom = if (index == apps.lastIndex) 16.dp else 0.dp
        Box(
            Modifier.padding(horizontal = 12.dp).padding(bottom = if (index == apps.lastIndex) 12.dp else 0.dp)
                .clip(RoundedCornerShape(top, top, bottom, bottom))
                .background(MiuixTheme.colorScheme.surfaceContainer)
        ) {
            BasicComponent(
                title = app.label,
                summary = pushes[app.packageName]?.let { pushSummary(it) },
                startAction = { AppIcon(app, 40) },
                endActions = {
                    Switch(checked = app.packageName in allowed, onCheckedChange = { onToggle(app.packageName) })
                },
                onClick = { onOpen(app.packageName) }
            )
        }
    }
}

@Composable
private fun pushSummary(push: PushEntry): String =
    stringResource(R.string.push_summary, push.count, relativeTime(push.last))

/** Everything that can be set for one app. */
@Composable
private fun AppSheet(
    app: InstalledApp?,
    config: ModuleConfig,
    pushes: Map<String, PushEntry>,
    onConfigChange: (ModuleConfig) -> Unit,
    onToggleAllowed: (String) -> Unit,
    onOpenNotificationSettings: (String) -> Unit,
    onDismiss: () -> Unit
) {
    // Keeps the content while the sheet slides out.
    val lastApp = remember { mutableStateOf(app) }
    if (app != null) lastApp.value = app
    val colors = MiuixTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    OverlayBottomSheet(
        show = app != null,
        // Between page and card, so the cards inside stay visible in the dark theme.
        backgroundColor = if (dark) lerp(colors.surface, colors.surfaceContainer, 0.6f) else colors.surface,
        insideMargin = DpSize(0.dp, 0.dp),
        onDismissRequest = onDismiss
    ) {
        val shown = lastApp.value ?: return@OverlayBottomSheet
        val name = shown.packageName
        val isAllowed = name in config.allowedPackages
        Column(Modifier.padding(bottom = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 4.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcon(shown, 52)
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(shown.label, style = MiuixTheme.textStyles.title4, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = pushes[name]?.let { pushSummary(it) } ?: stringResource(R.string.no_push_yet),
                        style = MiuixTheme.textStyles.body2,
                        color = colors.onSurfaceVariantSummary
                    )
                }
            }
            Card(modifier = CardModifier) {
                SwitchPreference(
                    title = stringResource(R.string.app_wake_title),
                    checked = isAllowed,
                    onCheckedChange = { onToggleAllowed(name) }
                )
                SwitchPreference(
                    title = stringResource(R.string.lock_screen_title),
                    summary = stringResource(R.string.lock_screen_app_summary),
                    checked = isAllowed && config.appOption(ConfigSchema.KEY_SHOW_ON_LOCK_SCREEN, name),
                    enabled = isAllowed,
                    onCheckedChange = {
                        onConfigChange(config.withAppOption(ConfigSchema.KEY_SHOW_ON_LOCK_SCREEN, name, it))
                    }
                )
                SwitchPreference(
                    title = stringResource(R.string.pop_up_title),
                    summary = stringResource(R.string.pop_up_summary),
                    checked = isAllowed && config.appOption(ConfigSchema.KEY_POP_UP, name),
                    enabled = isAllowed,
                    onCheckedChange = { onConfigChange(config.withAppOption(ConfigSchema.KEY_POP_UP, name, it)) }
                )
                SwitchPreference(
                    title = stringResource(R.string.always_alert_title),
                    summary = stringResource(R.string.always_alert_app_summary),
                    checked = isAllowed && config.appOption(ConfigSchema.KEY_ALWAYS_ALERT, name),
                    enabled = isAllowed,
                    onCheckedChange = {
                        onConfigChange(config.withAppOption(ConfigSchema.KEY_ALWAYS_ALERT, name, it))
                    }
                )
                SwitchPreference(
                    title = stringResource(R.string.protect_app_title),
                    summary = stringResource(R.string.protect_app_summary),
                    checked = name in config.protectedApps,
                    onCheckedChange = { on ->
                        val chosen = if (on) config.protectedApps + name else config.protectedApps - name
                        onConfigChange(config.copy(protectedApps = chosen))
                    }
                )
            }
            Card(modifier = CardModifier) {
                ArrowPreference(
                    title = stringResource(R.string.system_notification_settings),
                    onClick = { onOpenNotificationSettings(name) }
                )
            }
        }
    }
}

@Composable
internal fun AppIcon(app: InstalledApp, sizeDp: Int) {
    Image(
        bitmap = remember(app.icon) { app.icon.asImageBitmap() },
        contentDescription = null,
        modifier = Modifier.padding(end = 4.dp).size(sizeDp.dp).clip(RoundedCornerShape((sizeDp / 4).dp))
    )
}

@Composable
private fun EmptyState(title: Int, message: Int, onReload: (() -> Unit)?) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(title), style = MiuixTheme.textStyles.title4, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(message),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center
        )
        if (onReload != null) {
            Spacer(Modifier.height(20.dp))
            TextButton(text = stringResource(R.string.reload_list), onClick = onReload)
        }
    }
}
