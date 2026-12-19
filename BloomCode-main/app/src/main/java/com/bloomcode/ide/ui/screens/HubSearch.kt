package com.bloomcode.ide.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.hub.HubViewModel
import com.bloomcode.ide.hub.RepoViewModel
import com.bloomcode.ide.hub.ToolsViewModel
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom

/** Code search across all of the signed-in user's repositories. A tap opens the file in the remote editor at the first matching line. */
@Composable
fun SearchSection(hub: HubViewModel, tools: ToolsViewModel, rv: RepoViewModel, vm: IdeViewModel, inset: Dp, onOpenCode: () -> Unit) {
    if (!hub.loggedIn) {
        EmptyState(Icons.Rounded.Lock, "Sign in first", "Open the GitHub tab and sign in.", Modifier.padding(bottom = inset), mood = com.bloomcode.ide.ui.components.BloomMood.Wave)
        return
    }
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            BloomTextField(query, { query = it }, placeholder = "Search code in all your repos", leading = Icons.Rounded.Search, imeAction = ImeAction.Search, onImeAction = { tools.search(query) })
        }
        ToolMessages(tools)
        rv.error?.let { Text(it, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        when {
            tools.searching || rv.loading -> LoadingState()
            tools.hits.isEmpty() -> Text(
                if (tools.searched) "No matches. GitHub only searches the default branch of each repo." else "GitHub code search covers the default branch of every repository you own. Limit: about 10 searches a minute.",
                Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted,
            )
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = inset + 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tools.hits, key = { it.repo + "/" + it.path }) { h ->
                    SettingsCard {
                        SettingsRow(Icons.Rounded.Description, h.path.substringAfterLast('/'), h.repo + " · " + h.path + (if (h.snippet.isNotEmpty()) "\n" + h.snippet else ""),
                            onClick = { rv.openHit(h) { f, label, text, line -> if (vm.openExternal(f, label, text, line)) onOpenCode() } })
                    }
                }
            }
        }
    }
}
