package com.myplayer.app.audio

import android.net.Uri
import com.myplayer.app.PlayerTransport
import com.myplayer.app.TransportItem
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.sin

/** WAV (PCM 16 бит, моно) с непрерывным чирпом: частота растёт на 40 Гц за секунду. */
internal fun chirpWav(seconds: Int, rate: Int, amplitude: Double = 0.5): ByteArray {
    val frames = seconds * rate
    val bytes = ByteBuffer.allocate(44 + frames * 2).order(ByteOrder.LITTLE_ENDIAN)
    bytes.put("RIFF".toByteArray())
    bytes.putInt(36 + frames * 2)
    bytes.put("WAVE".toByteArray())
    bytes.put("fmt ".toByteArray())
    bytes.putInt(16)
    bytes.putShort(1)
    bytes.putShort(1)
    bytes.putInt(rate)
    bytes.putInt(rate * 2)
    bytes.putShort(2)
    bytes.putShort(16)
    bytes.put("data".toByteArray())
    bytes.putInt(frames * 2)
    for (i in 0 until frames) {
        val t = i.toDouble() / rate
        bytes.putShort((amplitude * sin(2 * PI * (300.0 * t + 20.0 * t * t)) * 32767).toInt().toShort())
    }
    return bytes.array()
}

/**
 * Источник, который в окне байт [slowWindow] читается медленнее реального времени:
 * декодер не успевает за устройством. Открытие (проба формата) остаётся быстрым.
 */
internal class SlowMediaInput(
    private val bytes: ByteArray,
    private val chunk: Int,
    private val delayMs: Long,
    private val slowWindow: IntRange
) : MediaInput {
    private var position = 0

    override val size: Long get() = bytes.size.toLong()
    override val seekable: Boolean get() = true

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (position >= bytes.size) return 0
        val count = minOf(length, chunk, bytes.size - position)
        System.arraycopy(bytes, position, buffer, offset, count)
        position += count
        if (count > 0 && position in slowWindow) Thread.sleep(delayMs)
        return count
    }

    override fun seek(offset: Long, whence: Int): Long {
        val target = when (whence) {
            MediaInput.SEEK_SET -> offset
            MediaInput.SEEK_CUR -> position + offset
            MediaInput.SEEK_END -> bytes.size + offset
            else -> return -1
        }
        if (target < 0 || target > bytes.size) return -1
        position = target.toInt()
        return target
    }

    override fun close() {}
}

/**
 * Данные в памяти, ведущие себя как файл: после закрытия чтение и перемотка заканчиваются
 * ошибкой. В тестах плеера подставляется вместо MemoryMediaInput, чтобы чтение закрытого
 * источника (как у настоящего файла) не оставалось незамеченным.
 */
internal class FileLikeMemoryInput(private val bytes: ByteArray) : MediaInput {
    private var position = 0

    @Volatile
    var closed = false
        private set

    override val size: Long get() = bytes.size.toLong()
    override val seekable: Boolean get() = true

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (closed) throw IOException("Stream Closed")
        val available = bytes.size - position
        if (available <= 0) return 0
        val count = minOf(length, available)
        System.arraycopy(bytes, position, buffer, offset, count)
        position += count
        return count
    }

    override fun seek(offset: Long, whence: Int): Long {
        if (closed) throw IOException("Stream Closed")
        val target = when (whence) {
            MediaInput.SEEK_SET -> offset
            MediaInput.SEEK_CUR -> position + offset
            MediaInput.SEEK_END -> bytes.size + offset
            else -> return -1
        }
        if (target < 0 || target > bytes.size) return -1
        position = target.toInt()
        return target
    }

    override fun close() {
        closed = true
    }
}

/** Запись событий транспорта: состояния, переходы, скачки позиции, ошибки. */
internal class TestRecorder : PlayerTransport.Listener {
    val states = ArrayList<Int>()
    val playing = ArrayList<Boolean>()
    val transitions = ArrayList<Pair<String, Int>>()
    val discontinuities = ArrayList<Triple<Long, Long, Int>>()
    val errors = ArrayList<Throwable>()

    override fun onPlaybackStateChanged(playbackState: Int) {
        synchronized(this) { states += playbackState }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        synchronized(this) { playing += isPlaying }
    }

    override fun onMediaItemTransition(mediaItem: TransportItem?, reason: Int) {
        synchronized(this) { transitions += (mediaItem?.mediaId ?: "") to reason }
    }

    override fun onPositionDiscontinuity(
        oldPosition: PlayerTransport.PositionInfo,
        newPosition: PlayerTransport.PositionInfo,
        reason: Int
    ) {
        synchronized(this) { discontinuities += Triple(oldPosition.positionMs, newPosition.positionMs, reason) }
    }

    override fun onPlayerError(error: Throwable) {
        synchronized(this) { errors += error }
    }

    fun transitionsAfter(mark: Int): List<Pair<String, Int>> = synchronized(this) { transitions.drop(mark) }
    fun statesAfter(mark: Int): List<Int> = synchronized(this) { states.drop(mark) }
}

/** Плеер на поддельном устройстве с ускоренным временем. */
internal class PlayerTestHarness(
    timeScale: Double = 10.0,
    devices: List<NativeAudioDevice> = listOf(FakeAudioOutputBridge.defaultDevice()),
    profile: OutputProfile = OutputProfile.DEFAULT,
    tuning: EngineTuning = EngineTuning()
) {
    companion object {
        const val RATE = 44_100
    }

    val bridge = FakeAudioOutputBridge(timeScale, devices)
    val library = HashMap<String, ByteArray>()
    val recorder = TestRecorder()
    val player: SeamlessDualDeckPlayer
    var slowWindow: IntRange? = null
    /** Задержка чтения куска медленного источника, мс. */
    var slowDelayMs = 40L

    /** Сколько раз источники открывались заново (повторное использование декодера не считает). */
    val opens = AtomicInteger()

    /** Все открытые источники; проверка того, что прежние закрыты при смене источника. */
    val inputs = CopyOnWriteArrayList<FileLikeMemoryInput>()

    init {
        player = SeamlessDualDeckPlayer(
            bridge,
            { uri ->
                val bytes = library[uri.toString()] ?: throw IOException("Нет источника $uri")
                val window = slowWindow
                if (window != null) {
                    SlowMediaInput(bytes, 8192, slowDelayMs, window)
                } else {
                    opens.incrementAndGet()
                    FileLikeMemoryInput(bytes).also { inputs += it }
                }
            },
            Executor { it.run() },
            tuning = tuning,
            profile = profile
        )
        player.addListener(recorder)
    }

    fun add(key: String, seconds: Int, rate: Int = RATE): TransportItem {
        library["mem://$key"] = chirpWav(seconds, rate)
        return TransportItem(mediaId = key, uri = Uri.parse("mem://$key"), title = key)
    }

    /** Элемент с настоящим файлом из ресурсов теста. */
    fun addFile(key: String, name: String): TransportItem {
        library["mem://$key"] = java.io.File(javaClass.classLoader!!.getResource("audio/$name")!!.toURI()).readBytes()
        return TransportItem(mediaId = key, uri = Uri.parse("mem://$key"), title = key)
    }

    fun release() {
        player.release()
        bridge.shutdown()
    }
}

/** Ждёт выполнения условия; false — истёк таймаут. */
internal fun awaitPlayer(timeoutMs: Long = 8_000, condition: () -> Boolean): Boolean {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
        if (condition()) return true
        Thread.sleep(5)
    }
    return condition()
}
