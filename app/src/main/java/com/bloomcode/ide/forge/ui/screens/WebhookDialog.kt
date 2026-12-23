package com.bloomcode.ide.forge.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.forge.codegen.Payloads
import com.bloomcode.ide.forge.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private val WebhookLink = Regex("""https://((canary|ptb)\.)?discord(app)?\.com/api/(v\d+/)?webhooks/\d+/[\w-]+(\?thread_id=\d+)?""")

/** The webhook's name and picture URL, or null if Discord doesn't know the link. */
private fun lookup(link: String): Triple<String, String, String>? = runCatching {
    val c = URL(link.substringBefore('?')).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 15000
        c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "BloomCode")
        val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        val avatar = if (j.isNull("avatar")) "https://cdn.discordapp.com/embed/avatars/0.png"
            else "https://cdn.discordapp.com/avatars/${j.getString("id")}/${j.getString("avatar")}.png?size=128"
        Triple(j.optString("name", "Webhook"), avatar, j.optString("guild_id"))
    } finally { c.disconnect() }
}.getOrNull()

/** Returns the line to show the user after trying to post the design. */
private fun send(link: String, d: Design, editId: String = "", onSent: (String) -> Unit = {}): String {
    if (d.kind == DesignKind.V2 && d.v2.nodes.any { it.type == V2Type.Select || (it.type == V2Type.Button && it.style != "link") })
        return "Webhooks can only use link buttons. Remove the menus and other buttons."
    if (d.kind == DesignKind.Embed && d.embed.title.length > 256) return "The title is over Discord's 256 character limit."
    if (d.kind == DesignKind.Embed && d.embed.description.length > 4096) return "The description is over Discord's 4096 character limit."
    return try {
        val params = listOfNotNull(
            link.substringAfter('?', "").ifEmpty { null },
            if (editId.isEmpty()) "wait=true" else null,
            if (d.kind == DesignKind.V2) "with_components=true" else null,
        ).joinToString("&")
        val path = link.substringBefore('?') + if (editId.isEmpty()) "" else "/messages/$editId"
        val c = URL(if (params.isEmpty()) path else "$path?$params").openConnection() as HttpURLConnection
        try {
            c.requestMethod = if (editId.isEmpty()) "POST" else "PATCH"
            c.connectTimeout = 15000
            c.readTimeout = 15000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", "BloomCode")
            c.outputStream.use { it.write(Payloads.message(d).toString().toByteArray()) }
            val code = c.responseCode
            if (code in 200..299) {
                if (editId.isEmpty()) runCatching { onSent(JSONObject(c.inputStream.bufferedReader().use { it.readText() }).getString("id")) }
                if (editId.isEmpty()) "Sent ✓" else "Updated ✓"
            } else {
                val body = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val why = runCatching { JSONObject(body).getString("message") }.getOrDefault(body.take(200))
                "Discord refused it ($code): $why"
            }
        } finally { c.disconnect() }
    } catch (e: Exception) {
        "Could not send. Check your connection and try again."
    }
}

@Composable
fun WebhookDialog(currentId: String, onDismiss: () -> Unit) {
    val designs by Store.designs.collectAsState()
    var link by remember { mutableStateOf(com.bloomcode.ide.forge.ForgeBridge.secrets.webhook()) }
    var picked by remember { mutableStateOf(currentId) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val design = designs.firstOrNull { it.id == picked }
    val secrets = com.bloomcode.ide.forge.ForgeBridge.secrets
    var saved by remember { mutableStateOf(secrets.webhooks()) }
    var name by remember { mutableStateOf("") }
    val sentKey = "$picked|${link.hashCode()}"
    var sentId by remember(sentKey) { mutableStateOf(secrets.sentMessage(sentKey)) }
    var hook by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var server by remember { mutableStateOf<Pair<String, String?>?>(null) }
    LaunchedEffect(link) {
        hook = null
        server = null
        if (WebhookLink.matches(link)) {
            kotlinx.coroutines.delay(400)
            hook = withContext(Dispatchers.IO) { lookup(link) }
            val guildId = hook?.third.orEmpty()
            if (guildId.isNotEmpty()) server = withContext(Dispatchers.IO) {
                // A webhook link only gives the server's id, so ask with a saved bot that is in that server.
                secrets.botTokens().firstNotNullOfOrNull { com.bloomcode.ide.hub.DiscordApi.server(it, guildId) }
            }
        }
    }
    fun deliver(editId: String) {
        val d = design ?: return
        if (!WebhookLink.matches(link)) { status = "That is not a Discord webhook link."; return }
        runCatching { secrets.setWebhook(link) }
        busy = true
        status = if (editId.isEmpty()) "Sending…" else "Updating…"
        val key = sentKey
        scope.launch {
            status = withContext(Dispatchers.IO) {
                send(link, d, editId) { id -> runCatching { secrets.setSentMessage(key, id); sentId = id } }
            }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send to Discord") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(link, { link = it.trim(); status = "" }, label = { Text("Webhook link") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                hook?.let { (hookName, avatar, _) ->
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        coil.compose.AsyncImage(avatar, null, Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape))
                        Spacer(Modifier.width(12.dp))
                        Text(hookName, style = MaterialTheme.typography.titleMedium)
                    }
                }
                server?.let { (serverName, icon) ->
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        icon?.let { coil.compose.AsyncImage(it, null, Modifier.size(24.dp).clip(androidx.compose.foundation.shape.CircleShape)); Spacer(Modifier.width(8.dp)) }
                        Text("Server: $serverName", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                saved.forEach { (n, url) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ link = url; status = "" }, Modifier.weight(1f)) { Text(if (url == link) "✓ $n" else n) }
                        TextButton({ runCatching { secrets.setSavedWebhook(n, null) }; saved = secrets.webhooks() }) { Text("Remove") }
                    }
                }
                if (WebhookLink.matches(link) && link !in saved.values) {
                    OutlinedTextField(name, { name = it }, label = { Text("Name, e.g. #announcements") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    TextButton(enabled = name.isNotBlank(), onClick = {
                        runCatching { secrets.setSavedWebhook(name.trim(), link) }
                        saved = secrets.webhooks(); name = ""
                    }) { Text("Save webhook") }
                }
                designs.forEach { d ->
                    Row(Modifier.fillMaxWidth().clickable { picked = d.id; status = "" }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(d.id == picked, onClick = { picked = d.id; status = "" })
                        Text("${d.name} · ${d.kind.label}")
                    }
                }
                if (status.isNotEmpty()) Text(status, Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            Row {
                if (sentId.isNotEmpty()) TextButton(enabled = !busy && design != null, onClick = { deliver(sentId) }) { Text("Update message") }
                TextButton(enabled = !busy && design != null && link.isNotEmpty(), onClick = { deliver("") }) { Text("Send") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
