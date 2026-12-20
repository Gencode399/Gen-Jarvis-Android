package com.gen.tvos27

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import java.io.File
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Original, local-first IPTV surface for Android TV. No bundled channels or programme data. */
class IptvActivity : Activity() {
    private enum class Page { HOME, LIVE, GUIDE, VOD, RECORDINGS, SEARCH, PLAYLISTS, SETTINGS, MULTIVIEW, PLAYER }

    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val repository by lazy { IptvRepository(this) }
    private val recorder by lazy(LazyThreadSafetyMode.NONE) {
        IptvRecorder(this) { message, inProgress ->
            recorderMessage = message
            if (!isFinishing && !isDestroyed) {
                playerRecordStatus?.text = message
                playerRecordButton?.text = if (recorder.isBusy) "Kaydı durdur" else "Kaydı başlat"
                recordingPageStatus?.text = message
                if (page == Page.RECORDINGS && !inProgress) renderPage()
            }
        }
    }

    private lateinit var root: FrameLayout
    private lateinit var pageContent: LinearLayout
    private var page = Page.HOME
    private var playerReturnPage = Page.LIVE
    private var loaded = linkedMapOf<String, IptvLoadResult>()
    private var loading = false
    private var playlistSources: List<IptvPlaylist> = emptyList()
    private var sourceErrors = hashMapOf<String, String>()
    private var storageError: String? = null
    private var selectedGroup = "Tümü"
    private var selectedChannel: IptvChannel? = null
    private var activeChannel: IptvChannel? = null
    private var activeLocalFile: File? = null
    private var activeMediaPlayer: MediaPlayer? = null
    private var playerVideo: VideoView? = null
    private var playerOverlay: LinearLayout? = null
    private var playerRecordStatus: TextView? = null
    private var playerRecordButton: TextView? = null
    private var playerToggleButton: TextView? = null
    private var recordingPageStatus: TextView? = null
    private var previewVideo: VideoView? = null
    private var previewLabel: TextView? = null
    private var previewChannelId: String? = null
    private var previewTask: Runnable? = null
    private var playerStatus = ""
    private var recorderMessage = ""
    private var currentGroupLabel: TextView? = null
    private var vodQuery = ""
    private var searchQuery = ""
    private var multiviewTiles = mutableListOf<MultiTile>()
    private var multiviewAudioIndex = 0
    private var osdHideTask: Runnable? = null
    private var previousSystemUiVisibility = 0

    private data class MultiTile(val frame: FrameLayout, val video: VideoView, var channel: IptvChannel? = null, var player: MediaPlayer? = null)
    private data class SearchHit(val title: String, val detail: String, val channel: IptvChannel, val program: IptvProgram? = null)

    private val uiPrefs by lazy { getSharedPreferences("gen_tvos27_iptv_ui_v1", MODE_PRIVATE) }
    private val favourites: MutableSet<String>
        get() = uiPrefs.getStringSet("favorites", emptySet())?.toMutableSet() ?: mutableSetOf()
    private var streamLimit: Int
        get() = uiPrefs.getInt("stream_limit", 1).coerceIn(1, 4)
        set(value) { uiPrefs.edit().putInt("stream_limit", value.coerceIn(1, 4)).apply() }

    private val allChannels: List<IptvChannel>
        get() = loaded.values.flatMap { it.channels }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(5, 7, 11)
        window.navigationBarColor = Color.rgb(5, 7, 11)
        window.setBackgroundDrawableResource(android.R.color.black)
        previousSystemUiVisibility = window.decorView.systemUiVisibility
        resetRoot()
        try {
            playlistSources = repository.playlists()
        } catch (_: Exception) {
            storageError = "Şifreli yerel playlist kasası açılamadı. Veriler korunuyor; playlist'i yeniden eklemeden önce uygulama anahtar deposunu kontrol et."
        }
        renderPage()
        if (playlistSources.isNotEmpty()) refreshAllSources()
    }

    private fun resetRoot() {
        if (::root.isInitialized) root.removeAllViews() else root = FrameLayout(this)
        root.setBackgroundColor(BG)
        setContentView(root)
    }

    private fun renderPage() {
        if (page == Page.PLAYER) {
            renderPlayer()
            return
        }
        stopPreview()
        if (page == Page.MULTIVIEW && multiviewTiles.isNotEmpty()) stopMultiView()
        playerOverlay = null
        playerRecordStatus = null
        playerRecordButton = null
        playerToggleButton = null
        recordingPageStatus = null
        window.decorView.systemUiVisibility = previousSystemUiVisibility
        resetRoot()
        val shell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(shell, FrameLayout.LayoutParams(-1, -1))
        pageContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(42), dp(22), dp(42), dp(34))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        scroll.addView(pageContent, FrameLayout.LayoutParams(-1, -2))
        shell.addView(buildHeader(), LinearLayout.LayoutParams(-1, -2))
        shell.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        when (page) {
            Page.HOME -> buildHome()
            Page.LIVE -> buildLive()
            Page.GUIDE -> buildGuide()
            Page.VOD -> buildVod()
            Page.RECORDINGS -> buildRecordings()
            Page.SEARCH -> buildSearch()
            Page.PLAYLISTS -> buildPlaylists()
            Page.SETTINGS -> buildSettings()
            Page.MULTIVIEW -> buildMultiview()
            Page.PLAYER -> Unit
        }
    }

    private fun buildHeader(): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(38), dp(18), dp(38), dp(10))
            setBackgroundColor(0xff080a0e.toInt())
        }
        val brandRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val brandBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brandBlock.addView(label("GEN TV  /  IPTV", 11, GOLD).apply { letterSpacing = .18f })
        brandBlock.addView(label(pageTitle(page), 22, WHITE).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); setPadding(0, dp(3), 0, 0) })
        brandRow.addView(brandBlock, LinearLayout.LayoutParams(0, -2, 1f))
        val counts = label(
            when {
                loading -> "Kaynak verisi yükleniyor…"
                playlistSources.isEmpty() -> "Yerel playlist eklenmedi"
                else -> "${playlistSources.size} kaynak  ·  ${allChannels.size} kanal"
            }, 12, MUTED
        ).apply { gravity = Gravity.CENTER_VERTICAL }
        brandRow.addView(counts, LinearLayout.LayoutParams(-2, dp(48)))
        brandRow.addView(actionButton("⌕  Ara", { navigate(Page.SEARCH) }).apply { layoutParams = marginParams(dp(100), dp(42), 14, 0) })
        wrap.addView(brandRow)

        val navScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFocusable = false
            clipToPadding = false
            setPadding(0, dp(12), 0, dp(5))
        }
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val entries = listOf(
            Page.HOME to "Ana sayfa", Page.LIVE to "Canlı", Page.GUIDE to "Rehber",
            Page.VOD to "VOD", Page.RECORDINGS to "Kayıtlar", Page.MULTIVIEW to "Çoklu ekran",
            Page.PLAYLISTS to "Playlistler", Page.SETTINGS to "Ayarlar"
        )
        entries.forEach { (target, title) ->
            nav.addView(navChip(title, page == target) { navigate(target) }, marginParams(-2, dp(42), 0, 9))
        }
        navScroll.addView(nav)
        wrap.addView(navScroll)
        return wrap
    }

    private fun buildHome() {
        val current = activeChannel?.let { nowProgram(it) }
        val hero = panel().apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(30), dp(24), dp(30), dp(25))
            background = gradient(0xff20242a.toInt(), 0xff101216.toInt(), dp(26), 0xff5a482b.toInt())
        }
        hero.addView(label(if (current != null) "ŞİMDİ OYNATILIYOR" else "GEN TV OS 27  ·  KİŞİSEL MEDYA", 10, GOLD).apply { letterSpacing = .18f })
        hero.addView(label(current?.title ?: "Kendi IPTV kaynağını bağla", 27, WHITE).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, dp(9), 0, dp(6))
        })
        val sub = when {
            current != null && activeChannel != null -> "${activeChannel!!.name}  ·  ${timeRange(current.startMs, current.endMs)}"
            activeChannel != null -> "${activeChannel!!.name}  ·  EPG bilgisi bu kanal için yok"
            playlistSources.isEmpty() -> "M3U adresini ekle. Kanal ve program verisi yalnızca kendi kaynağından gelir."
            loading -> "Playlist ve EPG verisi gerçek kaynaktan alınıyor."
            allChannels.isEmpty() -> "Kaynak eklendi; oynatılabilir kanal bulunamadı. Playlist biçimini kontrol et."
            else -> "${allChannels.size} gerçek kanal yüklendi  ·  İçerik sağlayıcıdan gelir, uygulama içerik sunmaz."
        }
        hero.addView(label(sub, 13, MUTED))
        val heroActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(20), 0, 0) }
        heroActions.addView(actionButton("Canlı kanallar", { navigate(Page.LIVE) }), marginParams(-2, dp(44), 0, 10))
        heroActions.addView(actionButton("Rehber", { navigate(Page.GUIDE) }), marginParams(-2, dp(44), 0, 10))
        heroActions.addView(actionButton(if (playlistSources.isEmpty()) "Playlist ekle" else "Playlist yönet", { navigate(Page.PLAYLISTS) }), marginParams(-2, dp(44), 0, 10))
        hero.addView(heroActions)
        pageContent.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(24) })

        if (storageError != null) pageContent.addView(emptyCard("Yerel kasa açılamadı", storageError!!, null))
        if (loading) pageContent.addView(infoCard("Kaynaklar yenileniyor", "İndirme arka planda sürüyor. EPG yoksa gerçek veri gelene kadar program kartı gösterilmez."))
        if (playlistSources.isEmpty()) {
            pageContent.addView(emptyCard("Henüz playlist yok", "M3U URL'ni cihazda şifreli sakla. Hesap, bulut veya demo kanal kullanılmıyor.", "Playlist ekle") { navigate(Page.PLAYLISTS); showPlaylistDialog(null) })
            pageContent.addView(infoCard("Gizlilik", "Playlist ve EPG URL'leri Android Keystore anahtarıyla yerel uygulama alanında şifrelenir. URL'de parola varsa HTTPS tercih et; HTTP şifreli taşıma sağlamaz."))
            return
        }
        val favChannels = allChannels.filter { favourites.contains(it.id) }
        addChannelRail("Favoriler", favChannels, "Henüz favori kanal seçilmedi.")
        val historyIds = history().mapNotNull { id -> allChannels.firstOrNull { it.id == id } }
        addChannelRail("Son izlenenler", historyIds, "Henüz kanal izlenmedi.")
        pageContent.addView(section("Kaynaklar"))
        playlistSources.forEach { source ->
            val loadedResult = loaded[source.id]
            val err = sourceErrors[source.id]
            val detail = when {
                loading && loadedResult == null -> "Kaynak yükleniyor…"
                err != null -> err
                loadedResult == null -> "Henüz yüklenmedi"
                else -> "${loadedResult.channels.size} kanal" + (loadedResult.epgWarning?.let { "  ·  $it" } ?: "  ·  EPG eşleşmesi mevcut")
            }
            pageContent.addView(infoCard(source.name, detail))
        }
    }

    private fun addChannelRail(title: String, items: List<IptvChannel>, emptyMessage: String) {
        pageContent.addView(section(title))
        if (items.isEmpty()) {
            pageContent.addView(label(emptyMessage, 12, MUTED).apply { setPadding(dp(4), dp(4), 0, dp(16)) })
            return
        }
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isFocusable = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        items.take(20).forEach { channel -> row.addView(channelCard(channel, dp(245), 112)) }
        scroll.addView(row)
        pageContent.addView(scroll, LinearLayout.LayoutParams(-1, dp(128)).apply { bottomMargin = dp(14) })
    }

    private fun buildLive() {
        pageContent.addView(label("Canlı yayınlar", 25, WHITE).apply { setPadding(0, 0, 0, dp(6)) })
        pageContent.addView(label("Kanalı seçerek önizle; OK ile oynat, uzun basışla favori ve kanal işlemlerini aç.", 12, MUTED).apply { setPadding(0, 0, 0, dp(18)) })
        if (loading && allChannels.isEmpty()) {
            pageContent.addView(emptyCard("Kanallar yükleniyor", "Playlist içeriği arka planda okunuyor. Sahte kanal listesi gösterilmiyor.", null))
            return
        }
        if (allChannels.isEmpty()) {
            pageContent.addView(emptyCard("Canlı kanal yok", "Önce bir M3U playlist ekle. Geçersiz, adsız veya desteklenmeyen URL satırları oynatılabilir listeye alınmaz.", "Playlist ekle") { navigate(Page.PLAYLISTS); showPlaylistDialog(null) })
            return
        }
        val groups = listOf("Tümü") + allChannels.map { it.group }.distinct().sortedBy { IptvRepository.foldSearch(it) }
        if (selectedGroup !in groups) selectedGroup = "Tümü"
        val filtered = if (selectedGroup == "Tümü") allChannels else allChannels.filter { it.group == selectedGroup }
        val body = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        val groupColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, dp(14), 0) }
        groupColumn.addView(label("GRUPLAR", 10, GOLD).apply { setPadding(dp(6), 0, 0, dp(9)) })
        val groupScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val groupList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        groups.forEach { group ->
            groupList.addView(actionButton(group, { selectedGroup = group; renderPage() }, selectedGroup == group).apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }, LinearLayout.LayoutParams(dp(185), dp(44)).apply { bottomMargin = dp(6) })
        }
        groupScroll.addView(groupList)
        groupColumn.addView(groupScroll, LinearLayout.LayoutParams(dp(190), dp(490)))
        body.addView(groupColumn)

        val channelColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), 0, dp(16), 0) }
        channelColumn.addView(label("KANALLAR  ·  ${filtered.size}", 10, GOLD).apply { setPadding(dp(5), 0, 0, dp(9)) })
        val channelScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val channelList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        filtered.forEach { channel ->
            val row = channelRow(channel)
            channelList.addView(row, LinearLayout.LayoutParams(dp(390), dp(66)).apply { bottomMargin = dp(6) })
        }
        channelScroll.addView(channelList)
        channelColumn.addView(channelScroll, LinearLayout.LayoutParams(dp(410), dp(490)))
        body.addView(channelColumn)

        val previewColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
        previewColumn.addView(label("ÖNİZLEME", 10, GOLD).apply { setPadding(dp(5), 0, 0, dp(9)) })
        val previewFrame = FrameLayout(this).apply {
            background = rounded(0xff050607.toInt(), 0xff48402f.toInt(), dp(18), dp(1))
        }
        val preview = VideoView(this).apply {
            isFocusable = false
            isFocusableInTouchMode = false
            setOnErrorListener { _, what, extra ->
                previewLabel?.text = "Önizleme açılamadı · kaynak/format $what/$extra"
                true
            }
            setOnPreparedListener { player ->
                player.setVolume(0f, 0f)
                if (page == Page.LIVE && previewChannelId != null) player.start()
            }
        }
        previewVideo = preview
        previewFrame.addView(preview, FrameLayout.LayoutParams(-1, -1))
        val previewStatus = label("Bir kanala odaklan; gerçek stream önizlemesi başlar.", 12, MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(12), dp(22), dp(12))
        }
        previewLabel = previewStatus
        previewFrame.addView(previewStatus, FrameLayout.LayoutParams(-1, -1))
        previewColumn.addView(previewFrame, LinearLayout.LayoutParams(-1, dp(250)))
        val selected = selectedChannel?.takeIf { filtered.any { item -> item.id == it.id } } ?: filtered.firstOrNull()
        val nowInfo = selected?.let { channelNowNext(it) }.orEmpty()
        val channelInfo = label(nowInfo, 13, WHITE).apply { setPadding(dp(3), dp(12), dp(3), dp(6)) }
        currentGroupLabel = channelInfo
        previewColumn.addView(channelInfo)
        previewColumn.addView(label("Önizleme tek akış açar. Playlist/sağlayıcı bağlantı sınırı ve cihaz kapasitesi farklı olabilir.", 11, MUTED).apply { setPadding(dp(3), dp(4), dp(3), dp(12)) })
        val playButton = actionButton("Seçili kanalı oynat", { selectedChannel?.let(::playChannel) })
        previewColumn.addView(playButton, LinearLayout.LayoutParams(dp(210), dp(44)))
        body.addView(previewColumn, LinearLayout.LayoutParams(0, -2, 1f))
        pageContent.addView(body, LinearLayout.LayoutParams(-1, dp(520)))
        if (selected != null) {
            selectedChannel = selected
            schedulePreview(selected)
            currentGroupLabel?.text = channelNowNext(selected)
        }
    }

    private fun channelRow(channel: IptvChannel): View {
        val active = activeChannel?.id == channel.id
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            isLongClickable = true
            background = rounded(if (active) 0xff25241f.toInt() else CARD, if (active) GOLD else STROKE, dp(14), dp(1))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnFocusChangeListener { view, focused ->
                view.background = rounded(if (focused || active) 0xff25241f.toInt() else CARD, if (focused) GOLD else if (active) GOLD else STROKE, dp(14), dp(1))
                if (focused) {
                    selectedChannel = channel
                    currentGroupLabel?.text = channelNowNext(channel)
                    schedulePreview(channel)
                }
            }
            setOnClickListener { playChannel(channel) }
            setOnLongClickListener { showChannelActions(channel); true }
        }
        val marker = label("${channel.name.take(1).uppercase(Locale.forLanguageTag("tr-TR"))}", 15, GOLD).apply {
            gravity = Gravity.CENTER
            background = rounded(0xff30302b.toInt(), 0xff53452f.toInt(), dp(11), dp(1))
        }
        row.addView(marker, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(11) })
        val textBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        textBlock.addView(label(channel.name, 14, WHITE).apply { maxLines = 1 })
        textBlock.addView(label("${channel.group}  ·  ${nowProgram(channel)?.title ?: "EPG yok"}", 10, MUTED).apply { maxLines = 1; setPadding(0, dp(4), 0, 0) })
        row.addView(textBlock, LinearLayout.LayoutParams(0, -1, 1f))
        row.addView(label(if (favourites.contains(channel.id)) "★" else "›", 18, if (favourites.contains(channel.id)) GOLD else MUTED).apply { gravity = Gravity.CENTER })
        return row
    }

    private fun buildGuide() {
        pageContent.addView(label("TV rehberi", 25, WHITE).apply { setPadding(0, 0, 0, dp(6)) })
        pageContent.addView(label("XMLTV/playlist verisiyle eşleşen programlar. Zaman çizgisi cihazın yerel saatini kullanır.", 12, MUTED).apply { setPadding(0, 0, 0, dp(18)) })
        val channels = allChannels
        if (channels.isEmpty()) {
            pageContent.addView(emptyCard("Rehber için kaynak gerekli", "Önce M3U ekle. Program verisi playlist veya XMLTV kaynağından gelir.", "Playlist ekle") { navigate(Page.PLAYLISTS); showPlaylistDialog(null) })
            return
        }
        val hasGuide = channels.any { programs(it).isNotEmpty() }
        if (!hasGuide) {
            val warnings = loaded.values.mapNotNull { it.epgWarning }.distinct().joinToString(" ")
            pageContent.addView(emptyCard("Bu kaynaklarda eşleşen program verisi yok", warnings.ifBlank { "EPG henüz yüklenmedi veya kanal kimlikleri eşleşmedi." }, "Playlist ayarları") { navigate(Page.PLAYLISTS) })
            return
        }
        val now = System.currentTimeMillis()
        val start = now / HALF_HOUR_MS * HALF_HOUR_MS
        val span = GUIDE_SPAN_MINUTES
        val scale = GUIDE_DP_PER_MINUTE
        val timelineWidth = dp(span * scale)
        val scrollV = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val scrollH = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = true; isFillViewport = false }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val ruler = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(8)) }
        ruler.addView(label("KANAL", 10, GOLD).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, 0, 0) }, LinearLayout.LayoutParams(dp(220), dp(42)))
        val rulerFrame = FrameLayout(this).apply { background = rounded(0xff15171b.toInt(), STROKE, dp(10), dp(1)) }
        val ticks = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val intervalMinutes = 30
        repeat(span / intervalMinutes) { index ->
            val tickTime = start + index * intervalMinutes * 60_000L
            ticks.addView(label(time(tickTime), 11, if (index == 0) GOLD else MUTED).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), 0, 0, 0)
            }, LinearLayout.LayoutParams(dp(intervalMinutes * scale), dp(42)))
        }
        rulerFrame.addView(ticks, FrameLayout.LayoutParams(timelineWidth, dp(42)))
        ruler.addView(rulerFrame, LinearLayout.LayoutParams(timelineWidth, dp(42)))
        grid.addView(ruler)
        channels.forEach { channel ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(7)) }
            val channelName = actionButton(channel.name, { playChannel(channel) })
            channelName.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            channelName.setPadding(dp(12), dp(8), dp(10), dp(8))
            row.addView(channelName, LinearLayout.LayoutParams(dp(220), dp(66)))
            val line = FrameLayout(this).apply { background = rounded(0xff101216.toInt(), STROKE, dp(9), dp(1)) }
            val programList = programs(channel).filter { it.endMs > start && it.startMs < start + span * 60_000L }
            programList.forEach { program ->
                val offsetMinutes = ((program.startMs - start) / 60_000L).toInt().coerceAtLeast(0)
                val durationMinutes = ((minOf(program.endMs, start + span * 60_000L) - maxOf(program.startMs, start)) / 60_000L).toInt().coerceAtLeast(15)
                val left = dp(offsetMinutes * scale)
                val width = dp((durationMinutes * scale).coerceAtLeast(75))
                val isNow = program.startMs <= now && program.endMs > now
                val cell = actionButton("${time(program.startMs)}  ${program.title}", { showProgram(channel, program) }, isNow).apply {
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    setPadding(dp(9), dp(6), dp(7), dp(6))
                    textSize = 10f
                    maxLines = 2
                    setOnLongClickListener { showProgram(channel, program); true }
                }
                line.addView(cell, FrameLayout.LayoutParams(width, dp(60)).apply { leftMargin = left; gravity = Gravity.CENTER_VERTICAL })
            }
            val nowOffset = ((now - start) / 60_000L).toInt().coerceIn(0, span)
            val nowLine = View(this).apply { setBackgroundColor(GOLD) }
            line.addView(nowLine, FrameLayout.LayoutParams(dp(2), dp(66)).apply { leftMargin = dp(nowOffset * scale); gravity = Gravity.TOP })
            row.addView(line, LinearLayout.LayoutParams(timelineWidth, dp(66)))
            grid.addView(row)
        }
        scrollH.addView(grid)
        scrollV.addView(scrollH)
        pageContent.addView(scrollV, LinearLayout.LayoutParams(-1, dp(590)))
    }

    private fun buildVod() {
        pageContent.addView(label("VOD / Filmler ve diziler", 25, WHITE).apply { setPadding(0, 0, 0, dp(6)) })
        pageContent.addView(label("Yalnız playlist'te gerçekten bulunan gruplar gösterilir; içerik ve metaveri sağlayıcıya aittir.", 12, MUTED).apply { setPadding(0, 0, 0, dp(16)) })
        val vod = allChannels.filter(::isVodChannel)
        if (vod.isEmpty()) {
            pageContent.addView(emptyCard("VOD grubu bulunamadı", "Playlist kaynağı film/dizi grubu sağlamıyor. Bu ekran örnek içerik üretmez.", "Playlist yönet") { navigate(Page.PLAYLISTS) })
            return
        }
        val search = EditText(this).apply {
            hint = "Kaynak başlıklarında ara"
            setSingleLine(true)
            setTextColor(WHITE)
            setHintTextColor(MUTED)
            inputType = InputType.TYPE_CLASS_TEXT
            setText(vodQuery)
        }
        pageContent.addView(search, LinearLayout.LayoutParams(dp(600), dp(54)).apply { bottomMargin = dp(16) })
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pageContent.addView(list)
        fun update(query: String) {
            vodQuery = query
            list.removeAllViews()
            val normalized = IptvRepository.foldSearch(query)
            val matching = vod.filter { normalized.isBlank() || IptvRepository.foldSearch("${it.name} ${it.group}").contains(normalized) }
            matching.take(200).forEach { channel ->
                list.addView(channelCard(channel, -1, 92).apply {
                    layoutParams = LinearLayout.LayoutParams(-1, dp(96)).apply { bottomMargin = dp(7) }
                })
            }
            if (matching.isEmpty()) list.addView(label("Kaynakta bu aramayla eşleşen başlık yok.", 13, MUTED).apply { setPadding(dp(8), dp(12), 0, dp(12)) })
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { update(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        update(vodQuery)
    }

    private fun buildRecordings() {
        pageContent.addView(label("Kayıtlar", 25, WHITE).apply { setPadding(0, 0, 0, dp(6)) })
        pageContent.addView(label("Uygulama içi özel depolamada bulunan gerçek .ts dosyaları.", 12, MUTED).apply { setPadding(0, 0, 0, dp(16)) })
        val files = recorder.recordings()
        if (recorder.isBusy) {
            val status = panel().apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
            status.addView(label("Kayıt sürüyor", 14, WHITE))
            val statusText = label(recorderMessage.ifBlank { "Kaynak akışı yazılıyor." }, 11, GOLD).apply { setPadding(0, dp(6), 0, 0) }
            recordingPageStatus = statusText
            status.addView(statusText)
            pageContent.addView(status, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        }
        if (files.isEmpty()) {
            pageContent.addView(emptyCard("Henüz kayıt dosyası yok", "Kayıt yalnız doğrudan .ts akışlarında desteklenir. HLS, şifreli akış ve EPG üzerinden zamanlanmış kayıt bu sürümde uygulanmadı.", "Canlı kanallara git") { navigate(Page.LIVE) })
            return
        }
        files.forEach { file ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(15), dp(10), dp(14), dp(10))
                background = rounded(CARD, STROKE, dp(14), dp(1))
            }
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            info.addView(label(file.nameWithoutExtension, 15, WHITE))
            info.addView(label("${formatBytes(file.length())}  ·  ${time(file.lastModified())}", 11, MUTED).apply { setPadding(0, dp(4), 0, 0) })
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(actionButton("Oynat", { playRecording(file) }), marginParams(dp(104), dp(42), 8, 0))
            row.addView(actionButton("Sil", { confirmDeleteRecording(file) }, false, warning = true), marginParams(dp(82), dp(42), 8, 0))
            pageContent.addView(row, LinearLayout.LayoutParams(-1, dp(70)).apply { bottomMargin = dp(8) })
        }
    }

    private fun buildSearch() {
        pageContent.addView(label("Birleşik arama", 25, WHITE).apply { setPadding(0, 0, 0, dp(6)) })
        pageContent.addView(label("Kanal, grup ve mevcut EPG programlarında cihaz üzerinde ara. Türkçe I/İ/ı/i ve aksanlar duyarsızdır.", 12, MUTED).apply { setPadding(0, 0, 0, dp(14)) })
        val query = EditText(this).apply {
            hint = "Kanal, film, dizi veya program"
            setSingleLine(true)
            setTextColor(WHITE)
            setHintTextColor(MUTED)
            inputType = InputType.TYPE_CLASS_TEXT
            setText(searchQuery)
        }
        pageContent.addView(query, LinearLayout.LayoutParams(dp(700), dp(54)).apply { bottomMargin = dp(15) })
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pageContent.addView(results)
        fun update(value: String) {
            searchQuery = value
            results.removeAllViews()
            val normalized = IptvRepository.foldSearch(value)
            if (normalized.isBlank()) {
                results.addView(label("Aramaya başla. Sonuçlar yalnızca yüklü playlist ve EPG verisinden üretilir.", 13, MUTED).apply { setPadding(dp(6), dp(10), 0, dp(10)) })
                return
            }
            val hits = ArrayList<SearchHit>()
            for (channel in allChannels) {
                if (IptvRepository.foldSearch("${channel.name} ${channel.group} ${channel.playlistName}").contains(normalized)) {
                    hits.add(SearchHit(channel.name, "Kanal  ·  ${channel.playlistName} / ${channel.group}", channel))
                    if (hits.size >= MAX_SEARCH_HITS) break
                }
            }
            if (hits.size < MAX_SEARCH_HITS) {
                loop@ for (channel in allChannels) {
                    for (program in programs(channel)) {
                        if (IptvRepository.foldSearch("${program.title} ${program.category} ${program.description}").contains(normalized)) {
                            hits.add(SearchHit(program.title, "Program  ·  ${channel.name}  ·  ${timeRange(program.startMs, program.endMs)}", channel, program))
                            if (hits.size >= MAX_SEARCH_HITS) break@loop
                        }
                    }
                }
            }
            hits.forEach { hit ->
                val row = actionButton("${hit.title}\n${hit.detail}", {
                    if (hit.program == null) playChannel(hit.channel) else showProgram(hit.channel, hit.program)
                })
                row.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                row.setPadding(dp(14), dp(10), dp(14), dp(10))
                row.textSize = 12f
                pageContent.run { results.addView(row, LinearLayout.LayoutParams(-1, dp(68)).apply { bottomMargin = dp(6) }) }
            }
            if (hits.isEmpty()) results.addView(label("Yüklü playlist ve EPG içinde eşleşme yok.", 13, MUTED).apply { setPadding(dp(6), dp(10), 0, dp(10)) })
        }
        query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { update(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        update(searchQuery)
        if (searchQuery.isBlank()) query.requestFocus()
    }

    private fun buildPlaylists() {
        pageContent.addView(label("Playlist yönetimi", 25, WHITE).apply { setPadding(0, 0, 0, dp(6)) })
        pageContent.addView(label("M3U URL ve XMLTV URL. URL'ler cihazın Android Keystore anahtarıyla şifrelenir; hiçbir bulut hesabına gönderilmez.", 12, MUTED).apply { setPadding(0, 0, 0, dp(16)) })
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(actionButton("＋ Playlist ekle", { showPlaylistDialog(null) }), marginParams(-2, dp(46), 0, 10))
        controls.addView(actionButton("Tümünü yenile", { refreshAllSources() }), marginParams(-2, dp(46), 0, 10))
        pageContent.addView(controls)
        if (storageError != null) pageContent.addView(emptyCard("Yerel şifreli kasa", storageError!!, null))
        if (playlistSources.isEmpty()) {
            pageContent.addView(emptyCard("Kaynak eklenmedi", "M3U URL'ni ve isteğe bağlı XMLTV URL'sini gir. http:// adresleri şifreleri ağda şifrelemez; HTTPS kullan.", null))
            return
        }
        playlistSources.forEach { source ->
            val result = loaded[source.id]
            val status = when {
                loading && result == null -> "Yükleniyor…"
                sourceErrors[source.id] != null -> sourceErrors[source.id]!!
                result == null -> "Bu oturumda yüklenmedi"
                else -> "${result.channels.size} kanal  ·  ${result.programsByChannel.values.sumOf { it.size }} eşleşen program" +
                    (result.epgWarning?.let { "  ·  $it" } ?: "")
            }
            val card = panel().apply { orientation = LinearLayout.VERTICAL; setPadding(dp(17), dp(16), dp(17), dp(16)) }
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(label(source.name, 17, WHITE).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }, LinearLayout.LayoutParams(0, -2, 1f))
            top.addView(actionButton("Yenile", { refreshSource(source) }), marginParams(dp(90), dp(40), 6, 0))
            top.addView(actionButton("Düzenle", { showPlaylistDialog(source) }), marginParams(dp(100), dp(40), 6, 0))
            top.addView(actionButton("Sil", { confirmDeletePlaylist(source) }, false, warning = true), marginParams(dp(74), dp(40), 6, 0))
            card.addView(top)
            card.addView(label(status, 12, MUTED).apply { setPadding(0, dp(9), 0, dp(4)) })
            val unsafe = source.playlistUrl.startsWith("http://", true) || source.epgUrl.startsWith("http://", true)
            card.addView(label(if (unsafe) "HTTP · URL kimlik bilgileri şifrelenmemiş bağlantıda taşınabilir." else "HTTPS tercih ediliyor · playlist URL'si yerel kasada şifreli.", 10, if (unsafe) WARN else MUTED).apply { setPadding(0, dp(5), 0, 0) })
            pageContent.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }
    }

    private fun buildSettings() {
        pageContent.addView(label("IPTV ayarları", 25, WHITE).apply { setPadding(0, 0, 0, dp(6)) })
        pageContent.addView(label("Cihaz, sağlayıcı ve yerel gizlilik sınırları.", 12, MUTED).apply { setPadding(0, 0, 0, dp(18)) })
        pageContent.addView(infoCard("Oynatıcı", "Android TV VideoView/MediaPlayer kullanılır. Codec, HLS, ses/altyazı izi ve DRM desteği cihaza, stream'e ve sağlayıcıya bağlıdır; bu ortamda APK playback testi yapılamadı."))
        pageContent.addView(infoCard("EPG", "XMLTV ve playlist'teki tvg-id/ad ile eşleşir. Saat cihazın yerel saat diliminde gösterilir. EPG zamanlaması, catch-up URL şablonları ve program hatırlatmaları bu build'de uygulanmadı."))
        pageContent.addView(infoCard("Yerel gizlilik", "Playlist ve EPG URL'leri AES-GCM ile Android Keystore anahtarında şifrelenir. Arama cihazda yapılır. Hesap, bulut yedekleme, reklam ve analitik yok."))
        pageContent.addView(actionButton("Android TV / Live Channels rehberine aktar", { confirmSystemTvSync() }), LinearLayout.LayoutParams(dp(470), dp(50)).apply { topMargin = dp(10); bottomMargin = dp(8) })
        pageContent.addView(infoCard("Sistem TV entegrasyonu", "Kanal/EPG metaverisi Android TV'nin yerel TV Provider'ına aktarılır. Akış URL'si ve HTTP başlıkları yalnızca uygulamanın şifreli yerel kataloğunda kalır. Google Live Channels/AOSP Live TV görünürlüğü cihaz üreticisinin TV Input desteğine bağlıdır."))
        val current = streamLimit
        val cap = actionButton("Eşzamanlı akış üst sınırı: $current  ·  Değiştir", { chooseStreamLimit() })
        pageContent.addView(cap, LinearLayout.LayoutParams(dp(470), dp(50)).apply { topMargin = dp(10); bottomMargin = dp(12) })
        pageContent.addView(infoCard("Bağlantı sınırı", "Bu değer yalnız uygulamanın multiview başlatma sınırıdır; sağlayıcınızın abonelik limitini veya TV'nin donanım decoder kapasitesini doğrulamaz. Güvenli başlangıç değeri 1."))
        pageContent.addView(infoCard("Kayıt", "Yalnız doğrudan .ts akışı uygulama açıkken uygulamanın özel klasörüne yazılabilir. HLS/şifreli stream, arka plan garantisi ve EPG'den zamanlı DVR yok."))
        val clear = actionButton("Son izleme ve favori geçmişini sil", {
            uiPrefs.edit().remove("history").remove("favorites").apply()
            renderPage()
        }, false, warning = true)
        pageContent.addView(clear, LinearLayout.LayoutParams(dp(360), dp(48)).apply { topMargin = dp(8) })
    }

    private fun buildMultiview() {
        pageContent.addView(label("Çoklu ekran", 25, WHITE).apply { setPadding(0, 0, 0, dp(6)) })
        pageContent.addView(label("Her panel gerçek playlist kanalına bağlanır. Akış sayısı sağlayıcı bağlantı limitini tüketir.", 12, MUTED).apply { setPadding(0, 0, 0, dp(14)) })
        if (streamLimit < 2) {
            pageContent.addView(emptyCard("Çoklu ekran kapalı", "Güvenli varsayılan 1 eşzamanlı akış. Sağlayıcı limitini bildiğinde Ayarlar'dan uygulama üst sınırını yükselt.", "Akış sınırını ayarla") { chooseStreamLimit() })
            return
        }
        if (allChannels.isEmpty()) {
            pageContent.addView(emptyCard("Kanal seçimi için kaynak gerekli", "Yalnızca kendi M3U playlist'indeki gerçek stream'ler listelenir.", "Playlist ekle") { navigate(Page.PLAYLISTS) })
            return
        }
        pageContent.addView(infoCard("Önce kontrol et", "${streamLimit} eşzamanlı stream açılabilir. Sağlayıcının maksimum bağlantı sayısı ve cihazın decoder kapasitesi bilinmiyor; limitini doğrula. D-pad odağı sesin hangi panelden geleceğini belirler."))
        val grid = GridLayout(this).apply { columnCount = 2; rowCount = 2 }
        multiviewTiles.clear()
        repeat(streamLimit) { index ->
            val frame = FrameLayout(this).apply {
                isFocusable = true
                isFocusableInTouchMode = true
                background = rounded(0xff050607.toInt(), STROKE, dp(16), dp(1))
                setOnFocusChangeListener { view, focused ->
                    view.background = rounded(0xff050607.toInt(), if (focused) GOLD else STROKE, dp(16), dp(if (focused) 2 else 1))
                    if (focused) setMultiAudio(index)
                }
            }
            val video = VideoView(this).apply { isFocusable = false; isFocusableInTouchMode = false }
            val hint = label("Kanal seç", 14, MUTED).apply { gravity = Gravity.CENTER }
            val title = label("Ekran ${index + 1}", 11, WHITE).apply {
                setPadding(dp(10), dp(7), dp(10), dp(7))
                background = rounded(0xaa101216.toInt(), 0x00000000, dp(8), 0)
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }
            frame.addView(video, FrameLayout.LayoutParams(-1, -1))
            frame.addView(hint, FrameLayout.LayoutParams(-1, -1))
            frame.addView(title, FrameLayout.LayoutParams(-1, dp(36), Gravity.TOP))
            frame.setOnClickListener {
                val tile = multiviewTiles.getOrNull(index) ?: return@setOnClickListener
                if (tile.channel == null) chooseChannelForTile(index) else tile.channel?.let(::playChannel)
            }
            frame.setOnLongClickListener {
                val tile = multiviewTiles.getOrNull(index)
                if (tile?.channel != null) {
                    AlertDialog.Builder(this).setTitle(tile.channel!!.name)
                        .setItems(arrayOf("Tam ekran", "Kanal değiştir", "Paneli temizle")) { _, which ->
                            when (which) {
                                0 -> tile.channel?.let(::playChannel)
                                1 -> chooseChannelForTile(index)
                                2 -> clearMultiTile(index)
                            }
                        }.show()
                } else chooseChannelForTile(index)
                true
            }
            val tile = MultiTile(frame, video)
            multiviewTiles.add(tile)
            val params = GridLayout.LayoutParams().apply {
                width = dp(470)
                height = dp(250)
                setMargins(dp(6), dp(6), dp(6), dp(6))
                columnSpec = GridLayout.spec(index % 2, 1f)
                rowSpec = GridLayout.spec(index / 2)
            }
            grid.addView(frame, params)
        }
        pageContent.addView(grid, LinearLayout.LayoutParams(-1, dp(if (streamLimit <= 2) 270 else 530)).apply { topMargin = dp(8) })
    }

    private fun buildPlayerPage() {
        // Rendering is centralized in renderPlayer(), which is called after assigning the page.
        renderPlayer()
    }

    private fun renderPlayer() {
        if (!::root.isInitialized) root = FrameLayout(this)
        root.removeAllViews()
        root.setBackgroundColor(Color.BLACK)
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val video = VideoView(this).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            setOnPreparedListener { media ->
                activeMediaPlayer = media
                media.setVolume(1f, 1f)
                playerStatus = "Oynatılıyor"
                media.start()
                updatePlayerStatus()
                showPlayerOverlay(autoHide = true)
            }
            setOnErrorListener { _, what, extra ->
                activeMediaPlayer = null
                playerStatus = "Oynatma hatası · kaynak/format $what/$extra"
                updatePlayerStatus()
                showPlayerOverlay(autoHide = false)
                true
            }
            setOnCompletionListener {
                playerStatus = "Oynatma tamamlandı"
                updatePlayerStatus()
                showPlayerOverlay(autoHide = false)
            }
        }
        playerVideo = video
        root.addView(video, FrameLayout.LayoutParams(-1, -1))
        buildPlayerOverlay()
        when {
            activeLocalFile != null -> video.setVideoPath(activeLocalFile!!.absolutePath)
            activeChannel != null -> video.setVideoURI(Uri.parse(activeChannel!!.url), streamHeaders(activeChannel!!))
            else -> {
                playerStatus = "Oynatılacak kaynak seçilmedi"
                showPlayerOverlay(autoHide = false)
            }
        }
        video.requestFocus()
        showPlayerOverlay(autoHide = true)
    }

    private fun buildPlayerOverlay() {
        val overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(18))
            background = rounded(0xdd101216.toInt(), 0x553b3b3b, dp(18), dp(1))
        }
        val title = activeChannel?.name ?: activeLocalFile?.nameWithoutExtension ?: "Gen TV Player"
        overlay.addView(label("${if (activeChannel != null) "● CANLI" else "YEREL KAYIT"}  ·  $title", 19, WHITE).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        val details = activeChannel?.let { channelNowNext(it) } ?: "Kaynak cihazın özel depolamasından oynatılıyor."
        overlay.addView(label(details, 12, MUTED).apply { setPadding(0, dp(6), 0, dp(7)) })
        playerStatus = if (recorder.isBusy) recorderMessage else "Bağlanıyor…"
        val recordStatus = label(playerStatus, 11, GOLD).apply { setPadding(0, 0, 0, dp(8)) }
        playerRecordStatus = recordStatus
        overlay.addView(recordStatus)
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun addAction(text: String, click: () -> Unit, viewRef: ((TextView) -> Unit)? = null) {
            val view = actionButton(text, click)
            buttons.addView(view, marginParams(-2, dp(42), 0, 8))
            viewRef?.invoke(view)
        }
        addAction("Duraklat", { togglePlayback() }) { playerToggleButton = it }
        if (activeChannel != null) {
            addAction("Kanallar", { navigate(Page.LIVE) })
            addAction("EPG", { navigate(Page.GUIDE) })
            addAction(if (favourites.contains(activeChannel!!.id)) "★ Favori" else "☆ Favori", { toggleFavorite(activeChannel!!); showPlayerOverlay(false) })
            addAction("Ses", { chooseTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) })
            addAction("Altyazı", { chooseTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE) })
            if (recorder.canRecord(activeChannel) || recorder.isBusy) {
                addAction(if (recorder.isBusy) "Kaydı durdur" else "Kaydı başlat", {
                    val channel = activeChannel
                    if (recorder.isBusy) recorder.stop() else if (channel != null) confirmStartRecording(channel)
                }) { playerRecordButton = it }
            }
        } else {
            addAction("−10 sn", { seekLocal(-10_000) })
            addAction("+10 sn", { seekLocal(10_000) })
        }
        addAction("Kapat", { returnFromPlayer() })
        val horizontal = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isFocusable = false }
        horizontal.addView(buttons)
        overlay.addView(horizontal)
        playerOverlay = overlay
        root.addView(overlay, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            leftMargin = dp(40); rightMargin = dp(40); bottomMargin = dp(36)
        })
        overlay.visibility = View.VISIBLE
    }

    private fun showPlayerOverlay(autoHide: Boolean) {
        val overlay = playerOverlay ?: return
        overlay.visibility = View.VISIBLE
        osdHideTask?.let(handler::removeCallbacks)
        if (autoHide) {
            val task = Runnable {
                if (page == Page.PLAYER) {
                    overlay.visibility = View.GONE
                    playerVideo?.requestFocus()
                }
            }
            osdHideTask = task
            handler.postDelayed(task, OSD_TIMEOUT_MS)
        }
    }

    private fun updatePlayerStatus() {
        playerRecordStatus?.text = if (recorder.isBusy) recorderMessage else playerStatus
        playerRecordButton?.text = if (recorder.isBusy) "Kaydı durdur" else "Kaydı başlat"
        playerToggleButton?.text = if (playerVideo?.isPlaying == true) "Duraklat" else "Oynat"
    }

    private fun schedulePreview(channel: IptvChannel) {
        previewTask?.let(handler::removeCallbacks)
        val task = Runnable { startPreview(channel) }
        previewTask = task
        handler.postDelayed(task, PREVIEW_DELAY_MS)
    }

    private fun startPreview(channel: IptvChannel) {
        val video = previewVideo ?: return
        if (page != Page.LIVE || previewChannelId == channel.id) return
        runCatching { video.stopPlayback() }
        previewChannelId = channel.id
        previewLabel?.visibility = View.VISIBLE
        previewLabel?.text = "Bağlanıyor…"
        try {
            video.setOnPreparedListener { media ->
                media.setVolume(0f, 0f)
                if (page == Page.LIVE && previewChannelId == channel.id) {
                    previewLabel?.visibility = View.GONE
                    media.start()
                } else video.stopPlayback()
            }
            video.setOnErrorListener { _, what, extra ->
                previewLabel?.visibility = View.VISIBLE
                previewLabel?.text = "Önizleme açılamadı · kaynak/format $what/$extra"
                true
            }
            video.setVideoURI(Uri.parse(channel.url), streamHeaders(channel))
            currentGroupLabel?.text = channelNowNext(channel)
        } catch (_: Exception) {
            previewLabel?.visibility = View.VISIBLE
            previewLabel?.text = "Önizleme başlatılamadı."
        }
    }

    private fun stopPreview() {
        previewTask?.let(handler::removeCallbacks)
        previewTask = null
        runCatching { previewVideo?.stopPlayback() }
        previewChannelId = null
        previewVideo = null
        previewLabel = null
    }

    private fun playChannel(channel: IptvChannel) {
        stopPreview()
        if (page == Page.MULTIVIEW) stopMultiView()
        if (page != Page.PLAYER) playerReturnPage = page
        if (page == Page.PLAYER) {
            runCatching { playerVideo?.stopPlayback() }
            activeMediaPlayer = null
        }
        activeChannel = channel
        activeLocalFile = null
        selectedChannel = channel
        pushHistory(channel.id)
        page = Page.PLAYER
        playerStatus = "Bağlanıyor…"
        renderPlayer()
    }

    private fun playRecording(file: File) {
        stopPreview()
        playerReturnPage = Page.RECORDINGS
        activeChannel = null
        activeLocalFile = file
        page = Page.PLAYER
        playerStatus = "Yerel kayıt açılıyor…"
        renderPlayer()
    }

    private fun returnFromPlayer() {
        runCatching { playerVideo?.stopPlayback() }
        activeMediaPlayer = null
        playerVideo = null
        activeLocalFile = null
        activeChannel = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        page = playerReturnPage
        renderPage()
    }

    private fun togglePlayback() {
        val video = playerVideo ?: return
        if (video.isPlaying) {
            video.pause()
            playerStatus = "Duraklatıldı"
        } else {
            video.start()
            playerStatus = "Oynatılıyor"
        }
        updatePlayerStatus()
        showPlayerOverlay(autoHide = true)
    }

    private fun seekLocal(deltaMs: Int) {
        val video = playerVideo ?: return
        if (activeLocalFile == null) {
            playerStatus = "Canlı akışta seek mevcut değil."
        } else {
            val target = (video.currentPosition + deltaMs).coerceAtLeast(0)
            video.seekTo(target)
            playerStatus = "${time(video.currentPosition.toLong())}"
        }
        updatePlayerStatus()
        showPlayerOverlay(autoHide = true)
    }

    private fun navigate(page: Page) {
        if (this.page == Page.PLAYER) {
            runCatching { playerVideo?.stopPlayback() }
            activeMediaPlayer = null
            playerVideo = null
            activeLocalFile = null
            activeChannel = null
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        if (this.page == Page.MULTIVIEW) stopMultiView()
        this.page = page
        renderPage()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (page == Page.MULTIVIEW && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    val index = multiviewTiles.indexOfFirst { it.frame.hasFocus() }.coerceAtLeast(0)
                    chooseChannelForTile(index)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val index = multiviewTiles.indexOfFirst { it.frame.hasFocus() }.coerceAtLeast(0)
                    if (multiviewTiles.getOrNull(index)?.channel != null) setMultiAudio(index)
                }
            }
        }
        if (page == Page.PLAYER) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val videoFocused = playerVideo?.hasFocus() == true
                if (videoFocused) {
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            showPlayerOverlay(autoHide = false)
                            val controls = playerOverlay?.getChildAt(3) as? HorizontalScrollView
                            (controls?.getChildAt(0) as? LinearLayout)?.getChildAt(0)?.requestFocus()
                            return true
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> { zap(-1); return true }
                        KeyEvent.KEYCODE_DPAD_DOWN -> { zap(1); return true }
                        KeyEvent.KEYCODE_MENU -> { showPlayerOverlay(autoHide = false); return true }
                    }
                }
                if (event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) { togglePlayback(); return true }
                if (event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY) { playerVideo?.start(); showPlayerOverlay(true); return true }
                if (event.keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE) { playerVideo?.pause(); showPlayerOverlay(true); return true }
                if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (activeLocalFile != null) { seekLocal(if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -10_000 else 10_000); return true }
                    showPlayerOverlay(autoHide = false)
                }
                if (event.keyCode != KeyEvent.KEYCODE_BACK) showPlayerOverlay(autoHide = true)
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun zap(delta: Int) {
        val channel = activeChannel ?: return
        val candidates = allChannels.filter { it.playlistId == channel.playlistId && it.group == channel.group }
        val index = candidates.indexOfFirst { it.id == channel.id }
        if (index < 0 || candidates.isEmpty()) return
        val next = candidates[(index + delta + candidates.size) % candidates.size]
        playChannel(next)
    }

    private fun showChannelActions(channel: IptvChannel) {
        val favoriteLabel = if (favourites.contains(channel.id)) "Favorilerden çıkar" else "Favorilere ekle"
        AlertDialog.Builder(this).setTitle(channel.name)
            .setItems(arrayOf("Oynat", favoriteLabel, "Kanal bilgisi")) { _, which ->
                when (which) {
                    0 -> playChannel(channel)
                    1 -> { toggleFavorite(channel); renderPage() }
                    2 -> AlertDialog.Builder(this).setTitle("Kanal bilgisi")
                        .setMessage("${channel.name}\nGrup: ${channel.group}\nPlaylist: ${channel.playlistName}\n${channelNowNext(channel)}")
                        .setPositiveButton("Tamam", null).show()
                }
            }.show()
    }

    private fun showProgram(channel: IptvChannel, program: IptvProgram) {
        val now = System.currentTimeMillis()
        val state = when {
            now in program.startMs until program.endMs -> "Şu anda yayında"
            program.startMs > now -> "Gelecek program"
            else -> "Geçmiş program"
        }
        val details = buildString {
            append(state)
            append("\n${timeRange(program.startMs, program.endMs)}")
            if (program.category.isNotBlank()) append("\n${program.category}")
            if (program.description.isNotBlank()) append("\n\n${program.description}")
            if (program.startMs < now && now >= program.endMs) append("\n\nArşiv/catch-up playback bu build'de uygulanmadı.")
            if (program.startMs > now) append("\n\nProgram hatırlatma bu build'de uygulanmadı.")
        }
        val builder = AlertDialog.Builder(this).setTitle(program.title).setMessage(details).setNegativeButton("Kapat", null)
        if (now in program.startMs until program.endMs) builder.setPositiveButton("Canlı kanala geç") { _, _ -> playChannel(channel) }
        builder.show()
    }

    private fun toggleFavorite(channel: IptvChannel) {
        val saved = favourites
        if (saved.contains(channel.id)) saved.remove(channel.id) else saved.add(channel.id)
        uiPrefs.edit().putStringSet("favorites", saved).apply()
    }

    private fun chooseTrack(type: Int) {
        val media = activeMediaPlayer
        val tracks = runCatching { media?.trackInfo?.mapIndexedNotNull { index, track -> if (track.trackType == type) index to track else null } }.getOrNull().orEmpty()
        if (tracks.isEmpty()) {
            AlertDialog.Builder(this).setMessage(if (type == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) "Kaynak ayrı ses izi bildirmedi." else "Kaynak altyazı izi bildirmedi.")
                .setPositiveButton("Tamam", null).show()
            return
        }
        val labels = tracks.map { (index, track) ->
            val lang = track.language?.takeIf { it.isNotBlank() && it != "und" } ?: "Dil bilgisi yok"
            "${index + 1}. $lang"
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle(if (type == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) "Ses izi" else "Altyazı")
            .setItems(labels) { _, which -> runCatching { media?.selectTrack(tracks[which].first) } }
            .setNeutralButton(if (type == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE) "Altyazıyı kapat" else "Kapat") { _, _ ->
                if (type == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE) {
                    runCatching { tracks.forEach { media?.deselectTrack(it.first) } }
                }
            }.setNegativeButton("Geri", null).show()
    }

    private fun confirmStartRecording(channel: IptvChannel) {
        if (!recorder.canRecord(channel)) {
            AlertDialog.Builder(this).setMessage("Bu URL doğrudan .ts değil. HLS, şifreli akış ve diğer kayıt biçimleri desteklenmiyor.")
                .setPositiveButton("Tamam", null).show()
            return
        }
        AlertDialog.Builder(this).setTitle("Yerel kayıt başlatılsın mı?")
            .setMessage("Kayıt sağlayıcıda ek bir eşzamanlı bağlantı açar. Sağlayıcı limitini kontrol et. Kayıt yalnız doğrudan MPEG-TS içindir ve bu uygulama açık kaldığı sürece çalışır; arka plan garantisi yok.")
            .setNegativeButton("İptal", null)
            .setPositiveButton("Kaydı başlat") { _, _ -> recorder.start(channel); updatePlayerStatus() }
            .show()
    }

    private fun confirmDeleteRecording(file: File) {
        AlertDialog.Builder(this).setTitle("Kayıt silinsin mi?")
            .setMessage("${file.nameWithoutExtension}\nBu dosya uygulamanın özel depolamasından silinir.")
            .setNegativeButton("İptal", null)
            .setPositiveButton("Sil") { _, _ -> recorder.delete(file); renderPage() }
            .show()
    }

    private fun refreshAllSources() {
        val sources = try { repository.playlists() } catch (_: Exception) {
            storageError = "Şifreli playlist kasası açılamadı; veriler otomatik silinmedi."
            renderPage()
            return
        }
        playlistSources = sources
        if (sources.isEmpty()) {
            loaded.clear()
            loading = false
            renderPage()
            return
        }
        loading = true
        sourceErrors.clear()
        renderPage()
        io.execute {
            val results = linkedMapOf<String, IptvLoadResult>()
            val errors = hashMapOf<String, String>()
            sources.forEach { source ->
                try {
                    results[source.id] = repository.refresh(source)
                } catch (_: Exception) {
                    errors[source.id] = "Playlist indirilemedi. URL, ağ ve M3U biçimini kontrol et. URL gizlilik için hata metnine yazılmadı."
                }
            }
            runOnUiThread {
                loaded = results
                sourceErrors = errors
                loading = false
                renderPage()
            }
        }
    }

    private fun refreshSource(source: IptvPlaylist) {
        loading = true
        sourceErrors.remove(source.id)
        renderPage()
        io.execute {
            val result = runCatching { repository.refresh(source) }.getOrNull()
            runOnUiThread {
                loading = false
                if (result != null) {
                    loaded[source.id] = result
                    sourceErrors.remove(source.id)
                } else sourceErrors[source.id] = "Playlist yenilenemedi. URL, ağ ve biçimi kontrol et."
                renderPage()
            }
        }
    }

    private fun showPlaylistDialog(existing: IptvPlaylist?) {
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(4), dp(8), dp(4)) }
        val name = EditText(this).apply {
            hint = "Playlist adı"
            setSingleLine(true)
            setTextColor(WHITE)
            setHintTextColor(MUTED)
            inputType = InputType.TYPE_CLASS_TEXT
            existing?.let { setText(it.name) }
        }
        val m3u = EditText(this).apply {
            hint = "https://…/playlist.m3u"
            setSingleLine(true)
            setTextColor(WHITE)
            setHintTextColor(MUTED)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            existing?.let { setText(it.playlistUrl) }
        }
        val epg = EditText(this).apply {
            hint = "XMLTV URL · isteğe bağlı"
            setSingleLine(true)
            setTextColor(WHITE)
            setHintTextColor(MUTED)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            existing?.let { setText(it.epgUrl) }
        }
        form.addView(label("Playlist adı", 11, MUTED)); form.addView(name)
        form.addView(label("M3U URL · cihazda şifreli saklanır", 11, MUTED).apply { setPadding(0, dp(8), 0, 0) }); form.addView(m3u)
        form.addView(label("EPG XMLTV URL · boşsa playlist url-tvg okunur", 11, MUTED).apply { setPadding(0, dp(8), 0, 0) }); form.addView(epg)
        form.addView(label("URL'yi uygulama bulut servisine göndermez. HTTP bağlantısı taşıma şifrelemesi sağlamaz.", 10, WARN).apply { setPadding(0, dp(10), 0, 0) })
        val dialog = AlertDialog.Builder(this).setTitle(if (existing == null) "Playlist ekle" else "Playlist düzenle")
            .setView(form).setNegativeButton("İptal", null).setPositiveButton("Kaydet", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val displayName = name.text.toString().trim()
                val playlistUrl = m3u.text.toString().trim()
                val epgUrl = epg.text.toString().trim()
                if (displayName.isBlank() || playlistUrl.isBlank()) {
                    Toast.makeText(this, "Playlist adı ve M3U URL gerekli.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val insecure = playlistUrl.startsWith("http://", true) || epgUrl.startsWith("http://", true)
                val save = {
                    val source = existing?.copy(name = displayName, playlistUrl = playlistUrl, epgUrl = epgUrl)
                        ?: IptvRepository.newPlaylist(displayName, playlistUrl, epgUrl)
                    dialog.dismiss()
                    io.execute {
                        val saved = runCatching { repository.savePlaylist(source); true }.getOrDefault(false)
                        val tvCleanupOk = if (saved && existing != null) runCatching {
                            val oldIds = repository.removeTvInputPlaylist(existing.id)
                            IptvTvInputBridge.removeChannels(this@IptvActivity, oldIds)
                            true
                        }.getOrDefault(false) else true
                        runOnUiThread {
                            if (!saved) {
                                Toast.makeText(this, "Playlist saklanamadı. URL biçimini ve yerel anahtar kasasını kontrol et.", Toast.LENGTH_LONG).show()
                            } else {
                                storageError = null
                                playlistSources = runCatching { repository.playlists() }.getOrDefault(emptyList())
                                if (!tvCleanupOk) {
                                    Toast.makeText(this, "Playlist kaydedildi ancak önceki sistem TV kanalları temizlenemedi. Yeniden dışa aktar.", Toast.LENGTH_LONG).show()
                                }
                                refreshSource(source)
                            }
                        }
                    }
                }
                if (insecure) {
                    AlertDialog.Builder(this).setTitle("HTTP şifreli değil")
                        .setMessage("Bu URL'de kullanıcı adı/parola varsa ağ üzerinde açık metin olarak taşınabilir. Kaynağın destekliyorsa HTTPS kullan. Yine de devam edilsin mi?")
                        .setNegativeButton("Geri", null).setPositiveButton("HTTP'yi kabul et") { _, _ -> save() }.show()
                } else save()
            }
        }
        dialog.show()
    }

    private fun confirmDeletePlaylist(source: IptvPlaylist) {
        AlertDialog.Builder(this).setTitle("Playlist silinsin mi?")
            .setMessage("${source.name}\nŞifreli URL cihazdan silinir. Kaynağın kanalları bu ekrandan kaldırılır.")
            .setNegativeButton("İptal", null)
            .setPositiveButton("Sil") { _, _ ->
                io.execute {
                    val deleted = runCatching { repository.removePlaylist(source.id); true }.getOrDefault(false)
                    val tvCleanup = if (deleted) runCatching {
                        val exportedIds = repository.removeTvInputPlaylist(source.id)
                        IptvTvInputBridge.removeChannels(this@IptvActivity, exportedIds)
                        exportedIds
                    } else null
                    runOnUiThread {
                        if (!deleted) {
                            Toast.makeText(this, "Playlist silinemedi; yerel kasanın durumunu kontrol et.", Toast.LENGTH_LONG).show()
                            return@runOnUiThread
                        }
                        val ids = (loaded[source.id]?.channels?.map { it.id }.orEmpty() + tvCleanup?.getOrNull().orEmpty()).toSet()
                        val fav = favourites.apply { removeAll(ids) }
                        val history = history().filterNot { it in ids }
                        uiPrefs.edit().putStringSet("favorites", fav).putString("history", history.joinToString(",")).apply()
                        loaded.remove(source.id)
                        playlistSources = runCatching { repository.playlists() }.getOrDefault(emptyList())
                        sourceErrors.remove(source.id)
                        renderPage()
                        if (tvCleanup?.isFailure == true) {
                            Toast.makeText(this, "Playlist silindi ancak Android TV kataloğu temizlenemedi. Sistem TV kaynağını yeniden eşitle.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }.show()
    }

    private fun confirmSystemTvSync() {
        if (loading) {
            Toast.makeText(this, "Kaynaklar yüklenirken bekle, sonra TV rehberini aktar.", Toast.LENGTH_LONG).show()
            return
        }
        if (allChannels.isEmpty()) {
            Toast.makeText(this, "Önce bir M3U playlist ekleyip kanalları yükle.", Toast.LENGTH_LONG).show()
            return
        }
        val snapshot = loaded.values.toList()
        AlertDialog.Builder(this)
            .setTitle("Android TV rehberine aktar")
            .setMessage("Kanal adları, gruplar ve bulunan EPG programları bu cihazın Android TV kataloğuna yazılır. Stream URL'leri ve HTTP başlıkları TV Provider'a kopyalanmaz; uygulamanın AES-GCM şifreli kataloğunda kalır. Google Live Channels veya başka bir TV host'unun bu girişi göstermesi cihaz/üretici desteğine bağlıdır.")
            .setNegativeButton("İptal", null)
            .setPositiveButton("Yerel olarak aktar") { _, _ ->
                Toast.makeText(this, "Android TV kataloğu hazırlanıyor…", Toast.LENGTH_SHORT).show()
                io.execute {
                    val result = runCatching { IptvTvInputBridge.sync(this@IptvActivity, repository, snapshot) }
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        val message = result.getOrNull()?.message
                            ?: "Android TV kataloğuna aktarılamadı. Cihazın TV Input Framework desteğini kontrol et."
                        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
    }

    private fun chooseStreamLimit() {
        val options = arrayOf("1 · Tek stream", "2 · En fazla iki", "3 · En fazla üç", "4 · En fazla dört")
        AlertDialog.Builder(this).setTitle("Uygulama akış üst sınırı")
            .setMessage("Bu ayar sağlayıcı abonelik limitini doğrulamaz. Sağlayıcın izin verdiği sayıyı seç; güvenli varsayılan 1.")
            .setSingleChoiceItems(options, streamLimit - 1) { dialog, which ->
                streamLimit = which + 1
                dialog.dismiss()
                renderPage()
            }.setNegativeButton("Kapat", null).show()
    }

    private fun chooseChannelForTile(index: Int) {
        val options = allChannels.map { "${it.name}  ·  ${it.playlistName} / ${it.group}" }.toTypedArray()
        if (options.isEmpty()) return
        AlertDialog.Builder(this).setTitle("Panel ${index + 1} için kanal seç")
            .setItems(options) { _, which -> setMultiTile(index, allChannels[which]) }
            .setNegativeButton("İptal", null).show()
    }

    private fun setMultiTile(index: Int, channel: IptvChannel) {
        val tile = multiviewTiles.getOrNull(index) ?: return
        runCatching { tile.video.stopPlayback() }
        tile.channel = channel
        tile.video.setOnPreparedListener { player ->
            tile.player = player
            player.setVolume(if (index == multiviewAudioIndex) 1f else 0f, if (index == multiviewAudioIndex) 1f else 0f)
            player.start()
        }
        tile.video.setOnErrorListener { _, _, _ ->
            val title = tile.frame.getChildAt(2) as? TextView
            title?.text = "${channel.name}  ·  açılamadı"
            true
        }
        val title = tile.frame.getChildAt(2) as? TextView
        title?.text = "${channel.name}  ·  OK: tam ekran"
        tile.video.setVideoURI(Uri.parse(channel.url), streamHeaders(channel))
        val hint = tile.frame.getChildAt(1)
        hint?.visibility = View.GONE
        tile.frame.requestFocus()
    }

    private fun clearMultiTile(index: Int) {
        val tile = multiviewTiles.getOrNull(index) ?: return
        runCatching { tile.video.stopPlayback() }
        tile.channel = null
        tile.player = null
        tile.frame.getChildAt(1)?.visibility = View.VISIBLE
        (tile.frame.getChildAt(2) as? TextView)?.text = "Ekran ${index + 1}"
    }

    private fun setMultiAudio(index: Int) {
        multiviewAudioIndex = index
        multiviewTiles.forEachIndexed { tileIndex, tile ->
            runCatching { tile.player?.setVolume(if (tileIndex == index) 1f else 0f, if (tileIndex == index) 1f else 0f) }
        }
    }

    private fun stopMultiView() {
        multiviewTiles.forEach { tile ->
            runCatching { tile.video.stopPlayback() }
            tile.player = null
        }
        multiviewTiles.clear()
    }

    private fun programs(channel: IptvChannel): List<IptvProgram> = loaded[channel.playlistId]?.programsByChannel?.get(channel.id).orEmpty()

    private fun nowProgram(channel: IptvChannel, now: Long = System.currentTimeMillis()): IptvProgram? = programs(channel).firstOrNull { it.startMs <= now && now < it.endMs }

    private fun nextProgram(channel: IptvChannel, now: Long = System.currentTimeMillis()): IptvProgram? = programs(channel).firstOrNull { it.startMs >= now }

    private fun channelNowNext(channel: IptvChannel): String {
        val now = nowProgram(channel)
        val next = nextProgram(channel)
        return buildString {
            if (now != null) append("Şimdi · ${timeRange(now.startMs, now.endMs)}  ${now.title}")
            else append("Şu an için EPG verisi yok")
            if (next != null) append("\nSonraki · ${time(next.startMs)}  ${next.title}")
        }
    }

    private fun streamHeaders(channel: IptvChannel): Map<String, String> = buildMap {
        if (channel.userAgent.isNotBlank()) put("User-Agent", channel.userAgent)
        if (channel.referer.isNotBlank()) put("Referer", channel.referer)
    }

    private fun isVodChannel(channel: IptvChannel): Boolean {
        val value = IptvRepository.foldSearch(channel.group)
        return listOf("vod", "movie", "movies", "film", "filmler", "series", "dizi", "tv shows").any { value.contains(IptvRepository.foldSearch(it)) }
    }

    private fun history(): List<String> = uiPrefs.getString("history", "").orEmpty().split(',').filter { it.isNotBlank() }

    private fun pushHistory(id: String) {
        val next = (listOf(id) + history().filterNot { it == id }).take(30)
        uiPrefs.edit().putString("history", next.joinToString(",")).apply()
    }

    private fun channelCard(channel: IptvChannel, width: Int, height: Int): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM or Gravity.START
            isFocusable = true
            isFocusableInTouchMode = true
            background = gradient(0xff202329.toInt(), 0xff14161a.toInt(), dp(16), STROKE)
            setPadding(dp(15), dp(13), dp(15), dp(13))
            setOnFocusChangeListener { view, focused -> view.background = gradient(if (focused) 0xff2c2b25.toInt() else 0xff202329.toInt(), 0xff14161a.toInt(), dp(16), if (focused) GOLD else STROKE) }
            setOnClickListener { playChannel(channel) }
            setOnLongClickListener { showChannelActions(channel); true }
        }
        card.addView(label(channel.group.uppercase(Locale.forLanguageTag("tr-TR")), 9, GOLD).apply { maxLines = 1 })
        card.addView(label(channel.name, 15, WHITE).apply { maxLines = 2; setPadding(0, dp(5), 0, dp(3)) })
        val now = nowProgram(channel)
        card.addView(label(now?.let { "${time(it.startMs)}  ${it.title}" } ?: "EPG verisi yok", 10, MUTED).apply { maxLines = 1 })
        card.layoutParams = LinearLayout.LayoutParams(width, dp(height)).apply { rightMargin = dp(10) }
        return card
    }

    private fun panel(): LinearLayout = LinearLayout(this).apply {
        background = rounded(CARD, STROKE, dp(16), dp(1))
    }

    private fun emptyCard(title: String, message: String, action: String?, onAction: (() -> Unit)? = null): View {
        val card = panel().apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(20), dp(22), dp(20)) }
        card.addView(label(title, 18, WHITE).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
        card.addView(label(message, 12, MUTED).apply { setPadding(0, dp(8), 0, dp(12)) })
        if (action != null && onAction != null) card.addView(actionButton(action, onAction), LinearLayout.LayoutParams(-2, dp(42)))
        return card.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) } }
    }

    private fun infoCard(title: String, message: String): View {
        val card = panel().apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
        card.addView(label(title, 14, WHITE).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
        card.addView(label(message, 11, MUTED).apply { setPadding(0, dp(6), 0, 0) })
        return card.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) } }
    }

    private fun section(title: String): TextView = label(title, 18, WHITE).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(dp(2), dp(12), 0, dp(10))
    }

    private fun actionButton(textValue: String, action: () -> Unit, selected: Boolean = false, warning: Boolean = false): TextView = TextView(this).apply {
        text = textValue
        textSize = 12f
        maxLines = 2
        gravity = Gravity.CENTER
        setTextColor(if (warning) WARN else if (selected) GOLD else 0xffe4e1d8.toInt())
        isFocusable = true
        isFocusableInTouchMode = true
        background = rounded(if (selected) 0xff27251f.toInt() else 0xff17191d.toInt(), if (selected) GOLD else STROKE, dp(13), dp(1))
        setOnFocusChangeListener { view, focused ->
            view.background = rounded(if (focused) 0xff292821.toInt() else if (selected) 0xff27251f.toInt() else 0xff17191d.toInt(), if (focused || selected) GOLD else STROKE, dp(13), dp(if (focused) 2 else 1))
            view.animate().scaleX(if (focused) 1.025f else 1f).scaleY(if (focused) 1.025f else 1f).setDuration(100).start()
        }
        setOnClickListener { action() }
    }

    private fun navChip(title: String, selected: Boolean, action: () -> Unit): TextView = actionButton(title, action, selected).apply {
        setPadding(dp(15), 0, dp(15), 0)
    }

    private fun label(value: String, size: Int, color: Int): TextView = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        includeFontPadding = true
    }

    private fun rounded(color: Int, stroke: Int, radius: Int, strokeWidth: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
        if (stroke != 0) setStroke(strokeWidth, stroke)
    }

    private fun gradient(top: Int, bottom: Int, radius: Int, stroke: Int): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, intArrayOf(top, bottom)
    ).apply { cornerRadius = radius.toFloat(); if (stroke != 0) setStroke(dp(1), stroke) }

    private fun marginParams(width: Int, height: Int, start: Int, end: Int) = LinearLayout.LayoutParams(width, height).apply {
        marginStart = dp(start)
        marginEnd = dp(end)
    }

    private fun pageTitle(target: Page): String = when (target) {
        Page.HOME -> "IPTV ana sayfa"
        Page.LIVE -> "Canlı TV"
        Page.GUIDE -> "Program rehberi"
        Page.VOD -> "VOD kütüphanesi"
        Page.RECORDINGS -> "Yerel kayıtlar"
        Page.SEARCH -> "Ara"
        Page.PLAYLISTS -> "Kaynaklar"
        Page.SETTINGS -> "Ayarlar"
        Page.MULTIVIEW -> "Çoklu ekran"
        Page.PLAYER -> "Oynatıcı"
    }

    private fun time(epoch: Long): String = SimpleDateFormat("HH:mm", Locale.forLanguageTag("tr-TR")).format(Date(epoch))

    private fun timeRange(start: Long, end: Long): String = "${time(start)}–${time(end)}"

    private fun formatBytes(bytes: Long): String = if (bytes >= 1024L * 1024L) "%.1f MB".format(Locale.ROOT, bytes / 1048576.0) else "${bytes / 1024} KB"

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onBackPressed() {
        when (page) {
            Page.PLAYER -> returnFromPlayer()
            Page.HOME -> super.onBackPressed()
            Page.MULTIVIEW -> { stopMultiView(); page = Page.HOME; renderPage() }
            else -> { page = Page.HOME; renderPage() }
        }
    }

    override fun onPause() {
        if (page == Page.PLAYER) runCatching { playerVideo?.pause() }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (page == Page.PLAYER && activeChannel != null && playerStatus == "Oynatılıyor") runCatching { playerVideo?.start() }
    }

    override fun onDestroy() {
        previewTask?.let(handler::removeCallbacks)
        osdHideTask?.let(handler::removeCallbacks)
        stopPreview()
        stopMultiView()
        if (::root.isInitialized && page == Page.PLAYER) runCatching { playerVideo?.stopPlayback() }
        if (recorder.isBusy) recorder.close()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        io.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val BG = 0xff080a0e.toInt()
        private const val CARD = 0xff17191e.toInt()
        private const val STROKE = 0xff34373d.toInt()
        private const val GOLD = 0xffd6b15d.toInt()
        private const val MUTED = 0xffa5a6aa.toInt()
        private const val WHITE = 0xfff4f2ec.toInt()
        private const val WARN = 0xffffb45e.toInt()
        private const val HALF_HOUR_MS = 30 * 60 * 1000L
        private const val GUIDE_SPAN_MINUTES = 180
        private const val GUIDE_DP_PER_MINUTE = 5
        private const val PREVIEW_DELAY_MS = 650L
        private const val OSD_TIMEOUT_MS = 8_000L
        private const val MAX_SEARCH_HITS = 80
    }
}
