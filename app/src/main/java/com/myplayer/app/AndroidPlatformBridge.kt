package com.myplayer.app

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.io.File
import java.util.Locale

/**
 * Android-реализация [PlatformBridge]: медиатека из MediaStore, транспорт — MediaController
 * к [PlaybackService], качество звука через MediaExtractor.
 */
@UnstableApi
class AndroidPlatformBridge(private val app: Application) : PlatformBridge {

    override fun appContext(): Context = app

    override fun coverCachePolicy(): CoverCachePolicy =
        (app as? BakaBackerApp)?.coverCachePolicy ?: super.coverCachePolicy()

    override fun batteryPercent(): Int? = runCatching {
        app.getSystemService(android.os.BatteryManager::class.java)
            ?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }
    }.getOrNull()

    override fun connectPlaybackTransport(
        context: Context,
        onConnected: (PlayerTransport?) -> Unit
    ): PlaybackConnection {
        val future = MediaController.Builder(
            context,
            SessionToken(context, ComponentName(context, PlaybackService::class.java))
        ).buildAsync()
        future.addListener({
            val controller = runCatching { future.get() }.getOrNull()
            onConnected(controller?.let { Media3PlayerTransport(it) })
        }, ContextCompat.getMainExecutor(context))
        return PlaybackConnection { MediaController.releaseFuture(future) }
    }

    // Атрибуты те же, что были у ExoPlayer ритм-игры: музыка с обработкой потери аудиофокуса
    override fun createInProcessPlayer(context: Context): PlayerTransport =
        Media3PlayerTransport(
            ExoPlayer.Builder(context)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .setUsage(C.USAGE_MEDIA)
                        .build(),
                    /* handleAudioFocus = */ true
                )
                .build()
        )

    override fun queryLocalAudioTracks(context: Context): List<AudioTrack> {
        val result = mutableListOf<AudioTrack>()
        val cr = context.contentResolver
        val proj = mutableListOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            proj.add(MediaStore.Audio.Media.RELATIVE_PATH)
            proj.add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
        }
        cr.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj.toTypedArray(),
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 5000",
            null, "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val addedCol = c.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val modCol = c.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
            val dispCol = c.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val dataCol = c.getColumnIndex(MediaStore.Audio.Media.DATA)
            val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) else -1
            val buckCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME) else -1

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val title = c.getString(titleCol) ?: "Без названия"
                val rawArtist = c.getString(artistCol)
                val artist = if (rawArtist.isNullOrBlank() || rawArtist == "<unknown>") "Неизвестный исполнитель" else rawArtist
                val album = c.getString(albumCol) ?: "Без альбома"
                val albumId = c.getLong(albumIdCol)
                val duration = c.getLong(durCol)
                val dateAdded = maxOf(if (addedCol >= 0) c.getLong(addedCol) else 0L, if (modCol >= 0) c.getLong(modCol) else 0L)
                val displayName = if (dispCol >= 0) c.getString(dispCol) ?: title else title
                val filePath = if (dataCol >= 0) runCatching { c.getString(dataCol) }.getOrNull() else null
                val relPath = if (relCol >= 0) runCatching { c.getString(relCol) }.getOrNull() else null
                val bucket = if (buckCol >= 0) runCatching { c.getString(buckCol) }.getOrNull() else null

                val parent = filePath?.let { runCatching { File(it).parentFile }.getOrNull() }
                val folderPath = parent?.absolutePath ?: relPath?.trimEnd('/') ?: "Внутренняя память"
                val folderName = parent?.name?.takeIf { it.isNotBlank() } ?: bucket?.takeIf { it.isNotBlank() }
                    ?: relPath?.trim('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Внутренняя память"

                result.add(
                    AudioTrack(
                        id, title, artist, album, duration, dateAdded,
                        ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                        ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId),
                        displayName, filePath, folderName, folderPath
                    )
                )
            }
        }
        return result
    }

    @Suppress("DEPRECATION")
    override fun probeAudioQualityLabel(context: Context, track: AudioTrack): String? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, track.uri, null)
            var fmt: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) { fmt = f; break }
            }
            val mime = fmt?.getString(MediaFormat.KEY_MIME).orEmpty().lowercase(Locale.US)
            val ext = track.fileName.substringAfterLast('.', "").uppercase(Locale.US)
            val codec = when {
                mime.contains("opus") -> "OPUS"; mime.contains("flac") -> "FLAC"; mime.contains("mpeg") -> "MP3"
                mime.contains("mp4a") -> if (ext == "M4A") "AAC" else ext.ifEmpty { "AAC" }
                mime.contains("vorbis") -> "OGG"; mime.contains("alac") -> "ALAC"; mime.contains("raw") -> "WAV"
                ext.isNotEmpty() -> ext else -> "AUDIO"
            }
            val sr = if (fmt?.containsKey(MediaFormat.KEY_SAMPLE_RATE) == true) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
            val bitsPerSample = runCatching {
                when {
                    fmt?.containsKey("bits-per-sample") == true -> fmt.getInteger("bits-per-sample")
                    codec == "FLAC" -> readFlacBitsPerSample(context, track.uri)
                    else -> 0
                }
            }.getOrDefault(0)
            var br = if (fmt?.containsKey(MediaFormat.KEY_BIT_RATE) == true) fmt.getInteger(MediaFormat.KEY_BIT_RATE) / 1000 else 0
            if (br <= 0 && track.durationMs > 0L) {
                val bytes = runCatching { context.contentResolver.openAssetFileDescriptor(track.uri, "r")?.use { it.length } }.getOrNull() ?: -1L
                if (bytes > 0L) br = ((bytes * 8L) / track.durationMs).toInt()
            }
            buildList {
                add(codec)
                if (bitsPerSample in 16..64) add("${bitsPerSample}-bit")
                if (sr > 0) add(if (sr % 1000 == 0) "${sr / 1000} kHz" else String.format(Locale.US, "%.1f kHz", sr / 1000.0))
                if (br > 0) add("$br kbps")
            }.joinToString("  ·  ")
        } catch (_: Exception) {
            track.fileName.substringAfterLast('.', "").uppercase(Locale.US).ifEmpty { null }
        } finally { runCatching { extractor.release() } }
    }

    private fun readFlacBitsPerSample(context: Context, uri: Uri): Int {
        return context.contentResolver.openInputStream(uri)?.use { input ->
            val header = ByteArray(26)
            var readTotal = 0
            while (readTotal < header.size) {
                val r = input.read(header, readTotal, header.size - readTotal)
                if (r <= 0) break
                readTotal += r
            }
            // "fLaC" + STREAMINFO блок (тип 0): битность хранится в 5 битах между байтами 20 и 21
            if (readTotal >= 22 &&
                header[0] == 'f'.code.toByte() &&
                header[1] == 'L'.code.toByte() &&
                header[2] == 'a'.code.toByte() &&
                header[3] == 'C'.code.toByte() &&
                (header[4].toInt() and 0x7F) == 0
            ) {
                val b20 = header[20].toInt() and 0xFF
                val b21 = header[21].toInt() and 0xFF
                (((b20 and 0x01) shl 4) or (b21 ushr 4)) + 1
            } else 0
        } ?: 0
    }

    /**
     * Декодирование в PCM: MediaExtractor читает первый аудиодорожку, MediaCodec отдаёт порции
     * little-endian PCM. Приёмник может остановить декодирование (анализу «Моей волны» хватает ~5.5 с).
     */
    override fun decodeAudioToPcm(
        context: Context,
        uri: Uri,
        seekFraction: Float,
        fallbackDurationMs: Long,
        sink: PcmSink
    ): Boolean {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var scratch = ByteArray(0)
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = f
                    break
                }
            }
            val format = trackFormat ?: return false
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return false
            extractor.selectTrack(audioTrackIndex)

            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                fallbackDurationMs * 1000L
            }.coerceAtLeast(1_000_000L)
            if (seekFraction > 0f) {
                extractor.seekTo((durationUs * seekFraction).toLong(), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44_100
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            var encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) format.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var lastInputPtsUs = 0L
            var polls = 0

            while (!outputDone && polls < MAX_DECODE_POLLS) {
                polls++
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val pts = extractor.sampleTime.coerceAtLeast(0L)
                                codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                extractor.advance()
                                lastInputPtsUs = pts
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 8_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) encoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        var stop = false
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            if (scratch.size < bufferInfo.size) scratch = ByteArray(bufferInfo.size)
                            outBuf.get(scratch, 0, bufferInfo.size)
                            val progress = (lastInputPtsUs.toFloat() / durationUs).coerceIn(0f, 1f)
                            stop = !sink.onChunk(
                                PcmChunk(bufferInfo.presentationTimeUs, progress, sampleRate, channels, encoding, scratch, 0, bufferInfo.size)
                            )
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (stop || (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    }
                }
            }
            return true
        } catch (_: Exception) {
            return false
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    override fun onAppearanceChanged(context: Context, appearance: AppearanceSettings) {
        PlayerWidgetUpdater.syncTheme(context, appearance.appTheme, appearance.amoledBlack, appearance.vividTheme)
    }

    override fun setSystemBarsAppearance(context: Context, lightBars: Boolean) {
        val window = context.findActivity()?.window ?: return
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
    }

    override fun mainActivityIntent(context: Context): Intent = Intent(context, MainActivity::class.java)

    private companion object {
        /** Страховочный предел опросов декодера (полный трек — сотни тысяч порций). */
        const val MAX_DECODE_POLLS = 400_000
    }

    private fun Context.findActivity(): Activity? {
        var ctx: Context? = this
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }
}
