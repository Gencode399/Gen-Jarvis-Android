package com.genjarvis.watch

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class WatchActivity : Activity(), SensorEventListener {
    private val prefs by lazy { getSharedPreferences("watch_pair", MODE_PRIVATE) }
    private val io = Executors.newSingleThreadExecutor()
    private val motionIo = Executors.newSingleThreadExecutor()
    private val motionInFlight = AtomicBoolean(false)
    private lateinit var baseInput: EditText
    private lateinit var pinInput: EditText
    private lateinit var status: TextView
    private lateinit var pointerButton: Button
    private lateinit var commandInput: EditText
    private var manager: SensorManager? = null
    private var pointerActive = false
    private var lastMotionSent = 0L
    private var lastGyro = FloatArray(3)
    private var lastAcceleration = FloatArray(3)
    private var gyroBias = FloatArray(3)
    private var accelerationBias = FloatArray(3)
    private var sensitivity = 1.0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 9, 11)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(20), dp(18), dp(20)); setBackgroundColor(Color.rgb(8, 9, 11))
        }
        val scroll = ScrollView(this).apply { addView(page) }
        setContentView(scroll)
        page.addView(text("GEN JARVIS", 12, 0xffd4b15d.toInt()))
        page.addView(text("Saat bağlantısı", 21, 0xfff1e8d4.toInt()).apply { setPadding(0, dp(8), 0, dp(12)) })
        status = text("Telefonun yerel adresini ve PIN'ini gir.", 12, 0xffaaa69b.toInt())
        page.addView(status)
        baseInput = input("http://192.168.1.x:8787").apply { setText(prefs.getString("base", "")) }
        pinInput = input("6 haneli PIN").apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        page.addView(spaced(baseInput)); page.addView(spaced(pinInput))
        page.addView(spaced(button("Telefonla eşleştir") { pair() }))
        page.addView(spaced(button("Durum yenile") { runApi("/api/status", JSONObject(), "GET") { status.text = "Bağlı · pil ${it.optInt("batteryPercent", -1)}%" } }))
        page.addView(spaced(button("Uyan") { runCommand("uyan") }))
        commandInput = input("Komut yaz…")
        page.addView(spaced(commandInput))
        page.addView(spaced(button("Komutu gönder") { runCommand(commandInput.text.toString()) }))
        pointerButton = button("Fareyi başlat") { togglePointer() }
        page.addView(spaced(pointerButton))
        page.addView(spaced(button("Seç / tıkla") { sendRemoteAction("click") }))
        page.addView(spaced(button("Geri") { sendRemoteAction("back") }))
        page.addView(spaced(button("Ana ekran") { sendRemoteAction("home") }))
        page.addView(spaced(button("Kalibre et / imleci sıfırla") { gyroBias = lastGyro.clone(); accelerationBias = lastAcceleration.clone(); sendRemoteAction("reset"); status.text = "Sensör başlangıç değeri kaydedildi." }))
        page.addView(text("Fare modu açıkken jiroskop hareketi telefona yerel Wi-Fi üzerinden gönderilir. Kamera kullanılmaz. Seç düğmesi, bağlı remote/tv.html arayüzünde hedef tıklar.", 10, 0xff77736b.toInt()).apply { setPadding(0, dp(14), 0, dp(0)) })
        manager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
    }

    private fun pair() {
        val base = normalizedBase() ?: run { status.text = "Telefon URL'si geçersiz."; return }
        val pin = pinInput.text.toString().trim()
        if (pin.length != 6) { status.text = "Altı haneli PIN gir."; return }
        status.text = "Yerel ağda eşleştiriliyor…"
        io.execute {
            try {
                val result = request(base, "/api/pair", null, JSONObject().put("pin", pin).put("device", "Gen Jarvis Wear"))
                prefs.edit().putString("base", base).putString("token", result.getString("token")).apply()
                runOnUiThread { status.text = "Telefonla eşleşti. Aynı Wi-Fi ağında kullan." }
            } catch (e: Exception) { runOnUiThread { status.text = "Eşleştirme başarısız: ${e.message}" } }
        }
    }

    private fun togglePointer() {
        val token = prefs.getString("token", null)
        if (token == null) { status.text = "Önce telefonla eşleştir."; return }
        pointerActive = !pointerActive
        if (pointerActive) {
            val sensor = manager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            if (sensor == null) { pointerActive = false; status.text = "Jiroskop algılanmadı."; return }
            manager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
            manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { manager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
            pointerButton.text = "Fareyi durdur"
            status.text = "Fare modu açık · sensör verisi gönderiliyor"
        } else {
            manager?.unregisterListener(this)
            pointerButton.text = "Fareyi başlat"
            status.text = "Fare modu durduruldu."
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!pointerActive) return
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER || event.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) {
            lastAcceleration = event.values.clone()
            return
        }
        if (event.sensor.type != Sensor.TYPE_GYROSCOPE) return
        lastGyro = event.values.clone()
        val now = System.currentTimeMillis()
        if (now - lastMotionSent < 80) return
        lastMotionSent = now
        // Combine angular velocity and a small tilt component; values are raw local sensor data.
        val x = lastGyro[2] - gyroBias[2] + ((lastAcceleration[0] - accelerationBias[0]) / SensorManager.GRAVITY_EARTH) * 0.15f
        val y = lastGyro[0] - gyroBias[0] + ((lastAcceleration[1] - accelerationBias[1]) / SensorManager.GRAVITY_EARTH) * 0.15f
        sendMotion(x.toDouble() * sensitivity, y.toDouble() * sensitivity)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_SCROLL && pointerActive) {
            sendMotion(0.0, event.getAxisValue(MotionEvent.AXIS_VSCROLL).toDouble())
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    private fun sendMotion(x: Double, y: Double) {
        val base = prefs.getString("base", null) ?: return
        val token = prefs.getString("token", null) ?: return
        if (!motionInFlight.compareAndSet(false, true)) return // Drop stale sensor samples instead of queueing latency.
        motionIo.execute {
            try { request(base, "/api/remote/motion", token, JSONObject().put("x", x).put("y", y)) }
            catch (e: Exception) { runOnUiThread { if (pointerActive) status.text = "Hareket gönderilemiyor: ${e.message}" } }
            finally { motionInFlight.set(false) }
        }
    }

    private fun sendRemoteAction(action: String) {
        val base = prefs.getString("base", null) ?: run { status.text = "Önce eşleştir."; return }
        val token = prefs.getString("token", null) ?: return
        postAsync(base, "/api/remote/click", token, JSONObject().put("action", action)) { result ->
            status.text = "Kumanda eylemi: ${result.optString("action", action)}"
        }
    }

    private fun runCommand(text: String) {
        if (text.isBlank()) return
        val base = prefs.getString("base", null) ?: run { status.text = "Önce eşleştir."; return }
        val token = prefs.getString("token", null) ?: return
        postAsync(base, "/api/command", token, JSONObject().put("text", text)) { result ->
            status.text = result.optString("message", "Komut yanıtı alındı.")
        }
    }

    private fun runApi(path: String, body: JSONObject, method: String, onSuccess: (JSONObject) -> Unit) {
        val base = prefs.getString("base", null) ?: run { status.text = "Önce eşleştir."; return }
        val token = prefs.getString("token", null) ?: return
        io.execute {
            try { val result = request(base, path, token, body, method); runOnUiThread { onSuccess(result) } }
            catch (e: Exception) { runOnUiThread { status.text = "Bağlantı başarısız: ${e.message}" } }
        }
    }

    private fun postAsync(base: String, path: String, token: String, body: JSONObject, onSuccess: (JSONObject) -> Unit) {
        io.execute {
            try { val result = request(base, path, token, body); runOnUiThread { onSuccess(result) } }
            catch (e: Exception) { runOnUiThread { status.text = "Telefon yanıt vermiyor: ${e.message}" } }
        }
    }

    private fun request(base: String, path: String, token: String?, body: JSONObject, method: String = "POST"): JSONObject {
        val connection = URL(base + path).openConnection() as HttpURLConnection
        connection.connectTimeout = 3500; connection.readTimeout = 4500; connection.requestMethod = method
        connection.setRequestProperty("Accept", "application/json")
        if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
        if (method == "POST") { connection.doOutput = true; connection.setRequestProperty("Content-Type", "application/json"); connection.outputStream.use { it.write(body.toString().toByteArray()) } }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val json = JSONObject(stream?.bufferedReader()?.use { it.readText() } ?: "{}")
            if (code !in 200..299 || !json.optBoolean("ok", true)) error(json.optString("message", "HTTP $code"))
            return json
        } finally { connection.disconnect() }
    }

    private fun normalizedBase(): String? {
        val value = baseInput.text.toString().trim().trimEnd('/')
        val url = runCatching { URL(value) }.getOrNull() ?: return null
        if (url.protocol != "http" || url.host.isBlank()) return null
        return if (url.port == -1) "$value:8787" else value
    }

    override fun onPause() {
        manager?.unregisterListener(this)
        if (pointerActive) { pointerActive = false; if (::pointerButton.isInitialized) pointerButton.text = "Fareyi başlat" }
        super.onPause()
    }

    override fun onDestroy() { io.shutdownNow(); motionIo.shutdownNow(); super.onDestroy() }

    private fun text(value: String, size: Int, color: Int) = TextView(this).apply { text = value; textSize = size.toFloat(); setTextColor(color); gravity = Gravity.CENTER }
    private fun input(hintText: String) = EditText(this).apply { hint = hintText; setSingleLine(true); setTextColor(Color.WHITE); setHintTextColor(0xff777777.toInt()); setPadding(dp(10), dp(8), dp(10), dp(8)); setBackgroundColor(0xff171819.toInt()) }
    private fun button(title: String, action: () -> Unit) = Button(this).apply { text = title; isAllCaps = false; setOnClickListener { action() } }
    private fun spaced(view: View) = view.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(7) } }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
