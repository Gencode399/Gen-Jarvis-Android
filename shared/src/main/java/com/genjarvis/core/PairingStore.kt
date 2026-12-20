package com.genjarvis.core

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/** Local PIN pairing. Only a SHA-256 digest of each long-lived client token is persisted. */
class PairingStore(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("jarvis_pairing_v1", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    @Synchronized
    fun currentPin(): String {
        val expires = prefs.getLong(KEY_PIN_EXPIRES, 0L)
        val existing = prefs.getString(KEY_PIN, null)
        if (existing != null && expires > System.currentTimeMillis()) return existing
        val pin = (100000 + random.nextInt(900000)).toString()
        prefs.edit().putString(KEY_PIN, pin)
            .putLong(KEY_PIN_EXPIRES, System.currentTimeMillis() + PIN_LIFETIME_MS).apply()
        return pin
    }

    @Synchronized
    fun currentPinExpiresAt(): Long {
        currentPin()
        return prefs.getLong(KEY_PIN_EXPIRES, 0L)
    }

    @Synchronized
    fun pair(pin: String, deviceName: String): String? {
        val expected = currentPin()
        if (!constantTimeEquals(expected, pin.trim())) return null
        val existingClients = prefs.all.keys.count { it.startsWith(TOKEN_PREFIX) }
        if (existingClients >= MAX_CLIENTS) return null
        val bytes = ByteArray(32).also(random::nextBytes)
        val token = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val id = digest(token).take(16)
        val safeName = deviceName.trim().take(64).ifBlank { "Yerel cihaz" }
        prefs.edit().putString(TOKEN_PREFIX + id, digest(token))
            .putString(NAME_PREFIX + id, safeName).apply()
        return token
    }

    fun isAuthorized(token: String?): Boolean {
        if (token.isNullOrBlank() || token.length > 128) return false
        val candidate = digest(token)
        return prefs.all.entries.asSequence()
            .filter { it.key.startsWith(TOKEN_PREFIX) }
            .any { (_, value) -> value is String && constantTimeEquals(value, candidate) }
    }

    @Synchronized
    fun revoke(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        val hash = digest(token)
        val entry = prefs.all.entries.firstOrNull { it.key.startsWith(TOKEN_PREFIX) && it.value == hash } ?: return false
        val id = entry.key.removePrefix(TOKEN_PREFIX)
        prefs.edit().remove(entry.key).remove(NAME_PREFIX + id).apply()
        return true
    }

    fun devices(): JSONArray {
        val result = JSONArray()
        prefs.all.keys.filter { it.startsWith(TOKEN_PREFIX) }.sorted().forEach { key ->
            val id = key.removePrefix(TOKEN_PREFIX)
            result.put(JSONObject().put("id", id).put("name", prefs.getString(NAME_PREFIX + id, "Cihaz")))
        }
        return result
    }

    @Synchronized
    fun rotatePin(): String {
        prefs.edit().remove(KEY_PIN).remove(KEY_PIN_EXPIRES).apply()
        return currentPin()
    }

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    companion object {
        private const val KEY_PIN = "pair_pin"
        private const val KEY_PIN_EXPIRES = "pair_pin_expires"
        private const val TOKEN_PREFIX = "token."
        private const val NAME_PREFIX = "name."
        private const val PIN_LIFETIME_MS = 10 * 60 * 1000L
        private const val MAX_CLIENTS = 32
    }
}
