package com.bloomcode.ide.ui.screens

import androidx.compose.foundation.text.selection.SelectionContainer
import android.annotation.SuppressLint
import android.net.Uri
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bloomcode.ide.ui.components.BloomIconButton
import com.bloomcode.ide.ui.components.BloomTopBar
import com.bloomshell.SiteFiles
import java.io.ByteArrayInputStream
import java.io.File

private const val HOST = "appassets.androidplatform.net"

/**
 * Runs a website from the project as if the project folder were a web server, so relative and "/root" links,
 * other pages, fetch() and JavaScript modules all work. It is a browser preview, not Node.js.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PreviewScreen(projectDir: File, relPath: String, onClose: () -> Unit) {
    var web by remember { mutableStateOf<WebView?>(null) }
    val log = remember { mutableStateListOf<String>() }
    var showLog by remember { mutableStateOf(false) }
    var showPages by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf(relPath) }
    val files = remember(projectDir) { projectFiles(projectDir.canonicalFile) }
    val pages = remember(files) { files.filter { it.endsWith(".html", true) || it.endsWith(".htm", true) }.sorted() }
    fun open(page: String) { log.clear(); web?.loadUrl("https://$HOST/" + Uri.encode(page, "/")) }
    BackHandler { if (web?.canGoBack() == true) web?.goBack() else onClose() }
    DisposableEffect(Unit) { onDispose { web?.destroy(); web = null } }
    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        BloomTopBar("Preview", subtitle = current, onBack = onClose, actions = {
            BloomIconButton(Icons.Rounded.Home, "Start page", { open(relPath) })
            Box {
                BloomIconButton(Icons.Rounded.Description, "Pages", { showPages = true })
                DropdownMenu(showPages, onDismissRequest = { showPages = false }) {
                    pages.forEach { page -> DropdownMenuItem(text = { Text(page) }, onClick = { showPages = false; open(page) }) }
                }
            }
            BloomIconButton(Icons.Rounded.BugReport, "Console", { showLog = !showLog })
            BloomIconButton(Icons.Rounded.Refresh, "Reload", { log.clear(); web?.reload() })
        })
        AndroidView(modifier = Modifier.weight(1f).fillMaxWidth(), factory = { ctx ->
            val root = projectDir.canonicalFile
            val base = relPath.substringBeforeLast('/', "")
            WebView(ctx).apply {
                // Without this the view wraps its content, so 100vh and full-height layouts collapse.
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.mediaPlaybackRequiresUserGesture = false
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                        log.add("${m.messageLevel()}: ${m.message()}  (${m.sourceId().substringAfterLast('/')}:${m.lineNumber()})")
                        if (log.size > 200) log.removeAt(0)
                        return true
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                        val u = Uri.parse(url)
                        if (u.host == HOST) current = u.path.orEmpty().trimStart('/').ifEmpty { relPath }
                    }

                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                        if (request.url.host != HOST) return null
                        val path = request.url.path.orEmpty()
                        val exact = SiteFiles.resolve(path, base) { p ->
                            val f = File(root, p)
                            f.isFile && f.canonicalPath.startsWith(root.path + File.separator)
                        }
                        // Wrong capitals or folder: still load the file, but say what to fix.
                        val rel = exact ?: closestFile(path, files)?.also { found ->
                            view.post { log.add("Wrong path: $path  ->  used $found. Fix the link, a real host will not find it.") }
                        }
                        if (rel == null) {
                            view.post { log.add("Missing file: $path") }
                            return WebResourceResponse("text/plain", "UTF-8", 404, "Not found", null, ByteArrayInputStream(ByteArray(0)))
                        }
                        if (rel.endsWith(".jsx") || rel.endsWith(".tsx") || rel.endsWith(".ts")) {
                            view.post { log.add("$rel needs a build step. Run the project in Terminal (npm install, then npm run dev).") }
                        }
                        return WebResourceResponse(SiteFiles.mime(rel), "UTF-8", 200, "OK", mapOf("Cache-Control" to "no-store"), File(root, rel).inputStream())
                    }
                }
                loadUrl("https://$HOST/" + Uri.encode(relPath, "/"))
                web = this
            }
        })
        if (showLog) SelectionContainer { LazyColumn(Modifier.fillMaxWidth().height(200.dp).padding(horizontal = 12.dp)) {
            if (log.isEmpty()) item { Text("No console messages or missing files.") }
            items(log) { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
        } }
    }
}

/** Every file in the project, as paths relative to it. Skips node_modules and hidden folders. */
private fun projectFiles(root: File): List<String> = root.walkTopDown()
    .onEnter { it == root || (it.name != "node_modules" && !it.name.startsWith(".")) }
    .filter { it.isFile && it.canonicalPath.startsWith(root.path + File.separator) }
    .take(5000)
    .map { it.relativeTo(root).invariantSeparatorsPath }
    .toList()

/** A file meant by a broken link: same path ignoring capitals, else the only file with that name. */
private fun closestFile(urlPath: String, files: List<String>): String? {
    val want = urlPath.trimStart('/')
    if (want.isEmpty()) return null
    files.firstOrNull { it.equals(want, ignoreCase = true) }?.let { return it }
    val name = want.substringAfterLast('/')
    return files.singleOrNull { it.substringAfterLast('/').equals(name, ignoreCase = true) }
}
