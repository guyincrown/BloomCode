package com.bloomshell;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;

/** The whole app inside a generated APK: a WebView over the files in assets/www. */
public class ShellActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private WebView web;
    private String base = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String entry = "index.html";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open("entry.txt"), "UTF-8"))) {
            entry = r.readLine();
        } catch (IOException ignored) {}
        base = entry.contains("/") ? entry.substring(0, entry.lastIndexOf('/')) : "";
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.setWebChromeClient(new WebChromeClient()); // makes alert() and confirm() appear
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest q) {
                if (!HOST.equals(q.getUrl().getHost())) return null;
                String file = SiteFiles.resolve(q.getUrl().getPath(), base, ShellActivity.this::has);
                try {
                    if (file != null) return new WebResourceResponse(SiteFiles.mime(file), "UTF-8", getAssets().open("www/" + file));
                } catch (IOException ignored) {}
                return new WebResourceResponse("text/plain", "UTF-8", 404, "Not found", null, new ByteArrayInputStream(new byte[0]));
            }
        });
        setContentView(web);
        web.loadUrl("https://" + HOST + "/" + android.net.Uri.encode(entry, "/"));
    }

    private boolean has(String path) {
        try (InputStream in = getAssets().open("www/" + path)) { return true; } catch (IOException e) { return false; }
    }

    @Override public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}
