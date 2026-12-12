package com.bloomcode.ide.ui

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.BuildConfig
import com.bloomcode.ide.data.UpdateInfo
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom

/** Starts the APK download (system notification, saved in Downloads); falls back to the release page in the browser. */
private fun startDownload(ctx: Context, info: UpdateInfo, toast: (String) -> Unit) {
    val apk = info.apkUrl
    if (apk != null) {
        val ok = runCatching {
            val req = DownloadManager.Request(Uri.parse(apk))
                .setTitle("BloomCode ${info.version}")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "BloomCode-${info.version}.apk")
            (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
        }.isSuccess
        if (ok) { toast("Downloading BloomCode ${info.version}. Tap the notification when it finishes to install."); return }
    }
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.pageUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { toast("Couldn't open the download. Visit the Releases page on GitHub.") }
}

@Composable
fun UpdateSheet(info: UpdateInfo, vm: IdeViewModel) {
    val ctx = LocalContext.current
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
            BloomButton("Update now", { startDownload(ctx, info) { vm.toast(it) }; vm.dismissUpdate() }, Modifier.fillMaxWidth(), Icons.Rounded.Download)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { vm.dismissUpdate() }) { Text("Later", color = Bloom.colors.muted) }
                TextButton(onClick = { vm.skipUpdate() }) { Text("Skip this version", color = Bloom.colors.muted) }
            }
        }
    }
}
