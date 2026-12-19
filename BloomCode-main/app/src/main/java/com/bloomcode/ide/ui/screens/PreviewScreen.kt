package com.bloomcode.ide.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.bloomcode.ide.ui.components.BloomIconButton
import com.bloomcode.ide.ui.components.BloomTopBar
import java.io.File

/**
 * Renders an HTML file from the project through WebViewAssetLoader (https://appassets.androidplatform.net/p/…), so relative
 * CSS, JS and images work without file:// access. JavaScript runs inside the WebView sandbox; this is a preview, not Node.js.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PreviewScreen(projectDir: File, relPath: String, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var web by remember { mutableStateOf<WebView?>(null) }
    val url = "https://appassets.androidplatform.net/p/" + relPath.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
    DisposableEffect(Unit) { onDispose { web?.destroy(); web = null } }
    Column(Modifier.fillMaxSize()) {
        BloomTopBar("Preview", subtitle = relPath, onBack = onClose, actions = { BloomIconButton(Icons.Rounded.Refresh, "Reload", { web?.reload() }) })
        AndroidView(modifier = Modifier.weight(1f).fillMaxWidth(), factory = { ctx ->
            val loader = WebViewAssetLoader.Builder().setDomain("appassets.androidplatform.net")
                .addPathHandler("/p/", WebViewAssetLoader.InternalStoragePathHandler(ctx, projectDir)).build()
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? = loader.shouldInterceptRequest(request.url)
                }
                loadUrl(url)
                web = this
            }
        })
    }
}
