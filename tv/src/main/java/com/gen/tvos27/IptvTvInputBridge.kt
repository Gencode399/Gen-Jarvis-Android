package com.gen.tvos27

import android.content.ComponentName
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.tv.TvContract
import android.media.tv.TvInputManager

internal data class IptvTvInputSyncSummary(
    val inputAvailable: Boolean,
    val channelCount: Int,
    val programCount: Int,
    val message: String
)

/** Publishes user-requested channel/EPG metadata to Android TV's local TvProvider. */
internal object IptvTvInputBridge {
    private const val MAX_PROGRAMS_PER_CHANNEL = 500
    private const val PROGRAM_WINDOW_PAST_MS = 24L * 60L * 60L * 1000L
    private const val PROGRAM_WINDOW_FUTURE_MS = 7L * 24L * 60L * 60L * 1000L
    private const val BULK_INSERT_SIZE = 100

    fun removeChannels(context: Context, internalProviderIds: Set<String>) {
        if (internalProviderIds.isEmpty()) return
        val app = context.applicationContext
        val manager = app.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager ?: return
        val expectedComponent = ComponentName(app, IptvTvInputService::class.java)
        val input = manager.tvInputList.firstOrNull { info ->
            val service = info.serviceInfo
            service.packageName == expectedComponent.packageName && service.name == expectedComponent.className
        } ?: return
        val rows = HashMap<String, Long>()
        app.contentResolver.query(
            TvContract.buildChannelsUriForInput(input.id),
            arrayOf(TvContract.Channels._ID, TvContract.Channels.COLUMN_INTERNAL_PROVIDER_ID),
            null,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val providerId = cursor.getString(1)
                if (providerId in internalProviderIds) rows[providerId] = cursor.getLong(0)
            }
        }
        rows.values.forEach { rowId ->
            app.contentResolver.delete(TvContract.buildProgramsUriForChannel(rowId), null, null)
            app.contentResolver.delete(TvContract.buildChannelUri(rowId), null, null)
        }
    }

    fun sync(
        context: Context,
        repository: IptvRepository,
        sources: List<IptvLoadResult>
    ): IptvTvInputSyncSummary {
        val app = context.applicationContext
        val channels = repository.saveTvInputCatalog(sources.flatMap { it.channels })
        val manager = app.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
            ?: return IptvTvInputSyncSummary(
                inputAvailable = false,
                channelCount = channels.size,
                programCount = 0,
                message = "Android TV Input Framework bu cihazda bulunamadı. Şifreli yerel katalog hazırlandı."
            )
        val expectedComponent = ComponentName(app, IptvTvInputService::class.java)
        val input = manager.tvInputList.firstOrNull { info ->
            val service = info.serviceInfo
            service.packageName == expectedComponent.packageName && service.name == expectedComponent.className
        } ?: return IptvTvInputSyncSummary(
            inputAvailable = false,
            channelCount = channels.size,
            programCount = 0,
            message = "Gen IPTV TV girişi bu cihazda listelenmiyor. Şifreli yerel katalog hazırlandı."
        )

        val resolver = app.contentResolver
        val existing = LinkedHashMap<String, Long>()
        resolver.query(
            TvContract.buildChannelsUriForInput(input.id),
            arrayOf(TvContract.Channels._ID, TvContract.Channels.COLUMN_INTERNAL_PROVIDER_ID),
            null,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val providerId = cursor.getString(1)
                if (!providerId.isNullOrBlank()) existing[providerId] = cursor.getLong(0)
            }
        }

        val channelRows = LinkedHashMap<String, Long>()
        channels.forEachIndexed { index, channel ->
            val values = ContentValues().apply {
                put(TvContract.Channels.COLUMN_INPUT_ID, input.id)
                put(TvContract.Channels.COLUMN_TYPE, TvContract.Channels.TYPE_OTHER)
                put(TvContract.Channels.COLUMN_SERVICE_TYPE, TvContract.Channels.SERVICE_TYPE_AUDIO_VIDEO)
                put(TvContract.Channels.COLUMN_DISPLAY_NUMBER, (index + 1).toString())
                put(TvContract.Channels.COLUMN_DISPLAY_NAME, channel.name.take(80))
                put(TvContract.Channels.COLUMN_DESCRIPTION, "${channel.playlistName} · ${channel.group}".take(300))
                // Opaque stable hash only. Provider URLs and HTTP headers stay in the encrypted app catalog.
                put(TvContract.Channels.COLUMN_INTERNAL_PROVIDER_ID, channel.id)
            }
            val existingId = existing[channel.id]
            val channelUri = if (existingId == null) {
                resolver.insert(TvContract.Channels.CONTENT_URI, values)
            } else {
                val uri = TvContract.buildChannelUri(existingId)
                resolver.update(uri, values, null, null)
                uri
            } ?: return@forEachIndexed
            channelRows[channel.id] = ContentUris.parseId(channelUri)
        }

        val desiredIds = channels.mapTo(HashSet()) { it.id }
        existing.forEach { (providerId, rowId) ->
            if (providerId !in desiredIds) {
                resolver.delete(TvContract.buildChannelUri(rowId), null, null)
            }
        }

        val programsByChannel = HashMap<String, List<IptvProgram>>()
        sources.forEach { source -> programsByChannel.putAll(source.programsByChannel) }
        val now = System.currentTimeMillis()
        var insertedProgramCount = 0
        channels.forEach { channel ->
            val channelRowId = channelRows[channel.id] ?: return@forEach
            val programsUri = TvContract.buildProgramsUriForChannel(channelRowId)
            resolver.delete(programsUri, null, null)
            val selectedPrograms = programsByChannel[channel.id].orEmpty()
                .asSequence()
                .filter { it.endMs > now - PROGRAM_WINDOW_PAST_MS && it.startMs < now + PROGRAM_WINDOW_FUTURE_MS }
                .sortedBy { it.startMs }
                .take(MAX_PROGRAMS_PER_CHANNEL)
                .toList()
            selectedPrograms.chunked(BULK_INSERT_SIZE).forEach { batch ->
                val values = batch.map { program ->
                    ContentValues().apply {
                        put(TvContract.Programs.COLUMN_CHANNEL_ID, channelRowId)
                        put(TvContract.Programs.COLUMN_TITLE, program.title.take(400))
                        put(TvContract.Programs.COLUMN_START_TIME_UTC_MILLIS, program.startMs)
                        put(TvContract.Programs.COLUMN_END_TIME_UTC_MILLIS, program.endMs)
                        if (program.description.isNotBlank()) {
                            put(TvContract.Programs.COLUMN_SHORT_DESCRIPTION, program.description.take(500))
                            put(TvContract.Programs.COLUMN_LONG_DESCRIPTION, program.description.take(4_000))
                        }
                        put(TvContract.Programs.COLUMN_INTERNAL_PROVIDER_ID, "${channel.id}:${program.startMs}")
                    }
                }.toTypedArray()
                insertedProgramCount += resolver.bulkInsert(programsUri, values)
            }
        }

        return IptvTvInputSyncSummary(
            inputAvailable = true,
            channelCount = channelRows.size,
            programCount = insertedProgramCount,
            message = "Android TV kataloğuna ${channelRows.size} kanal ve $insertedProgramCount EPG programı aktarıldı."
        )
    }
}
