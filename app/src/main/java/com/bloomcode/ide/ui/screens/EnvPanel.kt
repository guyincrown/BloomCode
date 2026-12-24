package com.bloomcode.ide.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.data.EnvFile
import com.bloomcode.ide.data.EnvStore
import com.bloomcode.ide.ui.components.BloomButton
import com.bloomcode.ide.ui.components.BloomChip
import com.bloomcode.ide.ui.components.BloomIconButton
import com.bloomcode.ide.ui.components.BloomTextField
import com.bloomcode.ide.ui.theme.Bloom
import java.io.File

/** Picks the project's env file and adds, edits and deletes its variables. Every change is saved at once. */
@Composable
fun EnvPanel(projectId: String, root: File, onChanged: () -> Unit = {}) {
    val ctx = LocalContext.current
    var version by remember(projectId) { mutableStateOf(0) }
    var name by remember(projectId) { mutableStateOf(EnvStore.selected(ctx, projectId)) }
    val text = remember(projectId, name, version) { EnvStore.read(root, name) }
    val files = remember(projectId, name, version) { (EnvStore.candidates(root) + ".env" + name).distinct().sorted() }
    val entries = remember(text) { EnvFile.entries(text.orEmpty()).associateBy { it.key }.values.toList() }
    var key by remember(projectId, name) { mutableStateOf("") }
    var value by remember(projectId, name) { mutableStateOf("") }
    var editing by remember(projectId, name) { mutableStateOf<String?>(null) }
    var shown by remember(projectId, name) { mutableStateOf(setOf<String>()) }
    var newName by remember(projectId) { mutableStateOf<String?>(null) }
    var error by remember(projectId, name) { mutableStateOf("") }

    fun choose(n: String) { EnvStore.select(ctx, projectId, n); name = n; version++; onChanged() }
    fun save(change: (String) -> String): Boolean {
        // Read again before changing: the editor or a terminal command may have touched the file.
        val now = EnvStore.read(root, name)
        if (now == null) { error = "$name is too large to edit here"; return false }
        return try { EnvStore.write(root, name, change(now)); error = ""; version++; onChanged(); true }
        catch (e: Exception) { error = "Could not save $name: ${e.message}"; false }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val result = runCatching { importEnv(ctx, uri, root) }
            result.onSuccess { choose(it) }.onFailure { error = "Could not import: ${it.message}" }
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Environment variables", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            files.forEach { f -> BloomChip(f, f == name, { choose(f) }) }
            BloomChip("New file", false, { newName = if (newName == null) "" else null }, leading = Icons.Rounded.Add)
            BloomChip("Import", false, { importer.launch(arrayOf("*/*")) }, leading = Icons.Rounded.UploadFile)
        }
        newName?.let { n ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BloomTextField(n, { newName = it.trim() }, Modifier.weight(1f), placeholder = ".env.production", monospace = true)
                BloomButton("Create", {
                    if (!EnvFile.isEnvName(n) || '/' in n) error = "Use a name like .env, .env.local or prod.env"
                    else runCatching { if (!File(root, n).exists()) EnvStore.write(root, n, "") }
                        .onSuccess { newName = null; choose(n) }.onFailure { error = "Could not create $n: ${it.message}" }
                    Unit
                })
            }
        }
        if (text == null) Text("$name is too large to edit here.", color = MaterialTheme.colorScheme.error)
        else if (entries.isEmpty()) Text("No variables in $name yet. Add one below.", color = Bloom.colors.muted)
        entries.forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(e.key, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelLarge)
                    Text(
                        if (e.key in shown) e.value.ifEmpty { "(empty)" } else "••••••", fontFamily = FontFamily.Monospace,
                        color = Bloom.colors.muted, maxLines = if (e.key in shown) 4 else 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                BloomIconButton(
                    if (e.key in shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Show or hide ${e.key}",
                    { shown = if (e.key in shown) shown - e.key else shown + e.key }, size = 36.dp,
                )
                BloomIconButton(Icons.Rounded.Edit, "Edit ${e.key}", { editing = e.key; key = e.key; value = e.value }, size = 36.dp)
                BloomIconButton(Icons.Rounded.Delete, "Delete ${e.key}", {
                    if (save { EnvFile.remove(it, e.key) } && editing == e.key) { editing = null; key = ""; value = "" }
                }, size = 36.dp)
            }
        }
        if (entries.none { it.key == "DISCORD_TOKEN" } && key.isEmpty()) BloomChip("Add DISCORD_TOKEN", false, { key = "DISCORD_TOKEN" })
        BloomTextField(key, { key = it.trim() }, Modifier.fillMaxWidth(), placeholder = "Name, for example API_KEY", monospace = true)
        // Multi-line so values such as private keys keep their line breaks when edited.
        BloomTextField(value, { value = it }, Modifier.fillMaxWidth(), placeholder = "Value", singleLine = false, monospace = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BloomButton(if (editing == null) "Add variable" else "Save changes", {
                val old = editing
                if (!EnvFile.isValidKey(key)) error = "Names use letters, numbers and _, and cannot start with a number"
                else if (save { current ->
                        EnvFile.set(if (old != null && old != key) EnvFile.remove(current, old) else current, key, value)
                    }) { editing = null; key = ""; value = "" }
                Unit
            }, enabled = key.isNotEmpty() && text != null)
            if (editing != null) BloomButton("Cancel", { editing = null; key = ""; value = "" }, secondary = true)
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        Text("Saved to $name, which is added to .gitignore.", style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
    }
}

/** Copies a picked file into the project. An existing file with different contents is never overwritten. */
private fun importEnv(ctx: Context, uri: Uri, root: File): String {
    val picked = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }.orEmpty().substringAfterLast('/')
    val bytes = ctx.contentResolver.openInputStream(uri)?.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            check(out.size() <= 256_000) { "the file is larger than 256 KB" }
        }
        out.toByteArray()
    } ?: error("the file could not be opened")
    check(bytes.none { it == 0.toByte() }) { "this is not a text file" }
    val text = String(bytes, Charsets.UTF_8)
    check(EnvFile.entries(text).isNotEmpty()) { "no KEY=value lines found" }
    val base = if (EnvFile.isEnvName(picked)) picked else "imported.env"
    var target = base
    var n = 2
    while (File(root, target).exists() && File(root, target).readText() != text) { target = "$n-" + base.removePrefix("."); if (!EnvFile.isEnvName(target)) target += ".env"; n++ }
    EnvStore.write(root, target, text)
    return target
}
