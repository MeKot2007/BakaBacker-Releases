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
    // null — потеря событий или изменение структуры дерева, нужен полный обход.
    private val onChange: (Set<Path>?) -> Unit,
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
    @Volatile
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
    val watching: Boolean get() = service != null && !closed && warnings == 0 &&
        roots.isNotEmpty() && synchronized(watched) { roots.all { it.toPath() in watched } }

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

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                    warnings++
                    return FileVisitResult.CONTINUE
                }
            })
        }.onFailure {
            warnings++
            Log.w(TAG, "Не удалось начать наблюдение за $root", it)
        }
    }

    private fun serve(service: WatchService) {
        val paths = LinkedHashSet<Path>()
        var rescan = false
        var firstEvent = 0L
        var lastEvent = 0L
        try {
            while (!closed) {
                val dirty = rescan || paths.isNotEmpty()
                val key = if (dirty) service.poll(100L, TimeUnit.MILLISECONDS) else service.take()
                if (closed) break
                val now = System.nanoTime()
                if (key != null) {
                    val directory = key.watchable() as? Path
                    for (event in key.pollEvents()) {
                        val relative = event.context() as? Path
                        if (event.kind() == OVERFLOW || relative == null || directory == null) {
                            rescan = true
                            for (root in roots) registerTree(root.toPath())
                            continue
                        }
                        val child = directory.resolve(relative)
                        val name = child.fileName.toString()
                        when {
                            name == ".nomedia" -> rescan = true
                            name.startsWith(".") -> continue
                            event.kind() == ENTRY_CREATE && Files.isDirectory(child, java.nio.file.LinkOption.NOFOLLOW_LINKS) -> {
                                registerTree(child)
                                rescan = true
                            }
                            event.kind() == ENTRY_DELETE && synchronized(watched) { child in watched } -> rescan = true
                            MusicLibrary.isAudioFile(name) -> if (!rescan) {
                                paths.add(child.toAbsolutePath().normalize())
                                if (paths.size >= 512) rescan = true
                            }
                            else -> continue
                        }
                        lastEvent = now
                    }
                    if (!key.reset()) {
                        synchronized(watched) { watched.remove(directory) }
                        rescan = true
                    }
                }
                if (!rescan && paths.isEmpty()) continue
                if (!dirty) {
                    firstEvent = now
                    lastEvent = now
                }
                // Непрерывная запись в папку не должна откладывать обновление бесконечно.
                if (now - lastEvent < debounceMs * 1_000_000L && now - firstEvent < 8_000_000_000L) continue
                runCatching { onChange(if (rescan) null else paths.toSet()) }
                    .onFailure { Log.w(TAG, "Библиотека не обновилась после изменения папок", it) }
                paths.clear()
                rescan = false
            }
        } catch (e: ClosedWatchServiceException) {
            // закрытие из другого потока
        } catch (e: Throwable) {
            warnings++
            Log.w(TAG, "Наблюдение за папками остановлено", e)
        }
    }

    override fun close() {
        closed = true
        service?.close()
        thread?.let { runCatching { it.join(2_000) } }
    }
}
