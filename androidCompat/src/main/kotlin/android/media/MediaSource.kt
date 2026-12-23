package android.media

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream

/**
 * Внутренний резолвер источника медиаданных (путь / дескриптор / Uri) в байты.
 * Общий для MediaPlayer, MediaMetadataRetriever и MediaExtractor.
 *
 * Поддерживаются локальные источники: файлы по пути, file://, android.resource://
 * (id и тип/имя), content:// (через ContentResolver → файлы/Desktop-ресурсы).
 * Сетевые источники (http/https) Desktop-совместимость не читает: полноценное
 * воспроизведение придёт вместе с десктопным аудиодвижком.
 */
internal class MediaSource(val hint: String?, private val reader: () -> ByteArray?) {

    /** Читает байты источника; null при недоступности (ошибка логируется). */
    fun readBytes(): ByteArray? = try {
        reader()
    } catch (t: Throwable) {
        Log.w(TAG, "Источник «${hint ?: "?"}» недоступен: $t")
        null
    }

    companion object {
        const val TAG = "MediaSource"

        fun fromPath(path: String?): MediaSource? {
            if (path.isNullOrEmpty()) return null
            val file = if (path.startsWith("file://")) {
                File(Uri.parse(path).path ?: path)
            } else File(path)
            if (!file.isFile) return null
            return MediaSource(file.name) { file.readBytes() }
        }

        /**
         * Как и на Android, вызывающий вправе закрыть дескриптор сразу после setDataSource,
         * поэтому содержимое читается здесь, а не при prepare().
         */
        fun fromFd(fd: FileDescriptor, offset: Long, length: Long): MediaSource {
            val bytes = runCatching {
                FileInputStream(fd).use { fis ->
                    runCatching { fis.channel.position(offset.coerceAtLeast(0)) }
                    val budget = if (length <= 0) Long.MAX_VALUE else length
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(65536)
                    while (out.size() < budget) {
                        val want = minOf(buf.size.toLong(), budget - out.size()).toInt()
                        val n = fis.read(buf, 0, want)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
            }.onFailure { Log.w(TAG, "Дескриптор источника недоступен: $it") }
                .getOrNull()
            return MediaSource(null) { bytes }
        }

        /** Содержимое читается сразу: дескриптор [afd] вызывающий закрывает следом. */
        fun fromAssetFd(afd: AssetFileDescriptor): MediaSource {
            val bytes = runCatching { afd.createInputStream()?.use { it.readBytes() } }
                .onFailure { Log.w(TAG, "Источник «${afd}» недоступен: $it") }
                .getOrNull()
            return MediaSource(null) { bytes }
        }

        fun fromUri(context: Context?, uri: Uri?): MediaSource? {
            if (uri == null) return null
            val scheme = uri.scheme
            when (scheme) {
                null, "", "file" -> return fromPath(uri.path ?: uri.toString())
                "android.resource" -> {
                    val ctx = context ?: return null
                    val segments = uri.pathSegments
                    // Форма «/<тип>/<имя>» (getIdentifier) или «/<id>»
                    val id: Int? = when {
                        segments.size >= 2 -> {
                            val byName = ctx.resources.getIdentifier(segments[1], segments[0], uri.authority ?: ctx.packageName)
                            byName.takeIf { it != 0 } ?: segments[1].toIntOrNull()
                        }
                        segments.size == 1 -> segments[0].toIntOrNull()
                        else -> null
                    }
                    if (id == null || id == 0) return null
                    val name = android.content.res.DesktopResources.entry(id)?.name ?: "res#$id"
                    return MediaSource(name) { ctx.resources.openRawResource(id).use { it.readBytes() } }
                }
                else -> {
                    val ctx = context ?: return null
                    val name = uri.lastPathSegment
                    return MediaSource(name) { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
                }
            }
        }
    }
}
