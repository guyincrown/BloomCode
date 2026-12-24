package com.bloomcode.ide.ui.screens

import com.bloomcode.ide.ui.components.BloomIconButton
import com.bloomcode.ide.ui.FileBadge
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.Icons
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.ui.components.BloomButton
import com.bloomcode.ide.ui.components.BloomTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

/** File manager for one bot: browse, upload (zips are unpacked), create, edit and delete. */
@Composable
fun BotFiles(root: File) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var dir by remember(root) { mutableStateOf(root) }
    var version by remember { mutableStateOf(0) }
    var name by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<File?>(null) }
    var text by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<File?>(null) }
    var message by remember { mutableStateOf("") }
    val files = remember(dir, version) { dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })).orEmpty() }

    /** A child of the open folder, or null if the name would leave the project. */
    fun child(n: String): File? = File(dir, n).takeIf { n.isNotBlank() && it.canonicalPath.startsWith(root.canonicalPath + File.separator) }

    val upload = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            message = "Uploading…"
            message = withContext(Dispatchers.IO) {
                runCatching {
                    var file = "upload"
                    ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) file = it.getString(0) }
                    ctx.contentResolver.openInputStream(uri)!!.use { input ->
                        if (file.endsWith(".zip", true)) ZipInputStream(input).use { zip ->
                            generateSequence { zip.nextEntry }.forEach { e ->
                                val out = child(e.name) ?: return@forEach
                                if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { zip.copyTo(it) } }
                            }
                        } else (child(File(file).name) ?: error("Bad file name")).outputStream().use { input.copyTo(it) }
                    }
                    "Uploaded $file"
                }.getOrElse { "Upload failed: ${it.message}" }
            }
            version++
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("/app" + dir.path.removePrefix(root.path), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BloomButton("Upload", { upload.launch("*/*") })
            if (dir != root) BloomButton("Back", { dir = dir.parentFile ?: root }, secondary = true)
        }
        BloomTextField(name, { name = it }, Modifier.fillMaxWidth(), placeholder = "New file or folder name")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BloomButton("New file", { child(name)?.let { it.createNewFile(); name = ""; version++ } }, secondary = true)
            BloomButton("New folder", { child(name)?.let { it.mkdirs(); name = ""; version++ } }, secondary = true)
        }
        if (message.isNotEmpty()) Text(message)
        files.forEach { f ->
            Row(Modifier.fillMaxWidth().clickable {
                if (f.isDirectory) dir = f
                else if (f.length() > 200_000) message = "Too big to edit here"
                else { text = f.readText(); if ('\u0000' in text || '\uFFFD' in text) message = "Not a text file" else editing = f }
            }, verticalAlignment = Alignment.CenterVertically) {
                if (f.isDirectory) Icon(Icons.Rounded.Folder, "Folder", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                else FileBadge(f.name, 24.dp)
                Text(f.name, Modifier.weight(1f).padding(start = 12.dp))
                BloomIconButton(Icons.Rounded.Delete, "Delete ${f.name}", { deleting = f }, size = 40.dp)
            }
        }
    }

    editing?.let { f ->
        AlertDialog(onDismissRequest = { editing = null }, title = { Text(f.name) },
            text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().height(360.dp)) },
            confirmButton = { TextButton({ f.writeText(text); editing = null; message = "Saved. Restart the bot to apply." }) { Text("Save") } },
            dismissButton = { TextButton({ editing = null }) { Text("Cancel") } })
    }
    deleting?.let { f ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${f.name}?") },
            confirmButton = { TextButton({ f.deleteRecursively(); deleting = null; version++ }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
    }
}
