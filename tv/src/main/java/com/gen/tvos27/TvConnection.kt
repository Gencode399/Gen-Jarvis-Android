package com.gen.tvos27

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class TvConnection(context: Context) {
    private val prefs = context.getSharedPreferences("jarvis_link", Context.MODE_PRIVATE)
    val base: String? get() = prefs.getString("base", null)
    private val token: String? get() = prefs.getString("token", null)
    val isPaired: Boolean get() = !base.isNullOrBlank() && !token.isNullOrBlank()

    fun pair(endpoint: String, pin: String): JSONObject {
        val normalized = normalize(endpoint) ?: error("Adres http://telefon-ip:8787 biçiminde olmalı.")
        val response = request(normalized, "/api/pair", null, JSONObject().put("pin", pin).put("device", "Gen TV OS 27"), "POST")
        prefs.edit().putString("base", normalized).putString("token", response.getString("token")).apply()
        return response
    }

    fun status(): JSONObject {
        val host = base ?: error("Telefon adresi ayarlanmamış.")
        val auth = token ?: error("TV henüz eşleştirilmedi.")
        return request(host, "/api/status", auth, null, "GET")
    }

    fun authorizeWebViewScript(): String? = token

    private fun request(base: String, path: String, bearer: String?, body: JSONObject?, method: String): JSONObject {
        val connection = URL(base + path).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 4000
        connection.readTimeout = 5000
        connection.useCaches = false
        connection.setRequestProperty("Accept", "application/json")
        if (bearer != null) connection.setRequestProperty("Authorization", "Bearer $bearer")
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = JSONObject(stream?.bufferedReader()?.use { it.readText() } ?: "{}")
            if (code !in 200..299 || !response.optBoolean("ok", true)) error(response.optString("message", "HTTP $code"))
            return response
        } finally { connection.disconnect() }
    }

    companion object {
        fun normalize(input: String): String? {
            val value = input.trim().trimEnd('/')
            val url = runCatching { URL(value) }.getOrNull() ?: return null
            if (url.protocol != "http" || url.host.isBlank()) return null
            return if (url.port == -1) "$value:8787" else value
        }
    }
}
