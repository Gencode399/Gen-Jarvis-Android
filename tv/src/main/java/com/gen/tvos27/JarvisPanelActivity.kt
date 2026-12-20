package com.gen.tvos27

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class JarvisPanelActivity : Activity() {
    private lateinit var web: WebView
    private var injected = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("jarvis_link", MODE_PRIVATE)
        val base = prefs.getString("base", null)
        val token = prefs.getString("token", null)
        if (base.isNullOrBlank() || token.isNullOrBlank()) {
            setContentView(TextView(this).apply { text = "Jarvis bağlantısı yok. Ana ekrandaki Gen Jarvis kartından eşleştir."; setTextColor(Color.WHITE); textSize = 20f; setPadding(40, 40, 40, 40); setBackgroundColor(Color.rgb(8, 10, 15)) })
            return
        }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(8, 10, 15)) }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(16, 4, 16, 4) }
        val back = Button(this).apply { text = "← Ana ekran"; isAllCaps = false; setOnClickListener { finish() } }
        val label = TextView(this).apply { text = "GEN JARVIS · YEREL AĞ"; textSize = 12f; setTextColor(0xffd7b45e.toInt()); setPadding(16, 0, 0, 0) }
        bar.addView(back); bar.addView(label)
        root.addView(bar, LinearLayout.LayoutParams(-1, 56))
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val uri = request.url
                    val baseUri = android.net.Uri.parse(base)
                    return uri.scheme != "http" || uri.host != baseUri.host || uri.port != baseUri.port
                }

                override fun onPageFinished(view: WebView, url: String) {
                    if (!injected && url.startsWith(base)) {
                        injected = true
                        val quoted = org.json.JSONObject.quote(token)
                        view.evaluateJavascript("localStorage.setItem('gen-jarvis-token:' + location.host, $quoted); location.reload();", null)
                    }
                }
            }
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        web.loadUrl(base)
    }

    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() { if (::web.isInitialized) web.destroy(); super.onDestroy() }
}
