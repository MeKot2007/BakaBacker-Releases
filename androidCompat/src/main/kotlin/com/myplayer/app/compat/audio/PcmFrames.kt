package com.myplayer.app.compat.audio

/**
 * Декодированный PCM целиком в памяти: interleaved 16-битные сэмплы
 * ([channels] сэмплов на кадр). Используется SoundPool и MediaPlayer.
 */
internal class PcmFrames(val sampleRate: Int, val channels: Int, val pcm: ShortArray) {
    val frameCount: Long
        get() = if (channels > 0) (pcm.size / channels).toLong() else 0L
}

/** Читает весь [PcmSource] в память и закрывает его. */
internal fun PcmSource.readAllFrames(): PcmFrames {
    val ch = channels.coerceAtLeast(1)
    val declared = frameCount
    var data: ShortArray
    var frames: Long = 0
    if (declared > 0) {
        data = ShortArray((declared * ch).coerceAtMost(1 shl 24).toInt().coerceAtLeast(1))
        while (frames < declared) {
            val want = ((declared - frames).coerceAtMost(65536L)).toInt()
            val dstOffset = (frames * ch).toInt()
            if (dstOffset + want * ch > data.size) data = data.copyOf(dstOffset + want * ch)
            val got = readInterleaved(data, dstOffset, want)
            if (got <= 0) break
            frames += got
        }
        if (frames < declared) data = data.copyOf((frames * ch).toInt())
    } else {
        data = ShortArray(64 * ch)
        while (true) {
            if ((frames + 1) * ch > data.size) {
                data = data.copyOf((data.size * 2).coerceAtMost(1 shl 24))
            }
            val got = readInterleaved(data, (frames * ch).toInt(), 1)
            if (got <= 0) break
            frames += got
        }
        data = data.copyOf((frames * ch).toInt())
    }
    close()
    return PcmFrames(sampleRate, ch, data)
}
