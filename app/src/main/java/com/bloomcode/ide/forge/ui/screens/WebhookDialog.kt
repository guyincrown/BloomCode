package com.bloomcode.ide.forge.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/** Returns the line to show the user after trying to post the design. */
private fun send(link: String, d: Design): String {
    if (d.kind == DesignKind.V2 && d.v2.nodes.any { it.type == V2Type.Select || (it.type == V2Type.Button && it.style != "link") })
        return "Webhooks can only use link buttons. Remove the menus and other buttons."
    return try {
        val query = if (d.kind == DesignKind.V2) (if ('?' in link) "&" else "?") + "with_components=true" else ""
        val c = URL(link + query).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = 15000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", "BloomCode")
            c.outputStream.use { it.write(Payloads.message(d).toString().toByteArray()) }
            val code = c.responseCode
            if (code in 200..299) "Sent ✓" else {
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
    val settings by Prefs.settings.collectAsState()
    var link by remember { mutableStateOf(settings.webhookUrl) }
    var picked by remember { mutableStateOf(currentId) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val design = designs.firstOrNull { it.id == picked }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send to Discord") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(link, { link = it.trim(); status = "" }, label = { Text("Webhook link") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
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
            TextButton(enabled = !busy && design != null && link.isNotEmpty(), onClick = {
                val d = design ?: return@TextButton
                if (!WebhookLink.matches(link)) { status = "That is not a Discord webhook link."; return@TextButton }
                Prefs.update { it.copy(webhookUrl = link) }
                busy = true
                status = "Sending…"
                scope.launch {
                    status = withContext(Dispatchers.IO) { send(link, d) }
                    busy = false
                }
            }) { Text("Send") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
