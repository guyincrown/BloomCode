package com.bloomcode.ide.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.ui.IdeViewModel

/** One tap to switch the open project from any screen that works on "the current project" (Git, Terminal). */
@Composable
fun ProjectPicker(vm: IdeViewModel, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val cur = vm.current
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        BloomChip(cur?.name ?: "Select project", false, { open = true }, leading = Icons.Rounded.Folder)
    }
    if (open) BloomSheet({ open = false }) {
        Text("Select project", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        if (vm.projects.isEmpty()) Text("No projects yet. Create or clone one in the Projects tab.", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
        else Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            SettingsCard {
                vm.projects.forEach { p ->
                    SettingsRow(Icons.Rounded.Folder, p.name, if (p.id == cur?.id) "Open now" else null,
                        onClick = { open = false; if (p.id != cur?.id) vm.openProject(p) },
                        trailing = { if (p.id == cur?.id) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) })
                }
            }
        }
    }
}
