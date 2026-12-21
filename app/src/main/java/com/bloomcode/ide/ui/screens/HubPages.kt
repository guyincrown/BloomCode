package com.bloomcode.ide.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.hub.HubViewModel
import com.bloomcode.ide.hub.RepoViewModel
import com.bloomcode.ide.hub.ToolsViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom

private fun openUrl(ctx: android.content.Context, url: String) {
    if (url.startsWith("https://")) runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

// ---------------------------------------------------------------- Pages

@Composable
fun PagesSection(hub: HubViewModel, tools: ToolsViewModel, rv: RepoViewModel, inset: Dp) {
    RepoScope(hub, tools, rv, inset) { repo ->
        LaunchedEffect(repo) { tools.loadPages() }
        val ctx = LocalContext.current
        val clipboard = LocalClipboardManager.current
        val p = tools.pages
        val defaultBranch = rv.repos.firstOrNull { it.fullName == repo }?.defaultBranch ?: "main"
        var confirmOff by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = inset + 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolMessages(tools)
            if (p == null) {
                if (tools.loading) LoadingState(Modifier.height(120.dp))
            } else if (!p.enabled) {
                var branch by remember(repo) { mutableStateOf(defaultBranch) }
                var folder by remember { mutableStateOf("/") }
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Pages is off for this repository", style = MaterialTheme.typography.titleMedium)
                        Text("Publish a branch as a website at ${repo.substringBefore('/')}.github.io.", style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                        BloomTextField(branch, { branch = it }, placeholder = "Branch")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BloomChip("/ (root)", folder == "/", { folder = "/" }, leading = Icons.Rounded.Folder)
                            BloomChip("/docs", folder == "/docs", { folder = "/docs" }, leading = Icons.Rounded.Folder)
                        }
                        BloomButton("Enable Pages", { tools.enablePages(branch, folder) }, icon = Icons.Rounded.Language, enabled = branch.isNotBlank() && !tools.busy)
                    }
                }
            } else {
                SettingsCard {
                    SettingsRow(Icons.Rounded.Language, p.url.ifEmpty { "Pages is on" }, "Status: ${p.status.ifEmpty { "unknown" }} · Source: ${p.branch}${p.path}",
                        onClick = if (p.url.isNotEmpty()) ({ openUrl(ctx, p.url) }) else null,
                        trailing = if (p.url.isNotEmpty()) ({ BloomIconButton(Icons.Rounded.ContentCopy, "Copy address", { clipboard.setText(AnnotatedString(p.url)) }, filled = false, size = 36.dp) }) else null)
                    SettingsRow(Icons.Rounded.Refresh, "Latest build", tools.pagesBuild.ifEmpty { "No build yet" } + " · tap to refresh", onClick = { tools.loadPages() })
                }

                SectionLabel("Custom domain")
                var domain by remember(p.cname) { mutableStateOf(p.cname) }
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        BloomTextField(domain, { domain = it }, placeholder = "www.example.com")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BloomButton("Save domain", { tools.setCname(domain) }, enabled = domain.trim() != p.cname && !tools.busy)
                            if (p.cname.isNotEmpty()) BloomButton("Remove", { domain = ""; tools.setCname("") }, secondary = true, destructive = true, enabled = !tools.busy)
                        }
                        Text("Add these records at your domain provider. Changes can take from minutes to a day to spread.", style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                        val owner = repo.substringBefore('/')
                        Text(
                            "Apex domain (example.com): four A records\n  185.199.108.153\n  185.199.109.153\n  185.199.110.153\n  185.199.111.153\n\n" +
                                "Subdomain (www.example.com): one CNAME record\n  www  ->  $owner.github.io",
                            fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                SettingsCard {
                    SwitchRow(Icons.Rounded.Lock, "Enforce HTTPS", "Certificate: ${p.certState.ifEmpty { "none yet" }}. GitHub only allows this once the certificate is ready.", p.httpsEnforced, { tools.setHttps(it) }, enabled = !tools.busy)
                }
                BloomButton("Turn Pages off", { confirmOff = true }, Modifier.padding(horizontal = 16.dp), icon = Icons.Rounded.Delete, secondary = true, destructive = true, enabled = !tools.busy)
            }
        }
        if (confirmOff) ConfirmDialog("Turn Pages off?", "The website goes offline. The files stay in the repository.", "Turn off", { confirmOff = false; tools.disablePages() }, { confirmOff = false }, destructive = true)
    }
}

// ---------------------------------------------------------------- Releases

@Composable
fun ReleasesSection(hub: HubViewModel, tools: ToolsViewModel, rv: RepoViewModel, inset: Dp) {
    RepoScope(hub, tools, rv, inset) { repo ->
        val ctx = LocalContext.current
        val defaultBranch = rv.repos.firstOrNull { it.fullName == repo }?.defaultBranch ?: "main"
        var tag by remember(repo) { mutableStateOf("") }
        var name by remember(repo) { mutableStateOf("") }
        var notes by remember(repo) { mutableStateOf("") }
        var auto by remember(repo) { mutableStateOf(true) }
        var pre by remember(repo) { mutableStateOf(false) }
        var target by remember(repo) { mutableStateOf(defaultBranch) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = inset + 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("New release", style = MaterialTheme.typography.titleMedium)
                    BloomTextField(tag, { tag = it }, placeholder = "Tag (v1.0.0)", monospace = true)
                    BloomTextField(name, { name = it }, placeholder = "Release title (optional)")
                    BloomTextField(notes, { notes = it }, placeholder = "Release notes", singleLine = false, minLines = 3)
                    SwitchRow(Icons.Rounded.AutoAwesome, "Generate notes automatically", "GitHub lists the merged changes since the last release", auto, { auto = it })
                    SwitchRow(Icons.Rounded.Science, "Pre-release", "Marked as not production-ready", pre, { pre = it })
                    BloomTextField(target, { target = it }, placeholder = "Target branch")
                    BloomButton(if (tools.busy) "Creating…" else "Create release", { tools.createRelease(tag, name, notes, auto, pre, target) }, Modifier.fillMaxWidth(), Icons.Rounded.NewReleases, enabled = tag.isNotBlank() && target.isNotBlank() && !tools.busy)
                }
            }
            ToolMessages(tools)
            tools.releaseUrl?.let { url ->
                SettingsCard { SettingsRow(Icons.AutoMirrored.Rounded.OpenInNew, "Open the release on GitHub", url, onClick = { openUrl(ctx, url) }) }
            }
        }
    }
}

// ---------------------------------------------------------------- Secrets

@Composable
fun SecretsSection(hub: HubViewModel, tools: ToolsViewModel, rv: RepoViewModel, inset: Dp) {
    RepoScope(hub, tools, rv, inset) { repo ->
        LaunchedEffect(repo) { tools.loadSecrets() }
        var adding by remember { mutableStateOf(false) }
        var deleting by remember { mutableStateOf<String?>(null) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = inset + 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "head") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Actions secrets are encrypted on this device with the repository's public key before they are uploaded. GitHub never returns a value, so existing values cannot be shown.",
                        style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted, modifier = Modifier.padding(horizontal = 8.dp))
                    BloomButton("Add or update a secret", { adding = true }, icon = Icons.Rounded.Add, enabled = !tools.busy)
                    ToolMessages(tools)
                    if (tools.loading && tools.secrets.isEmpty()) LoadingState(Modifier.height(100.dp))
                    else if (tools.secrets.isEmpty() && tools.error == null) Text("No secrets yet.", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
                }
            }
            items(tools.secrets, key = { it }) { n ->
                SettingsCard {
                    SettingsRow(Icons.Rounded.Lock, n, "Value hidden",
                        trailing = { BloomIconButton(Icons.Rounded.Delete, "Delete $n", { deleting = n }, filled = false, size = 36.dp, tint = MaterialTheme.colorScheme.error) })
                }
            }
        }
        if (adding) SecretSheet(onDismiss = { adding = false }, onSave = { n, v -> adding = false; tools.saveSecret(n, v) })
        deleting?.let { n -> ConfirmDialog("Delete $n?", "Workflows that use it will fail until you add it again.", "Delete", { deleting = null; tools.deleteSecret(n) }, { deleting = null }, destructive = true) }
    }
}

@Composable
private fun SecretSheet(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    BloomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Add or update a secret", style = MaterialTheme.typography.titleLarge)
            BloomTextField(name, { name = it.uppercase() }, placeholder = "SECRET_NAME", monospace = true)
            BloomTextField(value, { value = it }, placeholder = "Value", secret = true)
            Text("Using an existing name replaces its value.", style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
            BloomButton("Encrypt and save", { onSave(name.trim(), value) }, Modifier.fillMaxWidth(), Icons.Rounded.Lock, enabled = name.isNotBlank() && value.isNotEmpty())
        }
    }
}
