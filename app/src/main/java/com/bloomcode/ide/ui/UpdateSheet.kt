package com.bloomcode.ide.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.BuildConfig
import com.bloomcode.ide.data.UpdateInfo
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom

@Composable
fun UpdateSheet(info: UpdateInfo, vm: IdeViewModel) {
    BloomSheet(onDismiss = { vm.dismissUpdate() }) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Update available", style = MaterialTheme.typography.titleLarge)
            val mb = if (info.sizeBytes > 0) "  ·  %.1f MB".format(info.sizeBytes / 1_048_576.0) else ""
            Text("${BuildConfig.VERSION_NAME}  →  ${info.version}$mb", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            if (info.notes.isNotEmpty()) {
                Text("What's new", style = MaterialTheme.typography.labelLarge)
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    Text(info.notes.take(2000), style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
                }
            }
            BloomButton("Update now", { vm.downloadAndInstall(info) }, Modifier.fillMaxWidth(), Icons.Rounded.Download)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { vm.dismissUpdate() }) { Text("Later", color = Bloom.colors.muted) }
                TextButton(onClick = { vm.skipUpdate() }) { Text("Skip this version", color = Bloom.colors.muted) }
            }
        }
    }
}
