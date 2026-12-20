package com.genjarvis.core

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Deterministic offline command handling. Unsupported requests are reported, never fabricated. */
class CommandProcessor(private val context: Context, private val store: CoreStore) {
    fun execute(raw: String): JSONObject {
        val text = raw.trim().take(2000)
        if (text.isBlank()) return result(false, "Komut boş.")
        val normalized = normalize(text)
        return try {
            when {
                normalized == "durum" || normalized == "sistem durumu" || normalized == "status" -> status()
                normalized == "yardim" || normalized == "yardım" -> result(true, "Komutlar: durum, not al <metin>, notlar, not sil <id>, hatırlat YYYY-MM-DDTHH:mm <metin>, hatırlatıcılar, uygula aç <ad>, ara <numara>, mesaj <numara> <metin>.")
                normalized.startsWith("not al ") || normalized.startsWith("not yaz ") -> {
                    val body = text.substringAfter(' ').substringAfter(' ').trim()
                    val id = store.addNote(body)
                    result(true, "Not kaydedildi.").put("noteId", id)
                }
                normalized == "notlar" || normalized == "notlari goster" -> result(true, "Kayıtlı notlar.").put("notes", store.notes())
                normalized.startsWith("not sil ") -> {
                    val id = normalized.substringAfter("not sil ").trim().toLongOrNull()
                        ?: return result(false, "Not numarası geçersiz.")
                    if (store.deleteNote(id)) result(true, "Not silindi.") else result(false, "Bu numarayla kayıtlı not yok.")
                }
                normalized == "hatirlaticilar" || normalized == "hatirlaticilari goster" ->
                    result(true, "Kayıtlı hatırlatıcılar.").put("reminders", store.reminders())
                normalized.startsWith("hatirlat ") -> createReminder(text)
                normalized.startsWith("uygulama ac ") || normalized.startsWith("uygula ac ") -> {
                    val name = text.substringAfter(' ').substringAfter(' ').trim()
                    openApp(name)
                }
                normalized.startsWith("ara ") -> dial(text.substringAfter(' ').trim())
                normalized.startsWith("mesaj ") -> sms(text.substringAfter(' ').trim())
                normalized == "uyan" || normalized == "ekrani uyandir" -> wakeScreen()
                normalized.startsWith("egit ") -> result(false, "Öğretme API'si bu komut türünden değil; tablet Eğitmen panelini veya POST /api/teach kullan.")
                else -> result(false, "Bu komut çevrimdışı kural motorunda tanımlı değil. Desteklenen komutlar için 'yardım' yaz.")
            }
        } catch (e: IllegalArgumentException) {
            result(false, e.message ?: "İstek geçersiz.")
        } catch (e: Exception) {
            result(false, "İşlem tamamlanamadı: ${e.javaClass.simpleName}.")
        }
    }

    fun status(): JSONObject {
        val battery = context.getSystemService(BatteryManager::class.java)
        val percent = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetworkInfo
        val connected = network?.isConnected == true
        return JSONObject()
            .put("ok", true)
            .put("message", if (connected) "Yerel ağ bağlantısı hazır." else "Ağ bağlantısı yok.")
            .put("batteryPercent", percent)
            .put("networkConnected", connected)
            .put("networkType", if (connected) network?.typeName ?: "unknown" else "offline")
            .put("localIp", localIp())
            .put("model", Build.MODEL ?: "Android")
            .put("notesCount", store.notes().length())
            .put("remindersCount", store.reminders().length())
            .put("timestamp", System.currentTimeMillis())
    }

    private fun createReminder(text: String): JSONObject {
        val args = text.substringAfter(' ').trim().split(Regex("\\s+"), limit = 2)
        if (args.size != 2) return result(false, "Biçim: hatırlat 2026-12-20T18:30 <metin>")
        val date = try {
            LocalDateTime.parse(args[0], DateTimeFormatter.ISO_LOCAL_DATE_TIME)
        } catch (_: Exception) {
            return result(false, "Tarih ISO biçiminde olmalı: YYYY-MM-DDTHH:mm")
        }
        val due = date.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val id = store.addReminder(args[1], due)
        ReminderScheduler.schedule(context, id, args[1], due)
        return result(true, "Hatırlatıcı kaydedildi ve Android alarmına eklendi.")
            .put("reminderId", id).put("dueAt", due)
    }

    private fun openApp(name: String): JSONObject {
        if (name.isBlank()) return result(false, "Uygulama adı gerekli.")
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(0)
        val wanted = normalize(name)
        val match = apps.firstOrNull { app ->
            val launch = pm.getLaunchIntentForPackage(app.packageName)
            launch != null && normalize(pm.getApplicationLabel(app).toString()).contains(wanted)
        } ?: return result(false, "Başlatılabilir '$name' adlı uygulama bulunamadı.")
        val intent = pm.getLaunchIntentForPackage(match.packageName)
            ?: return result(false, "Uygulama başlatma niyeti alınamadı.")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return result(true, "${pm.getApplicationLabel(match)} açma isteği gönderildi.")
            .put("packageName", match.packageName)
    }

    private fun dial(rawNumber: String): JSONObject {
        val number = rawNumber.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (number.length < 3) return result(false, "Aranacak numara geçersiz.")
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return result(true, "Telefon arama ekranı açıldı; aramayı sen onaylamalısın.")
    }

    private fun sms(raw: String): JSONObject {
        val split = raw.split(Regex("\\s+"), limit = 2)
        if (split.size != 2 || split[0].filter(Char::isDigit).length < 3 || split[1].isBlank()) {
            return result(false, "Biçim: mesaj <numara> <metin>")
        }
        val number = split[0].filter { it.isDigit() || it == '+' }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}"))
            .putExtra("sms_body", split[1])
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return result(true, "Mesaj taslağı açıldı; göndermeyi sen onaylamalısın.")
    }

    private fun wakeScreen(): JSONObject {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        @Suppress("DEPRECATION")
        val lock = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "GenJarvis:Wake")
        lock.acquire(3_000L)
        return result(true, "Ekran kısa süreliğine uyandırıldı.")
    }

    private fun localIp(): String = runCatching {
        Collections.list(NetworkInterface.getNetworkInterfaces()).asSequence()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { Collections.list(it.inetAddresses).asSequence() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress.orEmpty()
    }.getOrDefault("")

    private fun normalize(value: String): String {
        val lower = value.lowercase(Locale.forLanguageTag("tr-TR"))
            .replace('ı', 'i').replace('ş', 's').replace('ğ', 'g').replace('ü', 'u').replace('ö', 'o').replace('ç', 'c')
        return Normalizer.normalize(lower, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").trim()
    }

    private fun result(ok: Boolean, message: String) = JSONObject().put("ok", ok).put("message", message)
}
