package com.gen.tvos27

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import android.media.tv.TvInputService
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import java.util.concurrent.Executors

/**
 * Android TV Input Framework adapter. Compatible Live TV hosts can tune Gen IPTV channels without
 * embedding or copying another vendor's Live Channels application.
 */
class IptvTvInputService : TvInputService() {
    override fun onCreateSession(inputId: String): Session = PlaybackSession(inputId)

    private inner class PlaybackSession(private val inputId: String) : Session(this@IptvTvInputService) {
        private val main = Handler(Looper.getMainLooper())
        private val io = Executors.newSingleThreadExecutor()
        private var mediaPlayer: MediaPlayer? = null
        private var surface: Surface? = null
        private var generation = 0
        private var released = false

        override fun onTune(channelUri: Uri): Boolean {
            if (!TvContract.isChannelUri(channelUri)) {
                notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_UNKNOWN)
                return false
            }
            val request = ++generation
            releasePlayer()
            notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING)
            io.execute {
                val channel = runCatching { channelFor(channelUri) }.getOrNull()
                main.post {
                    if (released || request != generation) return@post
                    if (channel == null) {
                        notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_UNKNOWN)
                        return@post
                    }
                    startPlayback(channel, channelUri, request)
                }
            }
            return true
        }

        override fun onSetSurface(surface: Surface?): Boolean {
            this.surface = surface
            return runCatching {
                mediaPlayer?.setSurface(surface)
                true
            }.getOrDefault(false)
        }

        override fun onSetStreamVolume(volume: Float) {
            val normalized = volume.coerceIn(0f, 1f)
            runCatching { mediaPlayer?.setVolume(normalized, normalized) }
        }

        override fun onSetCaptionEnabled(enabled: Boolean) = Unit

        override fun onRelease() {
            released = true
            generation++
            io.shutdownNow()
            releasePlayer()
            surface = null
        }

        private fun channelFor(channelUri: Uri): IptvChannel? {
            val row = contentResolver.query(
                channelUri,
                arrayOf(TvContract.Channels.COLUMN_INPUT_ID, TvContract.Channels.COLUMN_INTERNAL_PROVIDER_ID),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst() || cursor.getString(0) != inputId) return@use null
                cursor.getString(1)
            } ?: return null
            if (row.isNullOrBlank()) return null
            return IptvRepository(this@IptvTvInputService).tvInputCatalog().firstOrNull { it.id == row }
        }

        private fun startPlayback(channel: IptvChannel, channelUri: Uri, request: Int) {
            val player = MediaPlayer()
            mediaPlayer = player
            try {
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build()
                )
                player.setOnPreparedListener { prepared ->
                    if (released || request != generation) {
                        runCatching { prepared.release() }
                        return@setOnPreparedListener
                    }
                    runCatching { surface?.let(prepared::setSurface) }
                    runCatching { prepared.start() }
                        .onSuccess {
                            notifyTuned(channelUri)
                            notifyVideoAvailable()
                        }
                        .onFailure { notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_UNKNOWN) }
                }
                player.setOnErrorListener { failed, _, _ ->
                    if (request == generation && !released) {
                        notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_UNKNOWN)
                    }
                    runCatching { failed.release() }
                    if (mediaPlayer === failed) mediaPlayer = null
                    true
                }
                player.setOnCompletionListener {
                    if (request == generation && !released) {
                        notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_UNKNOWN)
                    }
                }
                surface?.let(player::setSurface)
                player.setDataSource(this@IptvTvInputService, Uri.parse(channel.url), streamHeaders(channel))
                player.prepareAsync()
            } catch (_: Exception) {
                if (mediaPlayer === player) mediaPlayer = null
                runCatching { player.release() }
                notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_UNKNOWN)
            }
        }

        private fun releasePlayer() {
            val old = mediaPlayer
            mediaPlayer = null
            if (old != null) {
                runCatching { old.setOnPreparedListener(null) }
                runCatching { old.setOnErrorListener(null) }
                runCatching { old.setOnCompletionListener(null) }
                runCatching { old.stop() }
                runCatching { old.reset() }
                runCatching { old.release() }
            }
        }

        private fun streamHeaders(channel: IptvChannel): Map<String, String> = buildMap {
            put("User-Agent", channel.userAgent.ifBlank { "GenTVOS27/27.0" })
            if (channel.referer.isNotBlank()) put("Referer", channel.referer)
        }
    }
}
