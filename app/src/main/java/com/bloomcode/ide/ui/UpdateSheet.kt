package com.bloomcode.ide.ui

import com.bloomcode.ide.ui.components.BloomAlert
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.BuildConfig
import com.bloomcode.ide.data.UpdateInfo
import com.bloomcode.ide.ui.theme.Bloom

@Composable
fun UpdateSheet(info: UpdateInfo, vm: IdeViewModel) {
    BloomAlert(
        onDismissRequest = { vm.dismissUpdate() },
        icon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("A new BloomCode update is here!") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val mb = if (info.sizeBytes > 0) " · %.1f MB".format(info.sizeBytes / 1_048_576.0) else ""
                Text("Version ${info.version} is ready to download.", style = MaterialTheme.typography.bodyMedium)
                Text("${BuildConfig.VERSION_NAME}  →  ${info.version}$mb", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
                if (info.notes.isNotEmpty()) {
                    Text("WHAT'S NEW", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
                        Text(info.notes.take(2000), style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { vm.downloadAndInstall(info) }) {
                Icon(Icons.Rounded.Download, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Download it")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.dismissUpdate() }) { Text("Later") }
                TextButton(onClick = { vm.skipUpdate() }) { Text("Skip") }
            }
        }
    )
}
