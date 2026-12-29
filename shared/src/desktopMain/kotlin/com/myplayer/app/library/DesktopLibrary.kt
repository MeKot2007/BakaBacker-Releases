package com.myplayer.app.library

import android.content.Context
import com.myplayer.app.AppCommand
import com.myplayer.app.AppCommands
import com.myplayer.app.compat.AndroidCompatEnv

/**
 * Библиотека Desktop — одна на приложение.
 *
 * Общий код читает медиатеку через MediaStore, поэтому после создания сюда подключаются
 * источники строк и обложек; наблюдение за папками запускается вместе с библиотекой.
 */
internal object DesktopLibrary {
    @Volatile
    private var instance: MusicLibrary? = null

    val library: MusicLibrary
        get() = instance ?: error("Библиотека не инициализирована: вызовите ensureInitialized при запуске")

    @Synchronized
    fun ensureInitialized(context: Context): MusicLibrary {
        instance?.let { return it }
        val created = MusicLibrary(context, onFilesChanged = { AppCommands.send(AppCommand.ReloadLibrary) })
        AndroidCompatEnv.mediaAudioLibrary = { created.mediaRows() }
        AndroidCompatEnv.mediaAlbumArt = { albumId -> created.albumArt(albumId) }
        created.startWatching()
        instance = created
        return created
    }
}
