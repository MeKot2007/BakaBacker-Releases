package com.myplayer.app.library

import android.util.Log
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.FileVisitOption
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_DELETE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.StandardWatchEventKinds.OVERFLOW
import java.nio.file.WatchService
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.TimeUnit

/**
 * Наблюдение за папками музыки (аналог автообновления MediaStore): регистрирует каждую
 * подпапку в [WatchService] и после всплеска событий, отстоявшего [debounceMs], вызывает [onChange].
 *
 * Java не следит за каталогами рекурсивно, поэтому новые подпапки регистрируются на лету.
 * Если файловая система не умеет наблюдение (сетевой диск, ограничение на число вотчей),
 * наблюдение просто не начинается — библиотеку обновит обычное обновление.
 */
internal class FolderWatcher(
    private val roots: List<File>,
    private val onChange: () -> Unit,
    private val debounceMs: Long = 1_500L
) : Closeable {
    private companion object {
        const val TAG = "FolderWatcher"
        const val MAX_DEPTH = 64
    }

    private val service: WatchService? = try {
        FileSystems.getDefault().newWatchService()
    } catch (e: Throwable) {
        Log.w(TAG, "Файловая система не поддерживает наблюдение за папками", e)
        null
    }

    private val watched = HashSet<Path>()
    private var warnings = 0

    @Volatile
    private var closed = false

    init {
        // папки регистрируются до первого опроса: иначе изменение, случившееся в первые
        // миллисекунды после запуска, пропускается
        for (root in roots) registerTree(root.toPath())
    }

    private val thread: Thread? = service?.let {
        Thread({ serve(it) }, "baka-library-watch").apply {
            isDaemon = true
            start()
        }
    }

    /** true — наблюдение идёт; false — файловая система его не поддержала. */
    val watching: Boolean get() = service != null

    /** Число папок, зарегистрированных к этому моменту (диагностика и тесты). */
    val watchedCount: Int get() = synchronized(watched) { watched.size }

    private fun register(directory: Path) {
        synchronized(watched) {
            if (directory in watched) return
            try {
                directory.register(service, ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY)
                watched.add(directory)
            } catch (e: Throwable) {
                // каталог мог исчезнуть или исчерпаться лимит вотчей
                if (warnings++ < 3) Log.w(TAG, "Папка не наблюдается: $directory", e)
            }
        }
    }

    private fun registerTree(root: Path) {
        runCatching {
            // символические ссылки не проходят: иначе одна папка попадает в библиотеку дважды
            Files.walkFileTree(root, emptySet<FileVisitOption>(), MAX_DEPTH, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    val name = dir.fileName?.toString()
                    if (name != null && name.startsWith(".")) return FileVisitResult.SKIP_SUBTREE
                    register(dir)
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult = FileVisitResult.CONTINUE
            })
        }.onFailure { Log.w(TAG, "Не удалось начать наблюдение за $root", it) }
    }

    private fun serve(service: WatchService) {
        var dirty = false
        var lastEventNanos = 0L
        try {
            while (!closed) {
                // после последнего события ждём паузу: копирование и сохранение файлов идут пачками
                val key = if (dirty) service.poll(100L, TimeUnit.MILLISECONDS) else service.poll(60L, TimeUnit.SECONDS)
                if (closed) break
                if (key == null) {
                    if (dirty && System.nanoTime() - lastEventNanos >= debounceMs * 1_000_000L) {
                        dirty = false
                        runCatching { onChange() }.onFailure { Log.w(TAG, "Библиотека не обновилась после изменения папок", it) }
                    }
                    continue
                }
                val directory = key.watchable() as? Path
                for (event in key.pollEvents()) {
                    when (val kind = event.kind()) {
                        OVERFLOW -> dirty = true
                        ENTRY_CREATE -> {
                            dirty = true
                            val child = directory?.resolve(event.context() as? Path ?: continue)
                            if (child != null && Files.isDirectory(child)) registerTree(child)
                        }
                        else -> if (kind == ENTRY_DELETE || kind == ENTRY_MODIFY) dirty = true
                    }
                }
                if (!key.reset() && key.watchable() is Path) synchronized(watched) { watched.remove(key.watchable()) }
                lastEventNanos = System.nanoTime()
            }
        } catch (e: ClosedWatchServiceException) {
            // закрытие из другого потока
        } catch (e: Throwable) {
            Log.w(TAG, "Наблюдение за папками остановлено", e)
        }
    }

    override fun close() {
        closed = true
        service?.close()
        thread?.let { runCatching { it.join(2_000) } }
    }
}
