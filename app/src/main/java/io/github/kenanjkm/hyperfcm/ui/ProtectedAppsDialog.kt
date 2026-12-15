package io.github.kenanjkm.hyperfcm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.github.kenanjkm.hyperfcm.InstalledApp
import io.github.kenanjkm.hyperfcm.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Pick apps that HyperOS must neither freeze nor kill in the background. Costs battery; opt-in per app. */
@Composable
internal fun ProtectedAppsDialog(
    show: Boolean,
    generation: Int,
    selected: Set<String>,
    onConfirm: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    OverlayDialog(
        show = show,
        title = stringResource(R.string.protected_title),
        summary = stringResource(R.string.protected_warning),
        onDismissRequest = onDismiss
    ) {
        var chosen by remember(selected) { mutableStateOf(selected) }
        // Every app with a launcher icon, not only FCM apps: apps with their own push channel
        // or long background work are exactly the ones that may need protection.
        val context = LocalContext.current
        var loaded by remember { mutableStateOf<List<InstalledApp>?>(null) }
        var query by remember { mutableStateOf("") }
        // Read again every time the dialog opens and after the app-list permission changes.
        LaunchedEffect(show, generation) {
            if (!show) return@LaunchedEffect
            loaded = null
            loaded = withContext(Dispatchers.IO) { loadLaunchableApps(context, selected) }
        }
        val apps = loaded.orEmpty().filter {
            query.isBlank() || it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.search_hint),
                useLabelAsPlaceholder = true,
                singleLine = true
            )
            // A handful of apps means HyperOS still hides the list: say how to fix it, keep the list below.
            if (loaded != null && loaded.orEmpty().size < 15) Text(
                stringResource(R.string.app_list_limited),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.error
            )
            when {
                loaded == null -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    InfiniteProgressIndicator()
                }
                apps.isEmpty() -> Text(
                    stringResource(R.string.protected_empty),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                else -> LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(apps, key = { it.packageName }) { app ->
                        val checked = app.packageName in chosen
                        val toggle = { chosen = if (checked) chosen - app.packageName else chosen + app.packageName }
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable { toggle() }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(app, 36)
                            Spacer(Modifier.width(8.dp))
                            Text(app.label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Checkbox(
                                state = if (checked) ToggleableState.On else ToggleableState.Off,
                                onClick = { toggle() }
                            )
                        }
                    }
                }
            }
            DialogButtons(
                confirm = stringResource(R.string.ok),
                onCancel = onDismiss,
                onConfirm = { onConfirm(chosen) }
            )
        }
    }
}

/** Launchable apps (not this module), protected ones first, then by label. Runs off the main thread. */
private fun loadLaunchableApps(context: android.content.Context, selected: Set<String>): List<InstalledApp> {
    val pm = context.packageManager
    val launcher = android.content.Intent(android.content.Intent.ACTION_MAIN)
        .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
    val collator = java.text.Collator.getInstance(java.util.Locale.getDefault())
    val size = (40 * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
    // Launcher query plus the installed-app list: either one alone can be filtered by HyperOS.
    val fromLauncher = pm.queryIntentActivities(launcher, android.content.pm.PackageManager.MATCH_ALL)
        .mapNotNull { it.activityInfo?.applicationInfo }
    @Suppress("DEPRECATION")
    val fromInstalled = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
    return (fromLauncher + fromInstalled)
        .distinctBy { it.packageName }
        .filter { it.packageName != context.packageName }
        .mapNotNull { info ->
            runCatching {
                InstalledApp(
                    packageName = info.packageName,
                    label = info.loadLabel(pm).toString(),
                    icon = info.loadIcon(pm).toBitmap(size, size)
                )
            }.getOrNull()
        }
        .sortedWith(compareBy<InstalledApp> { it.packageName !in selected }.thenComparator { a, b -> collator.compare(a.label, b.label) })
}
