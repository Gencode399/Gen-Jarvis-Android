package com.genjarvis.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import com.genjarvis.core.JarvisForegroundService
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var webView: WebView
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var speech: SpeechRecognizer? = null
    private var ttsReady = false
    private var requestMicAfterPermission = false
    private var pageLoaded = false
    private var loadAttempts = 0
    private var pendingSpeech: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(9, 10, 12)
        window.navigationBarColor = android.graphics.Color.rgb(9, 10, 12)
        JarvisForegroundService.start(this)
        tts = TextToSpeech(this, this)
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val uri = request.url
                    val safeLocal = uri.scheme == "http" && (uri.host == "127.0.0.1" || uri.host == "localhost") && (uri.port == 8787 || uri.port == -1)
                    if (safeLocal) return false
                    Toast.makeText(this@MainActivity, "Harici sayfa engellendi.", Toast.LENGTH_SHORT).show()
                    return true
                }

                override fun onPageFinished(view: WebView, url: String) {
                    pageLoaded = url.startsWith("http://127.0.0.1:8787/")
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                    if (request.isForMainFrame && !pageLoaded && loadAttempts < 12) mainHandler.postDelayed({ loadLocalPanel(loadAttempts) }, 500)
                }
            }
            addJavascriptInterface(NativeBridge(), "JarvisNative")
        }
        setContentView(webView)
        loadLocalPanel(0)
        requestNotificationPermission()
    }

    private fun loadLocalPanel(attempt: Int) {
        if (isFinishing || !::webView.isInitialized || pageLoaded || attempt >= 12) return
        loadAttempts = attempt + 1
        webView.loadUrl("http://127.0.0.1:8787/")
        mainHandler.postDelayed({
            // A failed initial connection is retried while the foreground service binds port 8787.
            if (!pageLoaded) loadLocalPanel(loadAttempts)
        }, 900L)
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val result = tts?.setLanguage(Locale.forLanguageTag("tr-TR")) ?: TextToSpeech.LANG_NOT_SUPPORTED
        ttsReady = result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
        if (ttsReady) {
            tts?.setPitch(0.86f)
            tts?.setSpeechRate(0.92f)
            pendingSpeech?.let { pendingSpeech = null; speakText(it) }
        }
    }

    @Suppress("DEPRECATION")
    private fun speakText(value: String) {
        if (!ttsReady) { pendingSpeech = value; return }
        if (Build.VERSION.SDK_INT >= 21) tts?.speak(value.take(500), TextToSpeech.QUEUE_ADD, null, "jarvis-${System.currentTimeMillis()}")
        else tts?.speak(value.take(500), TextToSpeech.QUEUE_ADD, null)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }
    }

    private fun beginSpeech() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestMicAfterPermission = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            runJs("onJarvisSpeechError", "Bu Android cihazda konuşma tanıma servisi yok.")
            return
        }
        try {
            speech?.destroy()
            speech = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onError(error: Int) {
                        runJs("onJarvisSpeechError", "Konuşma tanıma hatası ($error). Cihazın çevrimdışı Türkçe dil paketini kontrol et.")
                    }
                    override fun onResults(results: Bundle?) {
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (text.isNullOrBlank()) runJs("onJarvisSpeechError", "Konuşma çözümlenemedi.")
                        else runJs("onJarvisSpeechResult", text)
                    }
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            speech?.startListening(intent)
        } catch (e: Exception) {
            runJs("onJarvisSpeechError", "Mikrofon başlatılamadı: ${e.javaClass.simpleName}")
        }
    }

    private fun runJs(callback: String, value: String) {
        val quoted = org.json.JSONObject.quote(value)
        mainHandler.post { if (::webView.isInitialized) webView.evaluateJavascript("window.$callback($quoted)", null) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC) {
            val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            if (granted && requestMicAfterPermission) beginSpeech()
            else runJs("onJarvisSpeechError", "Mikrofon izni verilmedi.")
            requestMicAfterPermission = false
        }
    }

    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        speech?.destroy()
        speech = null
        tts?.stop()
        tts?.shutdown()
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("JarvisNative")
            webView.destroy()
        }
        super.onDestroy()
    }

    private inner class NativeBridge {
        @JavascriptInterface
        fun speak(text: String) { runOnUiThread { speakText(text) } }

        @JavascriptInterface
        fun listen() { runOnUiThread { beginSpeech() } }

        @JavascriptInterface
        fun openSystemPermissions() {
            runOnUiThread {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                startActivity(intent)
            }
        }
    }

    companion object {
        private const val REQUEST_MIC = 4101
        private const val REQUEST_NOTIFICATIONS = 4102
    }
}
