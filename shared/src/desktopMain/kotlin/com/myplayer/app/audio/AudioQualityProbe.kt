package com.myplayer.app.audio

import android.net.Uri
import java.io.File
import java.util.Locale

/**
 * Строка качества звука в том же виде, что на Android: «FLAC  ·  24-bit  ·  96 kHz  ·  2304 kbps».
 *
 * FLAC разбирается по заголовку STREAMINFO — так видна настоящая битность источника.
 * Остальные форматы открываются декодером FFmpeg только ради сведений о потоке.
 */
internal object AudioQualityProbe {
    /** [file] — локальный файл (если известен); [extension] — расширение имени без точки. */
    fun label(uri: Uri, file: File?, extension: String): String? {
        val ext = extension.uppercase(Locale.US)
        if (file != null && file.isFile) {
            val streamInfo = runCatching { file.inputStream().use { FlacStreamInfo.read(it) } }.getOrNull()
            if (streamInfo != null) {
                return label("FLAC", streamInfo.bitsPerSample, streamInfo.sampleRate, streamInfo.averageBitRate(file.length()))
            }
        }
        val probed = runCatching {
            localMediaInput(uri).use { input ->
                FfmpegDecoder.open(input).use { decoder ->
                    val info = decoder.info
                    val bitRate: Int = info.bitRate.takeIf { it > 0 }?.toInt()
                        ?: file?.takeIf { it.isFile && info.durationUs > 0 }
                            ?.let { (it.length() * 8L * 1_000_000L / info.durationUs).toInt() }
                        ?: 0
                    label(codecName(info.codecName, ext), info.bitsPerSample, info.sourceSampleRate, bitRate)
                }
            }
        }.getOrNull()
        return probed ?: ext.ifEmpty { null }
    }

    private fun label(codec: String, bitsPerSample: Int, sampleRate: Int, bitRate: Int): String = buildList {
        add(codec)
        if (bitsPerSample in 16..64) add("$bitsPerSample-bit")
        if (sampleRate > 0) {
            add(if (sampleRate % 1000 == 0) "${sampleRate / 1000} kHz" else String.format(Locale.US, "%.1f kHz", sampleRate / 1000.0))
        }
        if (bitRate > 0) add("${bitRate / 1000} kbps")
    }.joinToString("  ·  ")

    private fun codecName(decoderName: String, ext: String): String = when {
        decoderName.startsWith("opus") -> "OPUS"
        decoderName.startsWith("flac") -> "FLAC"
        decoderName.startsWith("mp3") -> "MP3"
        decoderName.startsWith("aac") -> if (ext == "M4A") "AAC" else ext.ifEmpty { "AAC" }
        decoderName.startsWith("vorbis") -> "OGG"
        decoderName.startsWith("alac") -> "ALAC"
        decoderName.startsWith("pcm_") || decoderName.startsWith("adpcm") -> "WAV"
        ext.isNotEmpty() -> ext
        else -> decoderName.uppercase(Locale.US).ifEmpty { "AUDIO" }
    }
}
