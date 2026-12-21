@file:OptIn(ExperimentalLayoutApi::class)

package com.bloomcode.ide.forge.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import com.bloomcode.ide.forge.data.Prefs
import com.bloomcode.ide.forge.data.Store
import com.bloomcode.ide.forge.ui.components.FloatingNavBar
import com.bloomcode.ide.forge.ui.components.NavTab
import com.bloomcode.ide.forge.ui.screens.BotsScreen
import com.bloomcode.ide.forge.ui.screens.DesignEditorScreen
import com.bloomcode.ide.forge.ui.screens.FlowEditorScreen
import com.bloomcode.ide.forge.ui.screens.ForgeAboutScreen
import com.bloomcode.ide.forge.ui.screens.ForgeLiveScreen
import com.bloomcode.ide.forge.ui.screens.ForgeSettingsScreen
import com.bloomcode.ide.forge.ui.screens.ProjectScreen
import com.bloomcode.ide.forge.ui.screens.StudioScreen
import com.bloomcode.ide.forge.ui.theme.ForgeColors
import com.bloomcode.ide.forge.ui.theme.LocalForgeColors
import com.bloomcode.ide.forge.ui.theme.LocalIsDark
import com.bloomcode.ide.forge.ui.theme.LocalSettings
import com.bloomcode.ide.forge.workspace.Sync
import com.bloomcode.ide.ui.theme.canvasBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Tabs = listOf(
    NavTab("bots", "Projects", Icons.Outlined.SmartToy, Icons.Rounded.SmartToy),
    NavTab("studio", "Studio", Icons.Outlined.Palette, Icons.Rounded.Palette),
    NavTab("live", "Live", Icons.Outlined.Cloud, Icons.Rounded.Cloud),
    NavTab("settings", "Settings", Icons.Outlined.Settings, Icons.Rounded.Settings),
)

private fun depth(r: Route): Int = when (r) { is Route.Bot, is Route.Design, Route.About -> 1; is Route.Flow -> 2; else -> 0 }

private fun tabKey(r: Route): String? = when (r) { Route.Bots -> "bots"; Route.Studio -> "studio"; Route.Live -> "live"; Route.Settings -> "settings"; else -> null }

/**
 * BotForge as a portal inside BloomCode: the visual bot builder (flows, Studio, designs) with its own look. It has no code editor of
 * its own; "Edit files" hands the project to BloomCode's editor. Leaving the portal returns to BloomCode.
 */
@Composable
fun ForgePortal(vm: com.bloomcode.ide.ui.IdeViewModel, onExit: () -> Unit, onOpenInCode: (botId: String, rel: String?) -> Unit, onOpenTerminal: (botId: String) -> Unit) {
    val stored by Prefs.settings.collectAsState()
    // One look for the whole app: the portal uses the theme mode, accent, black background and animation choices from BloomCode's Settings.
    val bloom = com.bloomcode.ide.ui.theme.LocalSettings.current
    val settings = remember(stored, bloom.themeMode, bloom.accent, bloom.amoled, bloom.animations) {
        stored.copy(
            theme = when (bloom.themeMode) { 1 -> 0; 2 -> 1; else -> 2 },
            accent = (bloom.accent + 1).coerceIn(0, com.bloomcode.ide.forge.ui.theme.Accents.lastIndex),
            blackBackground = bloom.amoled, animations = bloom.animations,
        )
    }
    val code by rememberUpdatedState(onOpenInCode)
    val terminal by rememberUpdatedState(onOpenTerminal)
    val exit by rememberUpdatedState(onExit)
    DisposableEffect(Unit) {
        ForgeHost.exit = { exit() }
        ForgeHost.openInCode = { id, rel -> Sync.flush(); code(id, rel) }
        ForgeHost.openTerminal = { id -> Sync.flush(); terminal(id) }
        onDispose { ForgeHost.exit = { }; ForgeHost.openInCode = { _, _ -> }; ForgeHost.openTerminal = { _ -> } }
    }
    // Projects can be deleted, or their files edited, in BloomCode while the portal is closed: read the folders back in.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            Store.pruneWithoutFolder()
            for (b in Store.bots.value) Sync.reconcile(b.id)
        }
    }
    val b = com.bloomcode.ide.ui.theme.Bloom.colors
    val colors = remember(b) { ForgeColors(b.field, b.fieldFocused, b.tile, b.tileHigh, b.divider, b.muted, b.placeholder, b.chrome, b.chromeOutline, b.chromeHighlight, b.scrim, b.success, b.warning) }
    // No theme of its own: everything under the portal is BloomCode's MaterialTheme, so colours, type and shapes are identical.
    CompositionLocalProvider(LocalSettings provides settings, LocalForgeColors provides colors, LocalIsDark provides com.bloomcode.ide.ui.theme.LocalIsDark.current) { PortalContent(vm, onExit) }
}

@Composable
private fun PortalContent(vm: com.bloomcode.ide.ui.IdeViewModel, onExit: () -> Unit) {
    val route = Nav.current
    val animations = LocalSettings.current.animations
    val ime = WindowInsets.isImeVisible
    val navScroll = remember { com.bloomcode.ide.ui.components.NavScrollTracker() }
    LaunchedEffect(route) { navScroll.reset() }
    BackHandler {
        when {
            Nav.stack.size > 1 -> Nav.pop()
            route != Route.Bots -> Nav.tab(Route.Bots)
            else -> onExit()
        }
    }
    // Swallows taps on empty areas so they never reach BloomCode underneath.
    // Swipe anywhere: on a pushed page a right swipe goes back; on a main tab, left and right swipes move between tabs.
    val tabOrder = listOf(Route.Bots, Route.Studio, Route.Live, Route.Settings)
    Box(
        Modifier.fillMaxSize().canvasBackdrop().nestedScroll(navScroll).pointerInput(Unit) { detectTapGestures { } }
            .pointerInput(route) {
                var dx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f },
                    onHorizontalDrag = { _, d -> dx += d },
                    onDragEnd = {
                        val threshold = 110.dp.toPx()
                        if (Nav.stack.size > 1) { if (dx > threshold) Nav.pop() }
                        else {
                            val i = tabOrder.indexOf(route)
                            if (i >= 0 && dx < -threshold && i < tabOrder.lastIndex) Nav.tab(tabOrder[i + 1])
                            else if (i >= 0 && dx > threshold && i > 0) Nav.tab(tabOrder[i - 1])
                        }
                    },
                )
            }.imePadding(),
    ) {
        AnimatedContent(
            targetState = route,
            transitionSpec = {
                val ease = CubicBezierEasing(0.2f, 0f, 0f, 1f)
                val d0 = depth(initialState); val d1 = depth(targetState)
                if (!animations) EnterTransition.None togetherWith ExitTransition.None
                else when {
                    d1 > d0 -> (fadeIn(tween(320, 60, ease)) + slideInHorizontally(tween(380, easing = ease)) { it / 8 }) togetherWith
                        (fadeOut(tween(150)) + slideOutHorizontally(tween(380, easing = ease)) { -it / 12 })
                    d1 < d0 -> (fadeIn(tween(320, 60, ease)) + slideInHorizontally(tween(380, easing = ease)) { -it / 12 }) togetherWith
                        (fadeOut(tween(150)) + slideOutHorizontally(tween(380, easing = ease)) { it / 8 })
                    else -> (fadeIn(tween(300, 70, ease)) + scaleIn(tween(340, easing = ease), 0.975f)) togetherWith fadeOut(tween(130))
                }
            },
            label = "forge-route",
        ) { r ->
            when (r) {
                Route.Bots -> BotsScreen()
                Route.Studio -> StudioScreen()
                Route.Live -> ForgeLiveScreen(vm)
                Route.Settings -> ForgeSettingsScreen(vm)
                Route.About -> ForgeAboutScreen()
                is Route.Bot -> ProjectScreen(r.id)
                is Route.Flow -> FlowEditorScreen(r.botId, r.flowId)
                is Route.Design -> DesignEditorScreen(r.id)
            }
        }
        if (tabKey(route) != null) {
            val pick: (NavTab) -> Unit = { tab ->
                when (tab.key) { "studio" -> Nav.tab(Route.Studio); "live" -> Nav.tab(Route.Live); "settings" -> Nav.tab(Route.Settings); else -> Nav.tab(Route.Bots) }
            }
            if (com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW)
                com.bloomcode.ide.ui.components.NewNavigation(
                    Tabs.map { com.bloomcode.ide.ui.components.NavTab(it.key, it.label, it.icon, it.selectedIcon) },
                    tabKey(route), { t -> pick(Tabs.first { it.key == t.key }) }, showDock = !ime,
                )
            else if (!ime) FloatingNavBar(Tabs, tabKey(route), pick, Modifier.align(Alignment.BottomCenter), compact = navScroll.compact)
        }
    }
}
