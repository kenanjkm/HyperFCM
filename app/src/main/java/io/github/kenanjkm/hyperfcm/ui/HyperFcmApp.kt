package io.github.kenanjkm.hyperfcm.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.kenanjkm.hyperfcm.InstalledApp
import io.github.kenanjkm.hyperfcm.ModuleConfig
import io.github.kenanjkm.hyperfcm.ModuleUiState
import io.github.kenanjkm.hyperfcm.R
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun HyperFcmTheme(content: @Composable () -> Unit) {
    val controller = remember { ThemeController(ColorSchemeMode.System) }
    MiuixTheme(controller = controller, content = content)
}

private enum class MainTab(@StringRes val label: Int) {
    STATUS(R.string.tab_status),
    APPS(R.string.tab_apps),
    SETTINGS(R.string.tab_settings)
}

/** Second-level pages; they cover the tabs and close with back. */
private enum class SubPage { HOOKS, ADVANCED }

/** Space the floating navigation bar takes above the system navigation inset. */
private val NavigationBarSpace = 88.dp

@Composable
fun HyperFcmApp(
    state: ModuleUiState,
    apps: List<InstalledApp>,
    versionName: String,
    launcherIconHidden: Boolean,
    onConfigChange: (ModuleConfig) -> Unit,
    onLauncherIconHiddenChange: (Boolean) -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenProject: () -> Unit,
    onReloadApps: () -> Unit,
    appListGeneration: Int,
    onRefreshStatus: () -> Unit,
    onLeaveSafeMode: () -> Unit,
    onOpenNotificationSettings: (String) -> Unit,
    onShareReport: () -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { MainTab.entries.size })
    val scope = rememberCoroutineScope()
    val appListSession = remember(pagerState.settledPage) { AppListSession() }
    var subPage by rememberSaveable { mutableStateOf<SubPage?>(null) }
    // Keeps the content in place while the page slides out.
    val shownSubPage = remember { mutableStateOf(SubPage.HOOKS) }
    subPage?.let { shownSubPage.value = it }
    val goTo: (MainTab) -> Unit = { tab -> scope.launch { pagerState.animateScrollToPage(tab.ordinal) } }
    val backdrop = rememberLayerBackdrop()
    val systemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    BackHandler(enabled = subPage != null) { subPage = null }

    Scaffold { _ ->
        Box(Modifier.fillMaxSize()) {
            Box(if (subPage != null) Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)
                        .background(MiuixTheme.colorScheme.surface),
                    beyondViewportPageCount = 1
                ) { page ->
                    val bottom = systemBottom + NavigationBarSpace
                    when (MainTab.entries[page]) {
                        MainTab.STATUS -> StatusPage(
                            bottomPadding = bottom,
                            state = state,
                            apps = apps,
                            versionName = versionName,
                            onOpenApps = { goTo(MainTab.APPS) },
                            onOpenSettings = { goTo(MainTab.SETTINGS) },
                            onOpenHooks = { subPage = SubPage.HOOKS },
                            onRefreshStatus = onRefreshStatus,
                            onLeaveSafeMode = onLeaveSafeMode,
                            onShareReport = onShareReport
                        )
                        MainTab.APPS -> AppsPage(
                            bottomPadding = bottom,
                            session = appListSession,
                            state = state,
                            apps = apps,
                            onConfigChange = {
                                appListSession.onUserEdit()
                                onConfigChange(it)
                            },
                            onReloadApps = onReloadApps,
                            onOpenNotificationSettings = onOpenNotificationSettings
                        )
                        MainTab.SETTINGS -> SettingsPage(
                            bottomPadding = bottom,
                            config = state.config,
                            onConfigChange = onConfigChange,
                            onOpenAdvanced = { subPage = SubPage.ADVANCED }
                        )
                    }
                }
                val icons = remember {
                    listOf(MiuixIcons.Symbol.Notifications, MiuixIcons.Symbol.ListView, MiuixIcons.Symbol.Settings)
                        .map { it.toImageVector() }
                }
                GlassNavigationBar(
                    items = MainTab.entries.mapIndexed { index, tab ->
                        GlassNavigationItem(icons[index], label = stringResource(tab.label))
                    },
                    selectedIndex = pagerState.targetPage,
                    onSelect = { goTo(MainTab.entries[it]) },
                    backdrop = backdrop,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp).padding(bottom = 12.dp)
                )
            }
            AnimatedVisibility(
                visible = subPage != null,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut()
            ) {
                // Touches must not reach the tabs underneath.
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
                    when (shownSubPage.value) {
                        SubPage.HOOKS -> HooksPage(
                            bottomPadding = systemBottom,
                            report = state.hookReport,
                            onBack = { subPage = null },
                            onShareReport = onShareReport
                        )
                        SubPage.ADVANCED -> AdvancedPage(
                            bottomPadding = systemBottom,
                            config = state.config,
                            versionName = versionName,
                            appListGeneration = appListGeneration,
                            launcherIconHidden = launcherIconHidden,
                            onConfigChange = onConfigChange,
                            onLauncherIconHiddenChange = onLauncherIconHiddenChange,
                            onOpenDiagnostics = onOpenDiagnostics,
                            onOpenProject = onOpenProject,
                            onShareReport = onShareReport,
                            onBack = { subPage = null }
                        )
                    }
                }
            }
        }
    }
}

/** One page: collapsing miuix top bar over a lazy list with the HyperOS overscroll feel. */
@Composable
internal fun Page(
    title: String,
    bottomPadding: Dp,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    header: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit
) {
    val scrollBehavior = MiuixScrollBehavior()
    Scaffold(
        topBar = {
            TopAppBar(
                title = title,
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = stringResource(R.string.back),
                            tint = MiuixTheme.colorScheme.onSurface
                        )
                    }
                },
                actions = actions,
                scrollBehavior = scrollBehavior,
                bottomContent = { header?.invoke() }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                bottom = bottomPadding + 16.dp
            ),
            content = content
        )
    }
}

internal val CardModifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)
