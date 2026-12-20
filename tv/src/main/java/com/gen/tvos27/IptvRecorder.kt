package com.gen.tvos27

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.BufferedOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** App-session-bound direct MPEG-TS recorder. It intentionally does not claim HLS/DVR support. */
internal class IptvRecorder(context: Context, private val onStatus: (String, Boolean) -> Unit) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val folder = File(appContext.filesDir, "iptv-recordings")
    private val lock = Any()
    private val stopRequested = AtomicBoolean(false)
    @Volatile private var connection: HttpURLConnection? = null
    @Volatile private var worker: Thread? = null
    @Volatile private var active = false
    @Volatile private var target: File? = null

    val isActive: Boolean get() = active
    val isBusy: Boolean get() = worker != null

    fun canRecord(channel: IptvChannel?): Boolean {
        if (channel == null) return false
        val path = runCatching { URL(channel.url).path.lowercase(Locale.ROOT) }.getOrDefault("")
        return path.endsWith(".ts")
    }

    fun start(channel: IptvChannel): Boolean {
        if (!canRecord(channel)) {
            publish("Bu sürüm yalnızca doğrudan .ts akışını kaydeder; HLS/şifreli kayıt desteklenmiyor.", false)
            return false
        }
        synchronized(lock) {
            if (worker != null) return false
            if (!folder.exists() && !folder.mkdirs()) {
                publish("Uygulama içi kayıt klasörü oluşturulamadı.", false)
                return false
            }
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
            val base = channel.name.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").trim('_').take(48).ifBlank { "recording" }
            val file = File(folder, "${base}_${stamp}_${UUID.randomUUID().toString().take(8)}.ts")
            target = file
            stopRequested.set(false)
            active = false
            publish("Kayıt bağlantısı kuruluyor… Uygulamayı açık tut; arka plan kaydı garanti edilmez.", true)
            val task = Thread({ record(channel, file) }, "GenTvIptvRecorder").apply { isDaemon = true }
            worker = task
            task.start()
        }
        return true
    }

    fun stop() {
        synchronized(lock) {
            val running = worker ?: return
            stopRequested.set(true)
            connection?.disconnect()
            running.interrupt()
            publish("Kayıt durduruluyor…", true)
        }
    }

    fun recordings(): List<File> {
        if (!folder.exists()) return emptyList()
        return folder.listFiles { file -> file.isFile && file.extension.equals("ts", true) }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    fun delete(file: File): Boolean {
        val canonicalFolder = runCatching { folder.canonicalFile }.getOrNull() ?: return false
        val canonicalFile = runCatching { file.canonicalFile }.getOrNull() ?: return false
        if (canonicalFile.parentFile != canonicalFolder || file == target && worker != null) return false
        return file.delete()
    }

    fun close() {
        stop()
    }

    private fun record(channel: IptvChannel, file: File) {
        var conn: HttpURLConnection? = null
        var written = 0L
        var keepPartial = false
        try {
            conn = openSameOrigin(channel)
            connection = conn
            val code = conn.responseCode
            if (code !in 200..299) error("Akış HTTP $code yanıtı verdi.")
            val contentType = conn.contentType.orEmpty().substringBefore(';').trim().lowercase(Locale.ROOT)
            val urlPath = URL(channel.url).path.lowercase(Locale.ROOT)
            require(!contentType.contains("mpegurl") && !urlPath.endsWith(".m3u8")) {
                "HLS manifest bulundu. Bu sürüm HLS kaydı yapmaz."
            }
            require(contentType.isBlank() || contentType.contains("mp2t") || contentType.contains("mpeg") ||
                (contentType.contains("octet-stream") && urlPath.endsWith(".ts"))) {
                "Kaynak doğrudan MPEG-TS değil; kayıt başlatılmadı."
            }
            val input = conn.inputStream
            BufferedOutputStream(file.outputStream(), 64 * 1024).use { output ->
                active = true
                publish("Kaydediliyor · ${channel.name}", true)
                val buffer = ByteArray(64 * 1024)
                var lastUpdate = System.currentTimeMillis()
                while (!stopRequested.get()) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count == 0) continue
                    written += count
                    if (written > MAX_RECORDING_BYTES) error("Kayıt boyutu güvenlik sınırına ulaştı.")
                    output.write(buffer, 0, count)
                    val now = System.currentTimeMillis()
                    if (now - lastUpdate >= STATUS_INTERVAL_MS) {
                        publish("Kaydediliyor · ${formatBytes(written)}", true)
                        lastUpdate = now
                    }
                }
                output.flush()
            }
            if (written <= 0L) error("Kaynak hiç kayıt verisi göndermedi.")
            keepPartial = true
            publish(if (stopRequested.get()) "Kayıt tamamlandı · ${formatBytes(written)}" else "Akış sona erdi · ${formatBytes(written)}", false)
        } catch (error: Exception) {
            keepPartial = stopRequested.get() && written > 0L
            if (keepPartial) publish("Kayıt durduruldu · ${formatBytes(written)}", false)
            else publish(safeRecordingError(error), false)
        } finally {
            runCatching { conn?.disconnect() }
            if (!keepPartial) runCatching { file.delete() }
            active = false
            connection = null
            synchronized(lock) {
                if (worker === Thread.currentThread()) worker = null
                target = null
            }
        }
    }

    private fun openSameOrigin(channel: IptvChannel): HttpURLConnection {
        val original = URL(channel.url)
        require(original.protocol == "http" || original.protocol == "https") { "Yalnızca HTTP/HTTPS akış kaydı desteklenir." }
        var current = original
        repeat(MAX_REDIRECTS + 1) { hop ->
            val conn = current.openConnection() as? HttpURLConnection ?: error("Akış bağlantısı açılamadı.")
            conn.instanceFollowRedirects = false
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.useCaches = false
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "video/mp2t,video/mpeg,application/octet-stream,*/*")
            if (channel.userAgent.isNotBlank()) conn.setRequestProperty("User-Agent", channel.userAgent)
            else conn.setRequestProperty("User-Agent", "GenTVOS27/27.0")
            if (channel.referer.isNotBlank()) conn.setRequestProperty("Referer", channel.referer)
            val code = conn.responseCode
            if (code !in REDIRECT_CODES) return conn
            val location = conn.getHeaderField("Location")
            conn.disconnect()
            require(hop < MAX_REDIRECTS && !location.isNullOrBlank()) { "Akış yönlendirmesi geçersiz." }
            val next = URL(current, location)
            require(next.protocol == "http" || next.protocol == "https") { "Akış güvenli olmayan bir adrese yönlendirildi." }
            require(next.host.equals(original.host, true) && port(next) == port(original)) {
                "Akış farklı bir sunucuya yönlendirildi; güvenlik için kayıt durduruldu."
            }
            require(original.protocol != "https" || next.protocol == "https") { "HTTPS akışı HTTP'ye yönlendirildi." }
            current = next
        }
        error("Akış çok fazla yönlendirme yaptı.")
    }

    private fun safeRecordingError(error: Exception): String {
        val message = error.message.orEmpty()
        return when {
            message.contains("HLS manifest") -> message
            message.contains("MPEG-TS") -> message
            message.contains("HTTP ") -> message.substringBefore('(').take(100)
            message.contains("yönlendir") || message.contains("HTTPS") -> message.take(160)
            else -> "Kayıt başlatılamadı. Kaynak, ağ veya doğrudan MPEG-TS desteğini kontrol et."
        }
    }

    private fun publish(message: String, inProgress: Boolean) {
        main.post { onStatus(message, inProgress) }
    }

    private fun port(url: URL): Int = if (url.port >= 0) url.port else if (url.protocol == "https") 443 else 80

    private fun formatBytes(bytes: Long): String = if (bytes >= 1024L * 1024L) {
        "%.1f MB".format(Locale.ROOT, bytes / (1024.0 * 1024.0))
    } else "${bytes / 1024L} KB"

    companion object {
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val MAX_REDIRECTS = 3
        private const val STATUS_INTERVAL_MS = 5_000L
        private const val MAX_RECORDING_BYTES = 4L * 1024L * 1024L * 1024L
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
