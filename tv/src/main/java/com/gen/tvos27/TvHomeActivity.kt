package com.gen.tvos27

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class TvHomeActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val apps by lazy { loadApps() }
    private val connection by lazy { TvConnection(this) }
    private lateinit var root: FrameLayout
    private lateinit var content: LinearLayout
    private lateinit var heroTitle: TextView
    private lateinit var heroSubtitle: TextView
    private lateinit var clockText: TextView
    private lateinit var profileText: TextView
    private var saver: View? = null
    private var idleRunnable: Runnable? = null
    private var activeProfile: String
        get() = getSharedPreferences("tv_profiles", MODE_PRIVATE).getString("active", "adult") ?: "adult"
        set(value) { getSharedPreferences("tv_profiles", MODE_PRIVATE).edit().putString("active", value).apply() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(7, 9, 13)
        window.navigationBarColor = Color.rgb(7, 9, 13)
        buildHome()
        refreshClock()
        handler.postDelayed(object : Runnable { override fun run() { refreshClock(); handler.postDelayed(this, 30_000) } }, 30_000)
        scheduleSaver()
        refreshJarvisStatus()
    }

    private fun buildHome() {
        if (::root.isInitialized) root.removeAllViews()
        else root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(8, 10, 15)) }
        val scroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(50), dp(24), dp(50), dp(45)) }
        scroll.addView(content)
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)

        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; orientation = LinearLayout.HORIZONTAL }
        val brand = text("Gen TV OS 27", 16, 0xfff4f2ed.toInt()).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
        top.addView(brand, LinearLayout.LayoutParams(0, dp(44), 1f))
        val search = pill("⌕  Ara") { showSearch() }
        top.addView(search, marginParams(dp(110), dp(42), 8))
        val notification = pill("Bildirimler") { showNotifications() }
        top.addView(notification, marginParams(dp(120), dp(42), 8))
        val control = pill("Kontrol Merkezi") { showControlCenter() }
        top.addView(control, marginParams(dp(160), dp(42), 8))
        profileText = pill(profileLabel(activeProfile)) { showProfiles() }
        top.addView(profileText, marginParams(dp(105), dp(42), 8))
        clockText = text("--:--", 15, 0xffddd6c6.toInt()).apply { gravity = Gravity.CENTER }
        top.addView(clockText, LinearLayout.LayoutParams(dp(80), dp(42)))
        content.addView(top)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.BOTTOM
            setPadding(dp(28), dp(16), dp(28), dp(25))
            background = gradient(0xff1d2532.toInt(), 0xff111318.toInt(), dp(28))
        }
        hero.layoutParams = LinearLayout.LayoutParams(-1, dp(190)).apply { topMargin = dp(20); bottomMargin = dp(22) }
        hero.addView(text("ÜST RAF  /  ŞİMDİ SEÇİLİ", 10, 0xffcfac64.toInt()).apply { letterSpacing = .18f })
        heroTitle = text("Uygulamalarına hoş geldin", 28, 0xfff4f1ea.toInt()).apply { setPadding(0, dp(9), 0, dp(6)) }
        hero.addView(heroTitle)
        heroSubtitle = text("Bir uygulamaya odaklan; detaylar burada görünür.", 13, 0xffb6b5b2.toInt())
        hero.addView(heroSubtitle)
        content.addView(hero)

        val iptvCard = card("GEN IPTV", "Canlı TV · Rehber · VOD · Yerel playlist", "◉", 0xffd6b15d.toInt()) {
            startActivity(Intent(this, IptvActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(dp(360), dp(106)).apply { bottomMargin = dp(12) } }
        content.addView(iptvCard)
        val jarvisCard = card("GEN JARVIS", "Yerel asistana bağlan", "◇", 0xffb3893e.toInt()) {
            openJarvis()
        }.apply { layoutParams = LinearLayout.LayoutParams(dp(310), dp(106)).apply { bottomMargin = dp(18) } }
        content.addView(jarvisCard)
        addAppRow("Favoriler", favorites())
        addAppRow("Tüm uygulamalar", visibleApps())
        addAppRow("Oyunlar", visibleApps().filter { it.category == ApplicationInfo.CATEGORY_GAME })
        addAppRow("Medya", visibleApps().filter { isMedia(it.label) })
        content.addView(text("D-pad ile gezin · OK aç · Menü ile Kontrol Merkezi · Uygulamaya uzun bas: favori", 10, 0xff7d8188.toInt()).apply { setPadding(dp(2), dp(20), 0, 0) })
        search.requestFocus()
    }

    private fun addAppRow(title: String, items: List<LaunchApp>) {
        if (items.isEmpty()) return
        content.addView(text(title, 17, 0xffeeeae0.toInt()).apply { setPadding(dp(2), dp(9), 0, dp(10)) })
        val horizontal = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isFocusable = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEach { app -> row.addView(appTile(app)) }
        horizontal.addView(row)
        content.addView(horizontal, LinearLayout.LayoutParams(-1, dp(145)).apply { bottomMargin = dp(8) })
    }

    private fun appTile(app: LaunchApp): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; isFocusable = true; isFocusableInTouchMode = true
            background = rounded(0xff202329.toInt(), 0x00202428, dp(22), dp(1))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnFocusChangeListener { view, focused ->
                val scale = NativeCore.tileScalePercent(focused) / 100f
                view.animate().scaleX(scale).scaleY(scale).setDuration(130).start()
                view.background = rounded(if (focused) 0xff30343a.toInt() else 0xff202329.toInt(), if (focused) 0xffe5bd66.toInt() else 0x00202428, dp(22), dp(1))
                if (focused) { heroTitle.text = app.label; heroSubtitle.text = app.packageName }
            }
            setOnClickListener {
                getSharedPreferences("tv_profiles", MODE_PRIVATE).edit().putString("last_app", app.packageName).apply()
                runCatching { startActivity(app.launchIntent) }.onFailure { heroSubtitle.text = "Uygulama açılamadı: ${it.message}" }
            }
            setOnLongClickListener {
                val prefs = getSharedPreferences("tv_profiles", MODE_PRIVATE)
                val saved = prefs.getStringSet("favorites", emptySet())?.toMutableSet() ?: mutableSetOf()
                if (saved.remove(app.packageName)) android.widget.Toast.makeText(this@TvHomeActivity, "Favorilerden çıkarıldı", android.widget.Toast.LENGTH_SHORT).show()
                else { saved.add(app.packageName); android.widget.Toast.makeText(this@TvHomeActivity, "Favorilere eklendi", android.widget.Toast.LENGTH_SHORT).show() }
                prefs.edit().putStringSet("favorites", saved).apply()
                rebuildRows()
                true
            }
        }
        val icon = ImageView(this).apply { setImageDrawable(app.icon); scaleType = ImageView.ScaleType.FIT_CENTER }
        tile.addView(icon, LinearLayout.LayoutParams(dp(58), dp(58)))
        tile.addView(text(app.label.take(18), 11, 0xffece8df.toInt()).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dp(6), 0, 0) })
        tile.layoutParams = LinearLayout.LayoutParams(dp(128), dp(122)).apply { rightMargin = dp(12) }
        return tile
    }

    private fun card(title: String, subtitle: String, mark: String, accent: Int, action: () -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isFocusable = true; isFocusableInTouchMode = true
            background = rounded(0xff17191d.toInt(), 0xff4b3a20.toInt(), dp(19), dp(1)); setPadding(dp(15), dp(12), dp(15), dp(12))
            setOnFocusChangeListener { view, focus ->
                view.animate().scaleX(if (focus) 1.045f else 1f).scaleY(if (focus) 1.045f else 1f).setDuration(130).start()
                view.background = rounded(if (focus) 0xff24272a.toInt() else 0xff17191d.toInt(), if (focus) accent else 0xff4b3a20.toInt(), dp(19), dp(1))
            }
            setOnClickListener { action() }
        }
        val icon = text(mark, 35, accent).apply { gravity = Gravity.CENTER; typeface = Typeface.SERIF }
        box.addView(icon, LinearLayout.LayoutParams(dp(62), -1))
        val block = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        block.addView(text(title, 16, 0xfff0e9d8.toInt()).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
        block.addView(text(subtitle, 11, 0xff999892.toInt()).apply { setPadding(0, dp(5), 0, 0) })
        box.addView(block, LinearLayout.LayoutParams(0, -1, 1f))
        return box
    }

    private fun openJarvis() {
        if (connection.isPaired) { startActivity(Intent(this, JarvisPanelActivity::class.java)); return }
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4), dp(8), dp(4), 0) }
        val address = EditText(this).apply { hint = "Telefon URL'si · http://192.168.1.20:8787"; setSingleLine(true); setTextColor(Color.WHITE); setHintTextColor(0xff888888.toInt()) }
        val pin = EditText(this).apply { hint = "6 haneli eşleştirme PIN'i"; inputType = android.text.InputType.TYPE_CLASS_NUMBER; setSingleLine(true); setTextColor(Color.WHITE); setHintTextColor(0xff888888.toInt()) }
        form.addView(address); form.addView(pin)
        AlertDialog.Builder(this).setTitle("Jarvis'e bağlan")
            .setMessage("Telefon ve TV aynı ev Wi-Fi ağında olmalı. PIN'i telefondaki Jarvis ekranından al.")
            .setView(form).setNegativeButton("İptal", null)
            .setPositiveButton("Eşleştir", null).create().apply {
                setOnShowListener {
                    getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val base = TvConnection.normalize(address.text.toString())
                        if (base == null || pin.text.toString().length != 6) { heroSubtitle.text = "URL veya PIN geçersiz."; return@setOnClickListener }
                        heroSubtitle.text = "Jarvis ile eşleştiriliyor…"
                        io.execute {
                            try {
                                connection.pair(base, pin.text.toString())
                                runOnUiThread { dismiss(); heroSubtitle.text = "Jarvis eşleşti · yerel ağ"; startActivity(Intent(this@TvHomeActivity, JarvisPanelActivity::class.java)) }
                            } catch (e: Exception) { runOnUiThread { heroSubtitle.text = "Eşleştirme başarısız: ${e.message}" } }
                        }
                    }
                }
                show()
            }
    }

    private fun refreshJarvisStatus() {
        if (!connection.isPaired) { heroSubtitle.text = "Yerel asistan · seçerek PIN ile bağlan"; return }
        io.execute {
            try {
                val data = connection.status()
                runOnUiThread { heroSubtitle.text = "${data.optString("model", "Telefon")} · ${if (data.optBoolean("networkConnected")) "telefon çevrimiçi" else "telefon ağsız"}" }
            } catch (_: Exception) { runOnUiThread { heroSubtitle.text = "Jarvis'e ulaşılamıyor · telefon ve TV aynı Wi-Fi'de olmalı" } }
        }
    }

    private fun showSearch() {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(5), dp(10), dp(5), dp(5)) }
        val query = EditText(this).apply { hint = "Uygulama, film veya ayar ara"; setSingleLine(true); setTextColor(Color.WHITE); setHintTextColor(0xff888888.toInt()) }
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val resultScroll = ScrollView(this).apply { addView(results) }
        wrap.addView(query); wrap.addView(resultScroll, LinearLayout.LayoutParams(-1, dp(260)))
        val dialog = AlertDialog.Builder(this).setTitle("Ara").setView(wrap).setNegativeButton("Kapat", null).create()
        fun update(value: String) {
            results.removeAllViews()
            val q = value.trim().lowercase(Locale.ROOT)
            if (q.isBlank()) return
            val matches = visibleApps().map { app -> app to NativeCore.searchScore(q, app.label) }
                .filter { it.second > 0 }.sortedByDescending { it.second }.take(15).map { it.first }
            matches.forEach { app ->
                val item = text("${app.label}  ·  Aç", 15, 0xffeee7d7.toInt()).apply { isFocusable = true; setPadding(dp(10), dp(11), dp(10), dp(11)); setOnClickListener { dialog.dismiss(); startActivity(app.launchIntent) } }
                results.addView(item)
            }
            if ("jarvis".contains(q) || q.contains("jarvis")) results.addView(text("Gen Jarvis  ·  Yerel asistan", 15, 0xffd8b65f.toInt()).apply { isFocusable = true; setPadding(dp(10), dp(11), dp(10), dp(11)); setOnClickListener { dialog.dismiss(); openJarvis() } })
            if (q.contains("ayar")) results.addView(text("Android Ayarları", 15, 0xffeee7d7.toInt()).apply { isFocusable = true; setPadding(dp(10), dp(11), dp(10), dp(11)); setOnClickListener { dialog.dismiss(); launchSystem(Settings.ACTION_SETTINGS) } })
            if (results.childCount == 0) results.addView(text("Yerel uygulama eşleşmesi bulunamadı.", 13, 0xff888888.toInt()))
        }
        query.addTextChangedListener(SimpleTextWatcher { update(it) })
        dialog.show()
    }

    private fun showControlCenter() {
        val options = arrayOf("Wi-Fi / Ağ", "Ekran", "Android Ayarları", "Bildirim izinleri", "Ekran koruyucu", "Profiller", "Jarvis bağlantısı")
        AlertDialog.Builder(this).setTitle("Kontrol Merkezi")
            .setItems(options) { _, which -> when (which) {
                0 -> launchSystem(Settings.ACTION_WIFI_SETTINGS)
                1 -> launchSystem(Settings.ACTION_DISPLAY_SETTINGS)
                2 -> launchSystem(Settings.ACTION_SETTINGS)
                3 -> launchSystem(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                4 -> showSaver()
                5 -> showProfiles()
                6 -> openJarvis()
            } }.show()
    }

    private fun showProfiles() {
        val profiles = arrayOf("Yetişkin", "Çocuk", "Misafir")
        val keys = arrayOf("adult", "child", "guest")
        val selected = keys.indexOf(activeProfile).coerceAtLeast(0)
        AlertDialog.Builder(this).setTitle("Profil · ${profileLabel(activeProfile)}")
            .setSingleChoiceItems(profiles, selected) { dialog, which ->
                activeProfile = keys[which]
                profileText.text = profileLabel(activeProfile)
                dialog.dismiss()
                if (activeProfile != "adult") manageProfileApps()
                rebuildRows()
            }.setNeutralButton("Uygulama izinleri") { _, _ -> manageProfileApps() }
            .setNegativeButton("Kapat", null).show()
    }

    private fun manageProfileApps() {
        val profile = activeProfile
        if (profile == "adult") { heroSubtitle.text = "Yetişkin profilinde tüm uygulamalar gösterilir."; return }
        val list = apps
        val pref = getSharedPreferences("tv_profiles", MODE_PRIVATE)
        val key = "apps_$profile"
        val allowed = pref.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
        val checked = BooleanArray(list.size) { allowed.contains(list[it].packageName) }
        AlertDialog.Builder(this).setTitle("${profileLabel(profile)} · izin verilen uygulamalar")
            .setMultiChoiceItems(list.map { it.label }.toTypedArray(), checked) { _, which, isChecked ->
                if (isChecked) allowed.add(list[which].packageName) else allowed.remove(list[which].packageName)
            }.setPositiveButton("Kaydet") { _, _ -> pref.edit().putStringSet(key, allowed).apply(); rebuildRows() }
            .setNegativeButton("İptal", null).show()
    }

    private fun showNotifications() {
        val items = NotificationCollector.snapshot()
        if (items.isEmpty()) {
            AlertDialog.Builder(this).setTitle("Bildirimler")
                .setMessage("Henüz bu launcher'a aktarılmış bildirim yok. Android'de Bildirim erişimi iznini aç; cihaz üreticisinin sistem bildirimleri ayrıca kendi panelinde görünür.")
                .setPositiveButton("Bildirim erişimini aç") { _, _ -> launchSystem(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
                .setNegativeButton("Kapat", null).show()
            return
        }
        AlertDialog.Builder(this).setTitle("Bildirimler · ${items.size}")
            .setItems(items.map { "${it.first} — ${it.second}" }.toTypedArray(), null)
            .setPositiveButton("Tamam", null).show()
    }

    private fun rebuildRows() {
        buildHome()
        refreshJarvisStatus()
    }

    private fun visibleApps(): List<LaunchApp> {
        if (activeProfile == "adult") return apps
        val allowed = getSharedPreferences("tv_profiles", MODE_PRIVATE).getStringSet("apps_$activeProfile", emptySet()) ?: emptySet()
        return apps.filter { allowed.contains(it.packageName) }
    }

    private fun favorites(): List<LaunchApp> {
        val saved = getSharedPreferences("tv_profiles", MODE_PRIVATE).getStringSet("favorites", emptySet()) ?: emptySet()
        return visibleApps().filter { saved.contains(it.packageName) }
    }

    private fun loadApps(): List<LaunchApp> {
        val pm = packageManager
        val intents = listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        )
        val map = linkedMapOf<String, ResolveInfo>()
        intents.forEach { intent -> pm.queryIntentActivities(intent, 0).forEach { map.putIfAbsent(it.activityInfo.packageName, it) } }
        return map.values.filter { it.activityInfo.packageName != packageName }
            .mapNotNull { info -> runCatching {
                val launch = pm.getLaunchIntentForPackage(info.activityInfo.packageName) ?: Intent(Intent.ACTION_MAIN).setClassName(info.activityInfo.packageName, info.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                LaunchApp(info.activityInfo.packageName, info.loadLabel(pm).toString(), info.loadIcon(pm), launch, info.activityInfo.applicationInfo.category)
            }.getOrNull() }
            .sortedBy { it.label.lowercase(Locale.ROOT) }
    }

    private fun isMedia(label: String): Boolean = listOf("video", "media", "music", "youtube", "netflix", "play", "iptv", "tv").any { label.lowercase(Locale.ROOT).contains(it) }

    private fun refreshClock() {
        if (::clockText.isInitialized) clockText.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }

    private fun scheduleSaver() {
        idleRunnable?.let(handler::removeCallbacks)
        idleRunnable = Runnable { if (!isFinishing) showSaver() }
        handler.postDelayed(idleRunnable!!, 5 * 60 * 1000L)
    }

    private fun showSaver() {
        if (saver != null) return
        val overlay = SpaceSaverView(this)
        overlay.setOnClickListener { hideSaver() }
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        saver = overlay
    }

    private fun hideSaver() {
        saver?.let(root::removeView)
        saver = null
        scheduleSaver()
    }

    override fun onUserInteraction() { super.onUserInteraction(); if (saver != null) hideSaver() else scheduleSaver() }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (saver != null) { hideSaver(); return true }
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MENU -> { showControlCenter(); return true }
                KeyEvent.KEYCODE_SEARCH -> { showSearch(); return true }
                KeyEvent.KEYCODE_NOTIFICATION -> { showNotifications(); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun launchSystem(action: String) {
        runCatching { startActivity(Intent(action)) }.onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun profileLabel(key: String) = when (key) { "child" -> "Çocuk"; "guest" -> "Misafir"; else -> "Yetişkin" }
    private fun text(value: String, size: Int, color: Int) = TextView(this).apply { text = value; textSize = size.toFloat(); setTextColor(color) }
    private fun pill(value: String, action: () -> Unit) = TextView(this).apply {
        text = value; textSize = 11f; gravity = Gravity.CENTER; setTextColor(0xffe4dfd2.toInt()); isFocusable = true; isFocusableInTouchMode = true
        background = rounded(0xff17191e.toInt(), 0xff33363c.toInt(), dp(18), dp(1)); setOnClickListener { action() }
        setOnFocusChangeListener { view, focused -> view.background = rounded(if (focused) 0xff2a2c31.toInt() else 0xff17191e.toInt(), if (focused) 0xffd2ae60.toInt() else 0xff33363c.toInt(), dp(18), dp(1)) }
    }
    private fun marginParams(width: Int, height: Int, end: Int) = LinearLayout.LayoutParams(width, height).apply { marginEnd = dp(end) }
    private fun rounded(color: Int, stroke: Int, radius: Int, strokeWidth: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radius.toFloat(); if (stroke != 0) setStroke(strokeWidth, stroke) }
    private fun gradient(top: Int, bottom: Int, radius: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(top, bottom)).apply { cornerRadius = radius.toFloat(); setStroke(dp(1), 0xff353a3d.toInt()) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun marginParams(width: Int, height: Int, left: Int, right: Int) = LinearLayout.LayoutParams(width, height).apply { leftMargin = dp(left); rightMargin = dp(right) }

    override fun onDestroy() { io.shutdownNow(); idleRunnable?.let(handler::removeCallbacks); super.onDestroy() }
}

private data class LaunchApp(val packageName: String, val label: String, val icon: android.graphics.drawable.Drawable, val launchIntent: Intent, val category: Int)
