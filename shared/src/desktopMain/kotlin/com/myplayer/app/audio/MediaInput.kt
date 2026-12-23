package com.myplayer.app.audio

import android.content.Uris
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Источник байтов для декодера: локальный файл, кэш стриминга или сеть.
 *
 * Декодер читает его через собственный AVIOContext, поэтому все форматы FFmpeg работают
 * одинаково и с файлом, и с потоком, и с URL, которому нужны особые заголовки запроса.
 */
interface MediaInput : Closeable {
    /** Длина источника в байтах либо -1, если она неизвестна (поток). */
    val size: Long

    /** true, если [seek] поддерживается (у потока перемотка невозможна). */
    val seekable: Boolean

    /**
     * Читает до [length] байт в [buffer] начиная с [offset]. Возвращает число прочитанных
     * байт, 0 — в конце данных, отрицательное число — ошибка.
     */
    fun read(buffer: ByteArray, offset: Int, length: Int): Int

    /**
     * Переходит к позиции: [whence] — SEEK_SET (0), SEEK_CUR (1) или SEEK_END (2).
     * Возвращает новую позицию либо отрицательное число, если перемотка невозможна.
     */
    fun seek(offset: Long, whence: Int): Long

    companion object {
        const val SEEK_SET = 0
        const val SEEK_CUR = 1
        const val SEEK_END = 2
    }
}

/**
 * Открывает локальный источник по URI общего кода (file://, путь, content:// медиастора
 * или проводника). Сетевые источники подключаются стриминговыми клиентами.
 */
fun localMediaInput(uri: android.net.Uri): MediaInput =
    Uris.toFileOrNull(uri)?.let { FileMediaInput(it) }
        ?: throw IOException("Источник не поддерживается: $uri")

/** Локальный файл с прямым доступом. */
class FileMediaInput(private val file: File) : MediaInput {
    private val randomAccessFile = RandomAccessFile(file, "r")

    override val size: Long get() = randomAccessFile.length()
    override val seekable: Boolean get() = true

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        randomAccessFile.read(buffer, offset, length)

    override fun seek(offset: Long, whence: Int): Long {
        return try {
            when (whence) {
                MediaInput.SEEK_SET -> randomAccessFile.seek(offset)
                MediaInput.SEEK_CUR -> randomAccessFile.seek(randomAccessFile.filePointer + offset)
                MediaInput.SEEK_END -> randomAccessFile.seek(randomAccessFile.length() + offset)
                else -> return -1
            }
            randomAccessFile.filePointer
        } catch (e: IOException) {
            -1
        }
    }

    override fun close() {
        runCatching { randomAccessFile.close() }
    }
}

/** Данные целиком в памяти (короткие звуки приложения, результаты загрузки). */
class MemoryMediaInput(private val bytes: ByteArray) : MediaInput {
    private var position = 0

    override val size: Long get() = bytes.size.toLong()
    override val seekable: Boolean get() = true

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val available = bytes.size - position
        if (available <= 0) return 0
        val count = minOf(length, available)
        System.arraycopy(bytes, position, buffer, offset, count)
        position += count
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
