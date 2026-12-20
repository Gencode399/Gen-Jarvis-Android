package com.gen.tvos27

/** JNI facade for the TV's C++ core; pure Kotlin fallback keeps search usable if loading fails. */
object NativeCore {
    val nativeAvailable: Boolean by lazy { runCatching { System.loadLibrary("gentv_core"); true }.getOrDefault(false) }

    fun searchScore(query: String, label: String): Int = if (nativeAvailable) nativeSearchScore(query, label) else {
        val q = query.trim().lowercase()
        val value = label.trim().lowercase()
        when {
            q.isEmpty() || value.isEmpty() -> 0
            value == q -> 1000
            value.startsWith(q) -> 800 - value.length.coerceAtMost(200)
            value.contains(q) -> 500 - value.indexOf(q).coerceAtMost(400)
            else -> 0
        }
    }

    fun tileScalePercent(focused: Boolean): Int = if (nativeAvailable) nativeTileScalePercent(focused) else if (focused) 107 else 100
    fun profileAccent(profile: Int): Int = if (nativeAvailable) nativeProfileAccent(profile) else when (profile) { 1 -> 0xff71b7d0.toInt(); 2 -> 0xffb79bdd.toInt(); else -> 0xffe5b85c.toInt() }
    fun version(): Int = if (nativeAvailable) nativeVersion() else 0

    private external fun nativeSearchScore(query: String, label: String): Int
    private external fun nativeTileScalePercent(focused: Boolean): Int
    private external fun nativeProfileAccent(profile: Int): Int
    private external fun nativeVersion(): Int
}
