package com.myplayer.app.audio

import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Формат отсчётов потока вывода — те же значения, что и в нативном мосте. */
internal object PcmSampleFormat {
    const val S16 = 0
    const val S24 = 1
    const val S32 = 2
    const val F32 = 3

    /** Байт на отсчёт: 24 бита едут в 32-битном контейнере (старшие биты). */
    fun bytesPerSample(format: Int): Int = if (format == S16) 2 else 4
}

/** Устройство вывода так, как его видит нативный мост. */
class NativeAudioDevice(
    /** Идентификатор для открытия: ALSA-имя PCM («default», «hw:CARD=…,DEV=…») либо идентификатор WASAPI. */
    val id: String,
    val name: String,
    /** Тип выхода: 0 встроенный, 1 USB-ЦАП, 2 проводной Hi-Fi, 3 HDMI/SPDIF, 4 Bluetooth. */
    val kind: Int,
    val flags: Int,
    val minRate: Int,
    val maxRate: Int,
    val minChannels: Int,
    val maxChannels: Int,
    /** Стандартные частоты, принимаемые железом точно (без пересэмплирования); пусто — диапазон непрерывен. */
    val rates: IntArray = IntArray(0)
) {
    val supportsS16: Boolean get() = flags and NativeAudioBridge.FLAG_S16 != 0
    val supportsS24: Boolean get() = flags and NativeAudioBridge.FLAG_S24 != 0
    val supportsS32: Boolean get() = flags and NativeAudioBridge.FLAG_S32 != 0
    val supportsFloat32: Boolean get() = flags and NativeAudioBridge.FLAG_F32 != 0

    /** Железо открывается напрямую, без микшера и ресемплинга (bit-perfect). */
    val supportsDirect: Boolean get() = flags and NativeAudioBridge.FLAG_DIRECT != 0
    val isDefault: Boolean get() = flags and NativeAudioBridge.FLAG_DEFAULT != 0

    /** Занято другим процессом: возможности неизвестны, пока устройство не освободится. */
    val isBusy: Boolean get() = flags and NativeAudioBridge.FLAG_BUSY != 0

    /** Выход без приёмника (HDMI/DisplayPort без подключённого монитора). */
    val isUnplugged: Boolean get() = flags and NativeAudioBridge.FLAG_UNPLUGGED != 0

    /**
     * Поддерживает ли точная частота без пересэмплирования: железу она должна быть в списке
     * (если список известен), устройства-плагины принимают весь диапазон.
     */
    fun supportsRate(rate: Int): Boolean =
        if (rates.isEmpty() || !supportsDirect) rate in minRate..maxRate else rate in rates

    /**
     * Ближайшая поддержанная частота; не ниже [rate], если такая есть (пересэмплирование вверх
     * ничего не теряет). Когда точный список неизвестен, выбирается из стандартных частот.
     */
    fun nearestRate(rate: Int): Int {
        if (supportsRate(rate)) return rate
        val discrete = supportsDirect && rates.isNotEmpty()
        val available = (if (discrete) rates.toList() else NativeAudioBridge.STANDARD_RATES.toList())
            .filter { it in minRate..maxRate }
        return available.minByOrNull { candidate -> if (candidate < rate) (rate - candidate) * 2 else candidate - rate } ?: rate
    }
}

/**
 * Низкоуровневый мост вывода: устройство, поток и блокирующая запись.
 * Дескриптор потока — непрозрачное число; 0 означает «не открыт».
 */
internal interface AudioOutputBridge {
    fun listDevices(): List<NativeAudioDevice>
    fun lastError(): String?
    fun open(deviceId: String, sampleRate: Int, channels: Int, format: Int, direct: Boolean, periodFrames: Int, bufferFrames: Int): Long
    /** Пишет кадры (блокирует, пока устройство не примет данные); возвращает принятое число либо -1. */
    fun write(handle: Long, data: ByteArray, offset: Int, length: Int): Int
    fun writableFrames(handle: Long): Int
    fun delayFrames(handle: Long): Int
    fun periodFrames(handle: Long): Int
    fun bufferFrames(handle: Long): Int
    fun pause(handle: Long, drain: Boolean)
    fun flush(handle: Long)
    fun close(handle: Long)
}

/**
 * Нативный мост вывода (JNI): ALSA на Linux, WASAPI на Windows. Библиотека лежит в ресурсах
 * (`natives/<платформа>/`) и при первом обращении распаковывается в кэш приложения.
 */
internal object NativeAudioBridge : AudioOutputBridge {
    /** Тип устройства: 0 встроенный, 1 USB-ЦАП, 2 проводной Hi-Fi, 3 HDMI/SPDIF, 4 Bluetooth. */
    const val KIND_INTERNAL = 0
    const val KIND_USB_DAC = 1
    const val KIND_WIRED_HIFI = 2
    const val KIND_DIGITAL = 3
    const val KIND_BLUETOOTH = 4

    /** Стандартные частоты дискретизации — те же, что проверяет нативный мост. */
    val STANDARD_RATES = intArrayOf(8000, 11025, 16000, 22050, 32000, 44100, 48000, 64000, 88200, 96000, 176400, 192000, 352800, 384000)

    const val FLAG_S16 = 1
    const val FLAG_S24 = 2
    const val FLAG_S32 = 4
    const val FLAG_F32 = 8
    const val FLAG_DIRECT = 16
    const val FLAG_DEFAULT = 32
    const val FLAG_BUSY = 64
    const val FLAG_UNPLUGGED = 128

    private const val FIELD_SEPARATOR = '\u0001'
    private const val LIBRARY_NAME = "baka_audio"

    @Volatile
    private var loaded = false

    /** Распаковывает и загружает нативную библиотеку; повторные вызовы ничего не делают. */
    @Synchronized
    private fun ensureLoaded() {
        if (loaded) return
        val os = System.getProperty("os.name", "").lowercase()
        val arch = System.getProperty("os.arch", "").lowercase()
        val directory = when {
            os.contains("win") -> "windows-" + if (arch.contains("aarch64") || arch.contains("arm")) "arm64" else "x86_64"
            os.contains("linux") -> "linux-" + if (arch.contains("aarch64") || arch.contains("arm")) "arm64" else "x86_64"
            else -> throw UnsatisfiedLinkError("Baka Backer: нативный аудиомост не собран для $os ($arch)")
        }
        val fileName = if (os.contains("win")) "$LIBRARY_NAME.dll" else "lib$LIBRARY_NAME.so"
        val resource = "/natives/$directory/$fileName"
        val stream = NativeAudioBridge::class.java.getResourceAsStream(resource)
            ?: throw UnsatisfiedLinkError("Baka Backer: в сборке нет нативного аудиомоста $resource")
        val bytes = try {
            stream.use { it.readBytes() }
        } catch (e: IOException) {
            throw IOException("Baka Backer: не удалось прочитать нативный аудиомост $resource", e)
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val suffix = digest.take(6).joinToString("") { "%02x".format(it) }
        val target = File(File(AndroidCompatEnv.cacheDir, "native"), "$LIBRARY_NAME-$suffix-$fileName")
        if (!target.isFile || target.length() != bytes.size.toLong()) {
            target.parentFile?.mkdirs()
            val temporary = File(target.parentFile, target.name + ".tmp")
            try {
                temporary.writeBytes(bytes)
                if (!temporary.renameTo(target) && !target.isFile) {
                    temporary.copyTo(target, overwrite = true)
                }
            } finally {
                temporary.delete()
            }
        }
        System.load(target.absolutePath)
        loaded = true
    }

    private fun requireLoaded() {
        if (!loaded) ensureLoaded()
    }

    private fun parseDevice(entry: String): NativeAudioDevice? {
        val fields = entry.split(FIELD_SEPARATOR)
        if (fields.size < 8) return null
        return runCatching {
            NativeAudioDevice(
                id = fields[0],
                name = fields[1],
                kind = fields[2].toInt(),
                flags = fields[3].toInt(),
                minRate = fields[4].toInt(),
                maxRate = fields[5].toInt(),
                minChannels = fields[6].toInt(),
                maxChannels = fields[7].toInt(),
                rates = fields.getOrNull(8)?.takeIf { it.isNotEmpty() }?.split(',')?.mapNotNull { it.toIntOrNull() }?.toIntArray()
                    ?: IntArray(0)
            )
        }.getOrNull()
    }

    override fun listDevices(): List<NativeAudioDevice> {
        requireLoaded()
        return nListDevices().mapNotNull { parseDevice(it) }
    }

    override fun lastError(): String? {
        if (!loaded) return null
        return nLastError()
    }

    override fun open(
        deviceId: String,
        sampleRate: Int,
        channels: Int,
        format: Int,
        direct: Boolean,
        periodFrames: Int,
        bufferFrames: Int
    ): Long {
        requireLoaded()
        return nOpen(deviceId, sampleRate, channels, format, direct, periodFrames, bufferFrames)
    }

    override fun write(handle: Long, data: ByteArray, offset: Int, length: Int): Int =
        nWrite(handle, data, offset, length)

    override fun writableFrames(handle: Long): Int = nWritableFrames(handle)

    override fun delayFrames(handle: Long): Int = nDelayFrames(handle)

    override fun periodFrames(handle: Long): Int = nPeriodFrames(handle)

    override fun bufferFrames(handle: Long): Int = nBufferFrames(handle)

    override fun pause(handle: Long, drain: Boolean) = nPause(handle, drain)

    override fun flush(handle: Long) = nFlush(handle)

    override fun close(handle: Long) = nClose(handle)

    fun version(): Int {
        requireLoaded()
        return nVersion()
    }

    private external fun nVersion(): Int
    private external fun nListDevices(): Array<String>
    private external fun nLastError(): String?
    private external fun nOpen(
        deviceId: String,
        sampleRate: Int,
        channels: Int,
        format: Int,
        direct: Boolean,
        periodFrames: Int,
        bufferFrames: Int
    ): Long

    private external fun nWrite(handle: Long, data: ByteArray, offset: Int, length: Int): Int
    private external fun nWritableFrames(handle: Long): Int
    private external fun nDelayFrames(handle: Long): Int
    private external fun nPeriodFrames(handle: Long): Int
    private external fun nBufferFrames(handle: Long): Int
    private external fun nPause(handle: Long, drain: Boolean)
    private external fun nFlush(handle: Long)
    private external fun nClose(handle: Long)
}
