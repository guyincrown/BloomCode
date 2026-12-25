@file:OptIn(ExperimentalLayoutApi::class)

package com.bloomcode.ide.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bloomcode.ide.rpc.IdeEvent
import com.bloomcode.ide.rpc.RpcManager
import com.bloomcode.ide.rpc.Section
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.screens.*
import com.bloomcode.ide.ui.theme.LocalMessage
import com.bloomcode.ide.ui.theme.canvasBackdrop

private val Tabs = listOf(
    NavTab("projects", "Projects", Icons.Outlined.Folder, Icons.Rounded.Folder),
    NavTab("code", "Code", Icons.Outlined.Code, Icons.Rounded.Code),
    NavTab("terminal", "Terminal", Icons.Outlined.Terminal, Icons.Rounded.Terminal),
    NavTab("bots", "Bots", Icons.Outlined.SmartToy, Icons.Rounded.SmartToy),
    NavTab("git", "Git", Icons.Outlined.AccountTree, Icons.Rounded.AccountTree),
    NavTab("hub", "Hub", Icons.Outlined.Hub, Icons.Rounded.Hub),
    NavTab("settings", "Settings", Icons.Outlined.Settings, Icons.Rounded.Settings),
)

private fun sectionOf(key: String) = when (key) {
    "projects" -> Section.Projects; "code" -> Section.Code; "terminal" -> Section.Terminal; "bots" -> Section.Bot
    "git" -> Section.Git; "hub" -> Section.Hub; else -> Section.Settings
}

@Composable
fun AppRoot(vm: IdeViewModel = viewModel()) {
    var tab by rememberSaveable { mutableStateOf("projects") }
    // Project folder and start page of the open website preview.
    var preview by remember { mutableStateOf<Pair<java.io.File, String>?>(null) }
    fun runSite(dir: java.io.File) {
        val entry = com.bloomshell.SiteFiles.findEntry(dir)
        if (entry == null) vm.toast("No .html file in this project") else preview = dir to entry
    }
    // BotForge is a portal inside BloomCode: a full-screen layer over the tabs. Leaving it returns to the tab the user came from.
    var forgeOpenState by rememberSaveable { mutableStateOf(com.bloomcode.ide.forge.data.Prefs.settings.value.mode == "forge") }
    val forgeOpen = forgeOpenState
    val setForge: (Boolean) -> Unit = { v -> forgeOpenState = v; com.bloomcode.ide.forge.data.Prefs.update { it.copy(mode = if (v) "forge" else "bloom") } }
    var pendingCommand by remember { mutableStateOf<String?>(null) }
    val snack = remember { SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val festive = com.bloomcode.ide.ui.theme.LocalSettings.current.christmas && Festive.inSeason()
    val festivePrefs = remember { context.getSharedPreferences(Festive.PREFS, 0) }
    var greet by remember { mutableStateOf(Festive.isUpdate(context) && !festivePrefs.getBoolean(Festive.WELCOME_SEEN, false)) }
    val ime = WindowInsets.isImeVisible
    val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(Unit) { vm.messages.collect { snack.showSnackbar(it) } }
    val navRequest by com.bloomcode.ide.hub.HubNav.request.collectAsState()
    LaunchedEffect(navRequest) {
        val n = navRequest ?: return@LaunchedEffect
        if (n.section == "git") { tab = "git"; com.bloomcode.ide.hub.HubNav.consume() } else tab = "hub"
    }
    val importOpen = com.bloomcode.ide.ai.HandoffBus.openRequested
    LaunchedEffect(importOpen) { if (importOpen) tab = "code" }
    LaunchedEffect(Unit) { vm.checkForUpdates() }
    var showWelcome by remember { mutableStateOf(vm.c.profiles.firstRun && !vm.c.backupPrefs.welcomeDone) }
    if (showWelcome) WelcomeSheet(vm) { showWelcome = false }
    // The guided tour (Bloom) runs once for anyone who has not seen it (fresh installs right after the welcome sheet, existing installs on their next launch), and can be replayed from Settings.
    val onboardPrefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("newui", 0)
    var onboard by remember { mutableStateOf(!onboardPrefs.getBoolean("onboarded", false)) }
    var showTutorial by remember { mutableStateOf(!vm.c.backupPrefs.tutorialDone) }
    var tourReturnTab by remember { mutableStateOf("projects") }
    val tourRequest by TourState.request.collectAsState()
    LaunchedEffect(tourRequest) { if (tourRequest) { tourReturnTab = tab; showTutorial = true; TourState.request.value = false } }
    vm.update?.takeIf { vm.showUpdate }?.let { UpdateSheet(it, vm) }
    // The Hub reports its own page (HubScreen), so the tab change itself is only posted for the other tabs.
    LaunchedEffect(tab) { if (tab != "hub") RpcManager.post(IdeEvent.SectionChanged(sectionOf(tab))); if (tab == "terminal") RpcManager.post(IdeEvent.TerminalOpened) }

    fun select(key: String) { tab = key }
    BackHandler(enabled = preview == null && tab != "projects") { tab = "projects" }
    val navScroll = remember { NavScrollTracker() }
    LaunchedEffect(tab) { navScroll.reset() }

    val inset = if (ime) 0.dp else NavBarClearance + navBottom - 0.dp
    CompositionLocalProvider(LocalMessage provides { vm.toast(it) }) {
        // Watches every touch (without consuming it) so Discord only shows "Idle" after a real pause, not while reading or scrolling.
        Box(Modifier.fillMaxSize().canvasBackdrop().nestedScroll(navScroll).pointerInput(Unit) {
            awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); RpcManager.touch() } }
        }) {
            Box(Modifier.fillMaxSize().imePadding()) {
                val animOn = com.bloomcode.ide.ui.theme.LocalSettings.current.animations
                AnimatedContent(tab, transitionSpec = {
                    val dir = if (Tabs.indexOfFirst { it.key == targetState } >= Tabs.indexOfFirst { it.key == initialState }) 1 else -1
                    if (newUi && !animOn) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                    else if (newUi) (fadeIn(tween(180)) + androidx.compose.animation.slideInHorizontally(com.bloomcode.ide.ui.components.BloomMotion.slide()) { dir * it / 6 }) togetherWith fadeOut(tween(100))
                    else if (true) (fadeIn(tween(200)) + androidx.compose.animation.slideInHorizontally(tween(260)) { dir * it / 8 }) togetherWith fadeOut(tween(100))
                    else fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(120))
                }, label = "tab") { t ->
                    Box(Modifier.fillMaxSize()) {
                        // Snow on the home screen only, so it never gets between you and your code.
                        if (t == "projects" && festive) SnowFall(count = 28)
                        when (t) {
                            "projects" -> ProjectsScreen(vm, inset, onOpenForge = { setForge(true) }, onRunSite = { runSite(vm.c.projects.dir(it)) }) { select("code") }
                            "code" -> CodeScreen(
                                vm, inset,
                                onRun = { of ->
                                    val p = vm.current
                                    if (p != null) {
                                        vm.save(of)
                                        pendingCommand = "node '" + of.rel.replace("'", "'\\''") + "'"
                                        select("terminal")
                                    }
                                },
                                onPreview = { of -> vm.saveAllThen { vm.current?.let { preview = vm.c.projects.dir(it) to of.rel } } },
                                onRunSite = { vm.saveAllThen { vm.current?.let { runSite(vm.c.projects.dir(it)) } } },
                                onOpenProjects = { select("projects") },
                            )
                            "bots" -> com.bloomcode.ide.ui.screens.BotsScreen(vm, inset)
                            "terminal" -> TerminalScreen(vm, inset, pendingCommand) { pendingCommand = null }
                            "git" -> GitScreen(vm, inset)
                            "hub" -> HubScreen(vm, inset, { select("code") })
                            else -> SettingsScreen(vm, inset)
                        }
                    }
                }
            }
            AnimatedVisibility(
                !ime && !newUi, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(260)) { it } + fadeIn(tween(200)), exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(120)),
            ) { FloatingNavBar(Tabs, tab, { select(it.key) }, compact = navScroll.compact) }
            if (newUi) NewNavigation(Tabs, tab, { select(it.key) }, showDock = !ime, touring = showTutorial)
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = if (ime) 12.dp else NavBarClearance + navBottom).imePadding()) { data ->
                if (!newUi) androidx.compose.material3.Snackbar(data)
                else {
                    val on = com.bloomcode.ide.ui.theme.LocalSettings.current.animations
                    val pop = remember(data) { androidx.compose.animation.core.Animatable(if (on) 0.8f else 1f) }
                    LaunchedEffect(data) { pop.animateTo(1f, com.bloomcode.ide.ui.components.BloomMotion.Bouncy) }
                    androidx.compose.material3.Snackbar(data, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(50))
                }
            }

            if (newUi && onboard && !showWelcome) com.bloomcode.ide.ui.screens.NewOnboarding(vm) { onboardPrefs.edit().putBoolean("onboarded", true).apply(); onboard = false }
            if (showTutorial && !showWelcome && !(newUi && onboard)) TutorialOverlay(Tabs.map { it.key }, navBottom, { tab = it }) {
                vm.c.backupPrefs.tutorialDone = true; showTutorial = false; tab = tourReturnTab
            }

            AnimatedVisibility(forgeOpen, enter = fadeIn(tween(200)), exit = fadeOut(tween(140))) {
                com.bloomcode.ide.forge.ui.ForgePortal(
                    vm = vm,
                    onExit = { setForge(false); vm.reloadProjects(); RpcManager.post(IdeEvent.SectionChanged(sectionOf(tab))) },
                    onOpenInCode = { id, rel -> setForge(false); vm.openBotProject(id, rel); select("code") },
                    onOpenTerminal = { id -> setForge(false); vm.openBotProject(id, null); select("terminal") },
                )
            }

            // Once, on the first launch after an update, after the welcome sheet and the tour are out of the way.
            if (greet && festive && !showWelcome && !(newUi && onboard) && !showTutorial && !vm.showUpdate && vm.projectsLoaded && preview == null) {
                ChristmasWelcome(
                    name = remember { vm.c.secrets.githubLogin() },
                    onSeen = { festivePrefs.edit().putBoolean(Festive.WELCOME_SEEN, true).apply() },
                    onMakeCard = {
                        val taken = vm.projects.map { it.name.lowercase() }.toSet()
                        val name = generateSequence(1) { it + 1 }.map { if (it == 1) "Christmas card" else "Christmas card $it" }.first { it.lowercase() !in taken }
                        setForge(false)
                        vm.createProject(name, "christmas") { select("code") }
                    },
                    onClose = { greet = false },
                )
            }

            val shown = preview
            AnimatedVisibility(shown != null, enter = fadeIn(tween(180)), exit = fadeOut(tween(120))) {
                if (shown != null) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    PreviewScreen(shown.first, shown.second) { preview = null }
                }
            }
        }
    }
}
