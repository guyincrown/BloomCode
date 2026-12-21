package com.bloomcode.ide.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bloomcode.ide.hub.HubViewModel
import com.bloomcode.ide.hub.RepoViewModel
import com.bloomcode.ide.hub.ToolsViewModel
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom

private class HubSection(val key: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val HubSections = listOf(
    HubSection("profile", "Profile", Icons.Rounded.AccountCircle),
    HubSection("account", "GitHub", Icons.Rounded.Person),
    HubSection("repos", "Repos", Icons.Rounded.Folder),
    HubSection("actions", "Actions", Icons.Rounded.PlayCircle),
    HubSection("pages", "Pages", Icons.Rounded.Language),
    HubSection("releases", "Releases", Icons.Rounded.NewReleases),
    HubSection("secrets", "Secrets", Icons.Rounded.Lock),
    HubSection("search", "Search", Icons.Rounded.Search),
    HubSection("bot", "Bot", Icons.Rounded.SmartToy),
    HubSection("server", "Server", Icons.Rounded.Dns),
    HubSection("settings", "Hub settings", Icons.Rounded.Tune),
)

@Composable
fun HubScreen(vm: IdeViewModel, inset: Dp, onOpenCode: () -> Unit) {
    // Each profile gets its own Hub state (watched repos, login, notification toggles).
    val profileId by vm.c.profiles.activeId.collectAsState()
    val profiles by vm.c.profiles.profiles.collectAsState()
    val me = profiles.firstOrNull { it.id == profileId } ?: profiles.first()
    val hub: HubViewModel = viewModel(key = "hub-$profileId")
    val tools: ToolsViewModel = viewModel(key = "tools-$profileId")
    val rv: RepoViewModel = viewModel(key = "repo-$profileId")
    var showSwitcher by remember { mutableStateOf(false) }
    var section by rememberSaveable { mutableStateOf("profile") }
    LaunchedEffect(Unit) { hub.refreshProfile() }
    val nav by com.bloomcode.ide.hub.HubNav.request.collectAsState()
    LaunchedEffect(nav) {
        val n = nav ?: return@LaunchedEffect
        if (HubSections.any { it.key == n.section }) section = n.section
        if (n.repo != null) { tools.selectRepo(n.repo); n.runId?.let { tools.openRunLater(it) } }
        com.bloomcode.ide.hub.HubNav.consume()
    }

    if (showSwitcher) ProfileSwitcherSheet(vm, hub, { showSwitcher = false }) { showSwitcher = false; section = "profile" }
    LaunchedEffect(profileId) { hub.reloadAccount() }
    // Another GitHub account (or a sign-out) must never show the previous account's repos, runs or search results.
    LaunchedEffect(hub.login, hub.loggedIn) { val who = hub.login.takeIf { hub.loggedIn }; rv.bindAccount(who); tools.bindAccount(who) }
    // A 401 from any Hub call makes the Hub re-check the saved token and sign out when it is dead.
    LaunchedEffect(rv.error, tools.error) { if (rv.error != null || tools.error != null) hub.refreshProfile() }
    // Discord shows what the user does on THIS Hub page and which GitHub repo it works on. A repo whose visibility is not known yet
    // counts as private, so a name is never sent by mistake.
    val activeRepo: String? = when (section) {
        "repos" -> rv.repo?.fullName
        "actions", "pages", "releases", "secrets" -> tools.repo
        else -> null
    }
    val activeRepoPrivate = activeRepo != null && (if (rv.repo?.fullName == activeRepo) rv.repo?.isPrivate else rv.repos.firstOrNull { it.fullName == activeRepo }?.isPrivate) != false
    LaunchedEffect(section, activeRepo, activeRepoPrivate) {
        com.bloomcode.ide.rpc.RpcManager.post(com.bloomcode.ide.rpc.IdeEvent.HubPageOpened(com.bloomcode.ide.rpc.HubPage.fromKey(section), activeRepo, activeRepoPrivate))
    }
    // Discord can only show images from public URLs, so the small icon on the Profile page is the GitHub avatar.
    LaunchedEffect(hub.login) { com.bloomcode.ide.rpc.RpcAssets.profileImageUrl = hub.login?.takeIf { Regex("[A-Za-z0-9-]{1,39}").matches(it) }?.let { "https://github.com/$it.png?size=128" } }
    Column(Modifier.fillMaxSize()) {
        BloomTopBar("Hub", subtitle = listOfNotNull(me.name, hub.login?.let { "@$it" }).joinToString(" · "), actions = {
            ProfileAvatar(me, 36.dp, Modifier.clickable { showSwitcher = true })
        })
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HubSections.forEach { s -> BloomChip(s.label, section == s.key, { section = s.key }, leading = s.icon) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (section == "profile") ProfileSection(vm, hub, inset)
            else if (section == "account") AccountSection(hub, inset)
            else if (section == "repos") ReposSection(hub, vm, inset, onOpenCode, rv)
            else if (section == "actions") ActionsSection(hub, tools, rv, inset)
            else if (section == "pages") PagesSection(hub, tools, rv, inset)
            else if (section == "releases") ReleasesSection(hub, tools, rv, inset)
            else if (section == "secrets") SecretsSection(hub, tools, rv, inset)
            else if (section == "search") SearchSection(hub, tools, rv, vm, inset, onOpenCode)
            else if (section == "settings") HubSettingsSection(rv, tools, inset)
            else if (section == "bot") BotSection(vm, inset)
            else if (section == "server") ServerSection(vm, inset)
            else EmptyState(Icons.Rounded.Construction, HubSections.first { it.key == section }.label, "This part of the Hub is not built yet. It arrives in the next step.", Modifier.padding(bottom = inset))
        }
    }
}

@Composable
private fun ProfileSwitcherSheet(vm: IdeViewModel, hub: HubViewModel, onDismiss: () -> Unit, onManage: () -> Unit) {
    val profiles by vm.c.profiles.profiles.collectAsState()
    val activeId by vm.c.profiles.activeId.collectAsState()
    BloomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Text("Switch profile", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            SettingsCard {
                profiles.forEach { p ->
                    SettingsRow(Icons.Rounded.Person, p.name, if (p.id == activeId) "Active" else p.googleEmail.ifEmpty { "Local" },
                        onClick = { vm.c.profiles.switchTo(p.id); hub.reloadAccount(); com.bloomcode.ide.rpc.RpcManager.post(com.bloomcode.ide.rpc.IdeEvent.Profile(com.bloomcode.ide.rpc.ProfileAction.Switched)); onDismiss() }, leading = { ProfileAvatar(p, 36.dp) })
                }
                SettingsRow(Icons.Rounded.ManageAccounts, "Manage profiles", null, onClick = onManage)
            }
        }
    }
}

@Composable
private fun AccountSection(hub: HubViewModel, inset: Dp) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var pat by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = inset + 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val device = hub.device
        when {
            hub.loggedIn -> {
                SettingsCard {
                    SettingsRow(Icons.Rounded.Person, hub.login?.let { "@$it" } ?: "Signed in to GitHub", "Used for the Git screen and the Hub")
                    SettingsRow(Icons.AutoMirrored.Rounded.Logout, "Sign out", "Removes the token from this device", onClick = { hub.signOut() })
                }
                Text("The token is stored encrypted with the Android Keystore. It is never written into a project folder, a commit or a backup.",
                    Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
            }
            device != null -> {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Enter this code on GitHub", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
                        Text(device.userCode, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 34.sp, textAlign = TextAlign.Center)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BloomButton("Copy code", { clipboard.setText(AnnotatedString(device.userCode)) }, icon = Icons.Rounded.ContentCopy, secondary = true)
                            BloomButton("Open GitHub", {
                                clipboard.setText(AnnotatedString(device.userCode))
                                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/login/device"))) }
                            }, icon = Icons.AutoMirrored.Rounded.OpenInNew)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                            Text("Waiting for you to approve…", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
                        }
                        BloomButton("Cancel", { hub.cancelLogin() }, secondary = true)
                    }
                }
            }
            else -> {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Sign in with GitHub", style = MaterialTheme.typography.titleMedium)
                        Text("You get a short code, approve it on github.com, and BloomCode receives a token with access to your repos and Actions. No password is typed into the app.",
                            style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                        BloomButton(if (hub.polling) "Starting…" else "Sign in with GitHub", { hub.startLogin() }, enabled = !hub.polling, icon = Icons.AutoMirrored.Rounded.Login)
                    }
                }
                SectionLabel("Or use a personal access token")
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BloomTextField(pat, { pat = it }, placeholder = "ghp_… or github_pat_…", secret = true)
                        BloomButton(if (hub.busy) "Checking…" else "Use token", { hub.signInWithToken(pat); pat = "" }, enabled = pat.isNotBlank() && !hub.busy, secondary = true)
                    }
                }
            }
        }
        hub.error?.let { Text(it, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
    }
}
