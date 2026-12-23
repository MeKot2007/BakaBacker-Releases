package com.myplayer.app.audio

import android.net.Uri
import com.myplayer.app.PcmChunk
import com.myplayer.app.PcmEncodings
import com.myplayer.app.PcmSink
import java.io.IOException
import com.myplayer.app.streaming.StreamingSources

/**
 * Декодирование локального файла в 16-битный PCM для анализа («Моя волна», ритм-charts):
 * аналог MediaExtractor + MediaCodec на Android. Приёмник может остановить декодирование.
 */
internal object PcmDecoder {
    private const val CHUNK_FRAMES = 4096

    /**
     * Читает [uri] с позиции [seekFraction] (доля длительности), передавая порции в [sink].
     * Возвращает false, если источник открыть или прочитать не удалось.
     */
    fun decode(uri: Uri, seekFraction: Float, fallbackDurationMs: Long, sink: PcmSink): Boolean {
        val input = try {
            StreamingSources.input(uri)
        } catch (e: IOException) {
            return false
        }
        val decoder = try {
            FfmpegDecoder.open(input, targetFormat = PcmSampleFormat.S16)
        } catch (e: Throwable) {
            return false
        }
        try {
            // как на Android: длительность неизвестна — берётся запасная и не меньше секунды
            val durationUs = (decoder.info.durationUs.takeIf { it > 0L } ?: fallbackDurationMs * 1000L)
                .coerceAtLeast(1_000_000L)
            if (seekFraction > 0f) decoder.seekTo((durationUs * seekFraction).toLong())
            val buffer = ByteArray(decoder.frameBytes * CHUNK_FRAMES)
            while (true) {
                val frames = decoder.decodeInto(buffer, 0, CHUNK_FRAMES)
                if (frames <= 0) break
                val endUs = decoder.chunkStartUs + frames * 1_000_000L / decoder.sampleRate
                val progress = (endUs.toFloat() / durationUs).coerceIn(0f, 1f)
                val keep = sink.onChunk(
                    PcmChunk(
                        decoder.chunkStartUs, progress, decoder.sampleRate, decoder.channels,
                        PcmEncodings.PCM_16BIT, buffer, 0, frames * decoder.frameBytes
                    )
                )
                if (!keep) break
            }
            return true
        } finally {
            decoder.close()
        }
    }
}
