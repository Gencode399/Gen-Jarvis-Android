package com.gen.tvos27

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class IptvPlaylist(
    val id: String,
    val name: String,
    val playlistUrl: String,
    val epgUrl: String = "",
    val addedAt: Long = System.currentTimeMillis()
)

internal data class IptvChannel(
    val id: String,
    val playlistId: String,
    val playlistName: String,
    val name: String,
    val group: String,
    val url: String,
    val logoUrl: String,
    val epgId: String,
    val userAgent: String = "",
    val referer: String = "",
    val catchupType: String = "",
    val catchupDays: Int = 0
)

internal data class IptvProgram(
    val channelId: String,
    val title: String,
    val description: String,
    val startMs: Long,
    val endMs: Long,
    val category: String = ""
)

internal data class IptvLoadResult(
    val playlist: IptvPlaylist,
    val channels: List<IptvChannel>,
    val programsByChannel: Map<String, List<IptvProgram>>,
    val skippedEntries: Int,
    val epgWarning: String? = null
)

/**
 * Local-only playlist vault and deliberately small M3U/XMLTV reader.
 * Playlist/EPG credentials are encrypted with an Android Keystore AES-GCM key; they are never logged.
 */
internal class IptvRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("gen_tvos27_iptv_v1", Context.MODE_PRIVATE)
    private val tvInputCatalogFile by lazy {
        AtomicFile(File(appContext.filesDir, TV_INPUT_CATALOG_FILE))
    }

    @Synchronized
    fun playlists(): List<IptvPlaylist> {
        val encrypted = prefs.getString(VAULT_KEY, null) ?: return emptyList()
        val plain = decrypt(encrypted)
        val array = JSONArray(plain)
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id").take(MAX_ID)
            val name = item.optString("name").take(MAX_NAME)
            val url = item.optString("playlistUrl").take(MAX_URL)
            if (id.isBlank() || name.isBlank() || !isHttpUrl(url)) return@mapNotNull null
            IptvPlaylist(id, name, url, item.optString("epgUrl").take(MAX_URL), item.optLong("addedAt", 0L))
        }
    }

    @Synchronized
    fun savePlaylist(playlist: IptvPlaylist) {
        require(playlist.id.isNotBlank() && playlist.id.length <= MAX_ID) { "Playlist kimliği geçersiz." }
        require(playlist.name.trim().isNotEmpty() && playlist.name.length <= MAX_NAME) { "Playlist adı 1–80 karakter olmalı." }
        require(playlist.playlistUrl.length <= MAX_URL && isHttpUrl(playlist.playlistUrl)) { "M3U adresi http:// veya https:// ile başlamalı." }
        require(playlist.epgUrl.isBlank() || (playlist.epgUrl.length <= MAX_URL && isHttpUrl(playlist.epgUrl))) { "EPG adresi http:// veya https:// ile başlamalı." }
        val items = playlists().filterNot { it.id == playlist.id } + playlist.copy(name = playlist.name.trim())
        val json = JSONArray()
        items.forEach { source ->
            json.put(JSONObject().put("id", source.id).put("name", source.name)
                .put("playlistUrl", source.playlistUrl).put("epgUrl", source.epgUrl).put("addedAt", source.addedAt))
        }
        prefs.edit().putString(VAULT_KEY, encrypt(json.toString())).apply()
    }

    @Synchronized
    fun removePlaylist(id: String) {
        val items = playlists().filterNot { it.id == id }
        if (items.isEmpty()) {
            prefs.edit().remove(VAULT_KEY).apply()
            return
        }
        val json = JSONArray()
        items.forEach { source ->
            json.put(JSONObject().put("id", source.id).put("name", source.name)
                .put("playlistUrl", source.playlistUrl).put("epgUrl", source.epgUrl).put("addedAt", source.addedAt))
        }
        prefs.edit().putString(VAULT_KEY, encrypt(json.toString())).apply()
    }

    /**
     * Keep only the opaque TV-input channel index at rest. Stream URLs and headers are encrypted;
     * TvProvider receives the stable channel hash, not provider credentials.
     */
    @Synchronized
    fun saveTvInputCatalog(channels: List<IptvChannel>): List<IptvChannel> {
        val catalog = channels.asSequence()
            .filter { it.id.isNotBlank() && it.name.isNotBlank() && it.url.length <= MAX_URL && isHttpUrl(it.url) }
            .distinctBy { it.id }
            .take(MAX_TV_INPUT_CHANNELS)
            .map { channel ->
                channel.copy(
                    name = channel.name.take(MAX_NAME),
                    group = channel.group.take(MAX_NAME),
                    url = channel.url.take(MAX_URL),
                    logoUrl = "",
                    epgId = "",
                    userAgent = channel.userAgent.take(MAX_HEADER),
                    referer = channel.referer.take(MAX_HEADER),
                    catchupType = "",
                    catchupDays = 0
                )
            }.toList()
        val json = JSONArray()
        catalog.forEach { channel ->
            json.put(JSONObject()
                .put("id", channel.id)
                .put("playlistId", channel.playlistId)
                .put("playlistName", channel.playlistName)
                .put("name", channel.name)
                .put("group", channel.group)
                .put("url", channel.url)
                .put("userAgent", channel.userAgent)
                .put("referer", channel.referer))
        }
        val encrypted = encrypt(json.toString()).toByteArray(Charsets.UTF_8)
        require(encrypted.size <= MAX_TV_INPUT_CATALOG_BYTES) {
            "TV rehberi kataloğu güvenli boyut sınırını aşıyor."
        }
        var output: FileOutputStream? = null
        try {
            output = tvInputCatalogFile.startWrite()
            output.write(encrypted)
            tvInputCatalogFile.finishWrite(output)
            output = null
        } catch (error: Exception) {
            output?.let { runCatching { tvInputCatalogFile.failWrite(it) } }
            throw error
        }
        return catalog
    }

    @Synchronized
    fun removeTvInputPlaylist(playlistId: String): Set<String> {
        if (!tvInputCatalogFile.baseFile.exists()) return emptySet()
        val catalog = tvInputCatalog()
        val removed = catalog.filter { it.playlistId == playlistId }.mapTo(HashSet()) { it.id }
        if (removed.isNotEmpty()) saveTvInputCatalog(catalog.filterNot { it.playlistId == playlistId })
        return removed
    }

    @Synchronized
    fun tvInputCatalog(): List<IptvChannel> {
        val encoded = tvInputCatalogFile.openRead().use { input ->
            String(readLimited(input, MAX_TV_INPUT_CATALOG_BYTES), Charsets.UTF_8)
        }
        val array = JSONArray(decrypt(encoded))
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id").take(MAX_ID)
            val playlistId = item.optString("playlistId").take(MAX_ID)
            val playlistName = item.optString("playlistName").take(MAX_NAME)
            val name = item.optString("name").take(MAX_NAME)
            val group = item.optString("group").take(MAX_NAME)
            val url = item.optString("url").take(MAX_URL)
            if (id.isBlank() || playlistId.isBlank() || name.isBlank() || !isHttpUrl(url)) return@mapNotNull null
            IptvChannel(
                id = id,
                playlistId = playlistId,
                playlistName = playlistName,
                name = name,
                group = group,
                url = url,
                logoUrl = "",
                epgId = "",
                userAgent = item.optString("userAgent").take(MAX_HEADER),
                referer = item.optString("referer").take(MAX_HEADER)
            )
        }
    }

    fun refresh(source: IptvPlaylist): IptvLoadResult {
        val text = downloadText(source.playlistUrl, MAX_PLAYLIST_BYTES, allowGzip = false)
        val parsed = parseM3u(source, text)
        if (parsed.channels.isEmpty()) {
            return IptvLoadResult(source, emptyList(), emptyMap(), parsed.skipped, "Playlist'te oynatılabilir HTTP/HTTPS kanal bulunamadı.")
        }
        val epgUrl = source.epgUrl.ifBlank { parsed.discoveredEpgUrl }
        if (epgUrl.isBlank()) {
            return IptvLoadResult(source, parsed.channels, emptyMap(), parsed.skipped, "Bu playlist'te EPG adresi yok. İstersen playlist ayarlarından XMLTV URL ekle.")
        }
        return try {
            val xml = downloadText(epgUrl, MAX_EPG_BYTES, allowGzip = true)
            val (programs, names) = parseXmltv(xml)
            val mapped = mapPrograms(parsed.channels, programs, names)
            val warning = if (mapped.values.none { it.isNotEmpty() }) {
                "EPG indirildi ancak playlist kanallarıyla eşleşen program bulunamadı. tvg-id/ad eşleşmesini ve sağlayıcı verisini kontrol et."
            } else null
            IptvLoadResult(source, parsed.channels, mapped, parsed.skipped, warning)
        } catch (e: Exception) {
            IptvLoadResult(source, parsed.channels, emptyMap(), parsed.skipped, safeMessage(e, "EPG indirilemedi."))
        }
    }

    private data class ParsedPlaylist(
        val channels: List<IptvChannel>,
        val skipped: Int,
        val discoveredEpgUrl: String
    )

    private data class PendingChannel(
        val name: String,
        val group: String,
        val logo: String,
        val epgId: String,
        val userAgent: String,
        val referer: String,
        val catchupType: String,
        val catchupDays: Int
    )

    private fun parseM3u(source: IptvPlaylist, text: String): ParsedPlaylist {
        val result = ArrayList<IptvChannel>()
        var pending: PendingChannel? = null
        var groupOverride = ""
        var userAgentOverride = ""
        var refererOverride = ""
        var discoveredEpg = ""
        var skipped = 0
        val lines = text.lineSequence().take(MAX_PLAYLIST_LINES)
        val attributePattern = Regex("""([A-Za-z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))""")

        for (rawLine in lines) {
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    val attrs = attributes(line, attributePattern)
                    discoveredEpg = (attrs["url-tvg"] ?: attrs["x-tvg-url"] ?: "").trim()
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    if (pending != null) skipped++
                    val comma = line.indexOf(',')
                    val metadata = if (comma >= 0) line.substring(0, comma) else line
                    val attrs = attributes(metadata, attributePattern)
                    val display = if (comma >= 0) line.substring(comma + 1).trim() else ""
                    pending = PendingChannel(
                        name = (display.ifBlank { attrs["tvg-name"].orEmpty() }).take(MAX_NAME),
                        group = (attrs["group-title"] ?: groupOverride).take(MAX_NAME),
                        logo = attrs["tvg-logo"].orEmpty().take(MAX_URL),
                        epgId = attrs["tvg-id"].orEmpty().take(MAX_ID),
                        userAgent = (attrs["http-user-agent"] ?: userAgentOverride).take(MAX_HEADER),
                        referer = (attrs["http-referrer"] ?: attrs["http-referer"] ?: refererOverride).take(MAX_HEADER),
                        catchupType = attrs["catchup-type"].orEmpty().take(80),
                        catchupDays = attrs["catchup-days"]?.toIntOrNull()?.coerceIn(0, 365) ?: 0
                    )
                    groupOverride = ""
                    userAgentOverride = ""
                    refererOverride = ""
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> groupOverride = line.substringAfter(':').trim().take(MAX_NAME)
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val option = line.substringAfter(':')
                    val key = option.substringBefore('=').trim().lowercase(Locale.ROOT)
                    val value = option.substringAfter('=', "").trim().take(MAX_HEADER)
                    if (key == "http-user-agent") {
                        userAgentOverride = value
                        pending = pending?.copy(userAgent = value)
                    }
                    if (key == "http-referrer" || key == "http-referer") {
                        refererOverride = value
                        pending = pending?.copy(referer = value)
                    }
                }
                line.startsWith('#') -> Unit
                pending != null -> {
                    val meta = pending!!
                    pending = null
                    try {
                        val resolved = URL(URL(source.playlistUrl), line).toExternalForm()
                        require(isHttpUrl(resolved))
                        val channelName = meta.name.trim().take(MAX_NAME)
                        require(channelName.isNotBlank()) { "Kaynakta kanal adı yok." }
                        val group = meta.group.ifBlank { "Diğer" }.take(MAX_NAME)
                        val channelId = digest("${source.id}|$resolved")
                        result.add(IptvChannel(
                            id = channelId, playlistId = source.id, playlistName = source.name,
                            name = channelName, group = group, url = resolved,
                            logoUrl = meta.logo, epgId = meta.epgId, userAgent = meta.userAgent,
                            referer = meta.referer, catchupType = meta.catchupType, catchupDays = meta.catchupDays
                        ))
                        if (result.size >= MAX_CHANNELS) break
                    } catch (_: Exception) { skipped++ }
                }
            }
        }
        if (pending != null) skipped++
        if (discoveredEpg.isNotBlank()) {
            discoveredEpg = runCatching { URL(URL(source.playlistUrl), discoveredEpg).toExternalForm() }.getOrDefault("")
            if (!isHttpUrl(discoveredEpg)) discoveredEpg = ""
        }
        return ParsedPlaylist(result, skipped, discoveredEpg)
    }

    private fun attributes(line: String, pattern: Regex): Map<String, String> {
        val result = HashMap<String, String>()
        pattern.findAll(line).forEach { match ->
            val key = match.groupValues[1].lowercase(Locale.ROOT)
            val value = match.groupValues.drop(2).firstOrNull { it.isNotEmpty() }.orEmpty()
            result[key] = value
        }
        return result
    }

    private fun parseXmltv(xml: String): Pair<Map<String, List<IptvProgram>>, Map<String, String>> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        runCatching { parser.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { parser.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        parser.setInput(StringReader(xml))
        val programs = HashMap<String, MutableList<IptvProgram>>()
        val channelNames = HashMap<String, String>()
        var programmeCount = 0
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            when (parser.name.lowercase(Locale.ROOT)) {
                "channel" -> {
                    val id = parser.getAttributeValue(null, "id")?.take(MAX_ID).orEmpty()
                    if (id.isNotBlank()) {
                        val name = readXmltvChannel(parser).take(MAX_NAME)
                        if (name.isNotBlank()) channelNames[id] = name
                    } else skipXmlTag(parser, "channel")
                }
                "programme" -> {
                    if (programmeCount >= MAX_PROGRAMMES) {
                        skipXmlTag(parser, "programme")
                        continue
                    }
                    val channelId = parser.getAttributeValue(null, "channel")?.take(MAX_ID).orEmpty()
                    val start = parseXmltvTime(parser.getAttributeValue(null, "start"))
                    val end = parseXmltvTime(parser.getAttributeValue(null, "stop"))
                    val data = readXmltvProgramme(parser)
                    if (channelId.isNotBlank() && start > 0L && end > start && data.first.isNotBlank()) {
                        programs.getOrPut(channelId) { ArrayList() }.add(
                            IptvProgram(channelId, data.first, data.second, start, end, data.third)
                        )
                        programmeCount++
                    }
                }
            }
        }
        val sorted = programs.mapValues { (_, values) -> values.sortedBy { it.startMs } }
        return sorted to channelNames
    }

    private fun readXmltvChannel(parser: XmlPullParser): String {
        val targetDepth = parser.depth
        var displayName = ""
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.END_TAG && parser.depth == targetDepth) break
            if (parser.eventType == XmlPullParser.START_TAG && parser.name.equals("display-name", true)) {
                val value = parser.nextText().trim().take(MAX_NAME)
                if (displayName.isBlank() && value.isNotBlank()) displayName = value
            }
        }
        return displayName
    }

    private fun readXmltvProgramme(parser: XmlPullParser): Triple<String, String, String> {
        val targetDepth = parser.depth
        var title = ""
        var description = ""
        var category = ""
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.END_TAG && parser.depth == targetDepth) break
            if (parser.eventType != XmlPullParser.START_TAG) continue
            when (parser.name.lowercase(Locale.ROOT)) {
                "title" -> if (title.isBlank()) title = parser.nextText().trim().take(MAX_TEXT)
                "desc" -> if (description.isBlank()) description = parser.nextText().trim().take(MAX_TEXT)
                "category" -> if (category.isBlank()) category = parser.nextText().trim().take(MAX_NAME)
            }
        }
        return Triple(title, description, category)
    }

    private fun skipXmlTag(parser: XmlPullParser, tag: String) {
        val targetDepth = parser.depth
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.END_TAG && parser.depth == targetDepth && parser.name.equals(tag, true)) return
        }
    }

    private fun parseXmltvTime(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        val match = Regex("^(\\d{14})(?:\\s*([+-]\\d{4}))?$" ).matchEntire(value.trim()) ?: return 0L
        val formatted = "${match.groupValues[1]} ${match.groupValues[2].ifBlank { "+0000" }}"
        return runCatching {
            val formatter = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("UTC")
            }
            formatter.parse(formatted)?.time ?: 0L
        }.getOrDefault(0L)
    }

    private fun mapPrograms(
        channels: List<IptvChannel>,
        programs: Map<String, List<IptvProgram>>,
        names: Map<String, String>
    ): Map<String, List<IptvProgram>> {
        val namesToIds = names.entries.groupBy({ foldSearch(it.value) }, { it.key })
        val result = HashMap<String, List<IptvProgram>>()
        channels.forEach { channel ->
            val direct = channel.epgId.takeIf { it.isNotBlank() }?.let { programs[it] }
            val byNameId = namesToIds[foldSearch(channel.name)]?.firstOrNull()
            val byName = byNameId?.let { programs[it] }
            val found = direct ?: byName
            if (!found.isNullOrEmpty()) result[channel.id] = found
        }
        return result
    }

    private fun downloadText(rawUrl: String, maxBytes: Int, allowGzip: Boolean): String {
        require(rawUrl.length <= MAX_URL && isHttpUrl(rawUrl)) { "Kaynak URL'si geçersiz." }
        var current = URL(rawUrl)
        val originalHost = current.host.lowercase(Locale.ROOT)
        val originalPort = effectivePort(current)
        val originalScheme = current.protocol.lowercase(Locale.ROOT)
        var redirects = 0
        while (true) {
            val connection = (current.openConnection() as? HttpURLConnection) ?: error("HTTP bağlantısı açılamadı.")
            connection.instanceFollowRedirects = false
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.useCaches = false
            connection.requestMethod = "GET"
            connection.setRequestProperty("User-Agent", "GenTVOS27/27.0")
            connection.setRequestProperty("Accept", if (allowGzip) "application/xml,text/xml,*/*" else "audio/x-mpegurl,application/vnd.apple.mpegurl,text/plain,*/*")
            connection.setRequestProperty("Accept-Encoding", "gzip")
            try {
                val status = connection.responseCode
                if (status in REDIRECT_CODES) {
                    if (++redirects > MAX_REDIRECTS) error("Kaynak çok fazla yönlendirme yaptı.")
                    val location = connection.getHeaderField("Location") ?: error("Kaynak yönlendirmesi geçersiz.")
                    val next = URL(current, location)
                    require(isHttpUrl(next.toExternalForm())) { "Kaynak güvenli olmayan bir adrese yönlendirdi." }
                    require(next.host.lowercase(Locale.ROOT) == originalHost && effectivePort(next) == originalPort) {
                        "Kaynak farklı bir sunucuya yönlendirdi; güvenlik için istek durduruldu."
                    }
                    require(originalScheme != "https" || next.protocol.equals("https", true)) { "HTTPS kaynağı HTTP'ye yönlendirildi; istek durduruldu." }
                    current = next
                    continue
                }
                if (status !in 200..299) error("Kaynak HTTP $status yanıtı verdi.")
                val raw = connection.inputStream
                val encodingGzip = connection.getHeaderField("Content-Encoding")?.contains("gzip", true) == true
                val urlGzip = allowGzip && current.path.lowercase(Locale.ROOT).endsWith(".gz")
                val stream = if (encodingGzip || urlGzip) GZIPInputStream(raw) else raw
                val bytes = stream.use { readLimited(it, maxBytes) }
                val text = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
                require(!text.trimStart().startsWith("<!DOCTYPE", true)) { "XML DTD içeriği güvenlik nedeniyle kabul edilmedi." }
                return text
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > maxBytes) error("Kaynak boyut sınırını aştı; işlem durduruldu.")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(cipher.iv.size + encrypted.size)
        System.arraycopy(cipher.iv, 0, combined, 0, cipher.iv.size)
        System.arraycopy(encrypted, 0, combined, cipher.iv.size, encrypted.size)
        return android.util.Base64.encodeToString(combined, android.util.Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
        require(combined.size > GCM_IV_BYTES + GCM_TAG_BYTES / 8) { "Yerel playlist kasası bozuk." }
        val iv = combined.copyOfRange(0, GCM_IV_BYTES)
        val encrypted = combined.copyOfRange(GCM_IV_BYTES, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(GCM_TAG_BYTES, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    private fun keystoreKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun effectivePort(url: URL): Int = if (url.port >= 0) url.port else if (url.protocol.equals("https", true)) 443 else 80

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(Locale.ROOT, it) }

    private fun safeMessage(error: Exception, fallback: String): String {
        val message = error.message.orEmpty()
        // Never surface a URL, which may contain playlist credentials, in the UI.
        return when {
            message.contains("HTTP ") -> message.substringBefore('(').take(100)
            message.contains("boyut sınırını") -> message
            message.contains("yönlendir") || message.contains("HTTPS") || message.contains("DTD") -> message.take(160)
            else -> fallback
        }
    }

    companion object {
        private const val VAULT_KEY = "encrypted_playlists"
        private const val KEY_ALIAS = "gentv_iptv_vault_aes_gcm_v1"
        private const val MAX_ID = 200
        private const val MAX_NAME = 80
        private const val MAX_HEADER = 512
        private const val MAX_TEXT = 4000
        private const val MAX_URL = 4096
        private const val MAX_PLAYLIST_BYTES = 16 * 1024 * 1024
        private const val MAX_EPG_BYTES = 80 * 1024 * 1024
        private const val MAX_TV_INPUT_CHANNELS = 10_000
        private const val MAX_TV_INPUT_CATALOG_BYTES = 8 * 1024 * 1024
        private const val TV_INPUT_CATALOG_FILE = "iptv-tv-input-catalog-v1.enc"
        private const val MAX_PLAYLIST_LINES = 600_000
        private const val MAX_CHANNELS = 20_000
        private const val MAX_PROGRAMMES = 300_000
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 20_000
        private const val MAX_REDIRECTS = 3
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BYTES = 128
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

        fun newPlaylist(name: String, m3uUrl: String, epgUrl: String = ""): IptvPlaylist = IptvPlaylist(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            playlistUrl = m3uUrl.trim(),
            epgUrl = epgUrl.trim()
        )

        fun foldSearch(value: String): String = java.text.Normalizer.normalize(
            value.trim().lowercase(Locale.forLanguageTag("tr-TR")).replace('ı', 'i'),
            java.text.Normalizer.Form.NFD
        ).filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }

        private fun isHttpUrl(value: String): Boolean = runCatching {
            val url = URL(value)
            (url.protocol.equals("http", true) || url.protocol.equals("https", true)) && url.host.isNotBlank()
        }.getOrDefault(false)
    }
}
