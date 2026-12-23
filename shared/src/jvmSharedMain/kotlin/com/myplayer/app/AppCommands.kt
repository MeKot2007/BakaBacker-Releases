package com.myplayer.app

import android.net.Uri
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Команда, пришедшая в приложение извне его экранов: из трея, от мультимедийных клавиш ОС.
 * Её выполняет корневой экран, где доступны ViewModel и навигация.
 */
sealed interface AppCommand {
    /** Открыть настройки будильника. */
    data object OpenAlarmSettings : AppCommand

    /** Открыть или закрыть поиск (Ctrl+F). */
    data object ToggleSearch : AppCommand

    /** Открыть или закрыть очередь (Q). */
    data object ToggleQueue : AppCommand

    /** Открыть или закрыть текст песни (L). */
    data object ToggleLyrics : AppCommand

    /** Сдвинуть позицию воспроизведения (клавиши ←/→). */
    data class SeekBy(val deltaMs: Long) : AppCommand

    /** Проиграть файлы, папки или сетевые адреса (перетаскивание, команда системы). */
    data class OpenUris(val uris: List<Uri>) : AppCommand

    /** Подставить .lrc к текущему треку (перетаскивание). */
    data class ImportLyrics(val uris: List<Uri>) : AppCommand

    /** Перечитать локальную музыку (после смены папок в настройках). */
    data object ReloadLibrary : AppCommand
}

/**
 * Переключатели панелей полного плеера (очередь, текст песни) для внешних команд — клавиш
 * Q и L. Полный плеер регистрирует их, пока открыт; если он закрыт, команды ничего не делают.
 */
internal object PlayerPanels {
    var toggleQueue: (() -> Unit)? = null
    var toggleLyrics: (() -> Unit)? = null
}

/**
 * Канал команд интерфейсу. Отправитель не ждёт: команда хранится до первого читающего экрана
 * (приложение могло стартовать скрытым в трей) и доставляется ровно один раз.
 */
object AppCommands {
    private val channel = Channel<AppCommand>(capacity = 16)

    val events: Flow<AppCommand> = channel.receiveAsFlow()

    /** Отправить команду; false — очередь переполнена (экран давно не отвечал). */
    fun send(command: AppCommand): Boolean = channel.trySend(command).isSuccess
}
