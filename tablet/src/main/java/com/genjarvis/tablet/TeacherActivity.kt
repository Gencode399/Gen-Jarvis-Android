package com.genjarvis.tablet

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class TeacherActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("teacher_connection", MODE_PRIVATE) }
    private lateinit var endpoint: EditText
    private lateinit var pin: EditText
    private lateinit var kind: Spinner
    private lateinit var text: EditText
    private lateinit var status: TextView
    private lateinit var pairButton: Button
    private lateinit var saveButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 9, 11)
        window.navigationBarColor = Color.rgb(8, 9, 11)
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(22), dp(24), dp(28)); setBackgroundColor(Color.rgb(8, 9, 11)) }
        val scroll = ScrollView(this).apply { addView(page) }
        setContentView(scroll)
        page.addView(label("GEN JARVIS  /  EĞİTMEN PANELİ", 11, 0xffd2ad59.toInt()))
        page.addView(label("Jarvis'i öğret", 29, 0xfff5eddd.toInt()).also { it.setPadding(0, dp(12), 0, dp(8)) })
        page.addView(label("Bilgi ve kurallar telefonda saklanır. Bu uygulama yalnızca eşleştiğin yerel Jarvis sunucusuna bağlanır.", 14, 0xffaaa69b.toInt()))

        endpoint = input("Telefon adresi (ör. http://192.168.1.20:8787)").apply { setText(prefs.getString("endpoint", "")) }
        page.addView(spaced(endpoint))
        pin = input("Telefon ekranındaki 6 haneli PIN").apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText(prefs.getString("pin", "")) }
        page.addView(spaced(pin))
        pairButton = button("Telefonla eşleştir")
        page.addView(spaced(pairButton))
        status = label(if (prefs.getString("token", null) == null) "Durum: eşleştirme bekleniyor" else "Durum: kayıtlı oturum var", 12, 0xffb5a36e.toInt())
        page.addView(spaced(status))

        kind = Spinner(this).apply {
            adapter = ArrayAdapter(this@TeacherActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Kişilik" to "personality", "Kurallar" to "rules", "Bilgi" to "knowledge", "Ses profili notu" to "voice").map { it.first })
        }
        page.addView(spaced(kind))
        text = EditText(this).apply {
            minLines = 8; gravity = Gravity.TOP; setTextColor(0xfff3eee4.toInt()); setHintTextColor(0xff77736a.toInt())
            hint = "Jarvis'e öğretmek istediğin metin…"; setPadding(dp(14), dp(14), dp(14), dp(14)); setBackgroundColor(0xff151616.toInt())
        }
        page.addView(spaced(text))
        saveButton = button("Telefona kaydet")
        page.addView(spaced(saveButton))
        saveButton.isEnabled = prefs.getString("token", null) != null

        pairButton.setOnClickListener { pair() }
        saveButton.setOnClickListener { saveLesson() }
    }

    private fun pair() {
        val base = normalizedEndpoint()
        val code = pin.text.toString().trim()
        if (base == null || code.length != 6) { status.text = "Geçerli telefon URL'si ve 6 haneli PIN gir."; return }
        status.text = "Yerel ağda eşleştiriliyor…"
        runNetwork {
            val result = request(base, "/api/pair", "POST", null, JSONObject().put("pin", code).put("device", "Gen Jarvis Eğitmen"))
            val token = result.getString("token")
            prefs.edit().putString("endpoint", base).putString("pin", code).putString("token", token).apply()
            runOnUiThread { status.text = "Eşleştirildi. Oturum yalnızca bu tablette saklanıyor."; saveButton.isEnabled = true }
        }
    }

    private fun saveLesson() {
        val base = normalizedEndpoint() ?: run { status.text = "Telefon adresini kontrol et."; return }
        val token = prefs.getString("token", null) ?: run { status.text = "Önce PIN ile eşleştir."; return }
        val values = listOf("personality", "rules", "knowledge", "voice")
        val data = JSONObject().put("kind", values[kind.selectedItemPosition]).put("text", text.text.toString())
        status.text = "Telefona yazılıyor…"
        runNetwork {
            request(base, "/api/teach", "POST", token, data)
            prefs.edit().putString("endpoint", base).apply()
            runOnUiThread { status.text = "Kaydedildi. Bilgi telefondaki yerel veritabanında." }
        }
    }

    private fun normalizedEndpoint(): String? {
        val value = endpoint.text.toString().trim().trimEnd('/')
        val parsed = runCatching { URL(value) }.getOrNull() ?: return null
        if (parsed.protocol != "http" || parsed.host.isBlank() || parsed.port !in -1..65535) return null
        return if (parsed.port == -1) "$value:8787" else value
    }

    private fun runNetwork(block: () -> Unit) {
        Thread {
            try { block() } catch (e: Exception) {
                runOnUiThread { status.text = "Bağlantı başarısız: ${e.message ?: e.javaClass.simpleName}. Aynı Wi-Fi ve Jarvis servis durumunu kontrol et." }
            }
        }.start()
    }

    private fun request(base: String, path: String, method: String, token: String?, body: JSONObject?): JSONObject {
        val connection = (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 4500; readTimeout = 6000; useCaches = false
            setRequestProperty("Accept", "application/json")
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
            if (body != null) { doOutput = true; setRequestProperty("Content-Type", "application/json; charset=utf-8") }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
            val json = JSONObject(response)
            if (code !in 200..299 || !json.optBoolean("ok", true)) throw IllegalStateException(json.optString("message", "HTTP $code"))
            return json
        } finally { connection.disconnect() }
    }

    private fun input(hintText: String) = EditText(this).apply {
        hint = hintText; setSingleLine(true); setTextColor(0xfff4eee2.toInt()); setHintTextColor(0xff74716a.toInt())
        setPadding(dp(13), dp(12), dp(13), dp(12)); setBackgroundColor(0xff171819.toInt())
    }

    private fun label(value: String, size: Int, color: Int) = TextView(this).apply {
        text = value; textSize = size.toFloat(); setTextColor(color)
    }

    private fun button(value: String) = Button(this).apply { text = value; isAllCaps = false }

    private fun spaced(view: android.view.View): android.view.View = view.apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
