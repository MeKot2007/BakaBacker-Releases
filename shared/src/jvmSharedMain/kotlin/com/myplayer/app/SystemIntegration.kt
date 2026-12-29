package com.myplayer.app

import android.content.Context
import androidx.activity.ComponentActivity
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter

/**
 * Системные возможности, которые общий интерфейс получает от платформы: удаление файлов
 * с согласием системы, «Поделиться», видео-пасхалки, значок приложения, палитра обложки
 * и короткие звуки. Android реализует их системными API, Desktop — диалогами ОС и движком
 * приложения; для общего кода обе платформы выглядят одинаково.
 */

/** Удаление файлов треков. */
interface TrackDeleter {
    /** true — согласие спрашивает система (Android 11+), и удалять можно сразу после выбора. */
    val asksSystem: Boolean

    /** Удаляет файлы; при необходимости показывает системный запрос согласия. */
    fun delete(targets: List<AudioTrack>)
}

/**
 * Возвращает средство удаления файлов треков: id удалённых треков приходят в [onDeleted],
 * текст ошибки («Не удалось запросить удаление») — в [onFailed].
 */
@Composable
expect fun rememberTrackDeleter(onDeleted: (Set<Long>) -> Unit, onFailed: (message: String) -> Unit): TrackDeleter

/** Короткий 16-битный PCM-фрагмент, который проигрывается один раз. */
interface PcmClipOutput {
    /** Пишет фрагмент целиком (моно либо interleaved-стерео). */
    fun write(pcm: ShortArray)
    fun play()
    fun stop()
    fun release()
}

/**
 * Выход для короткого звука-эффекта ёмкостью [samples] сэмплов (fragment пишется один раз).
 * null — устройство вывода недоступно.
 */
expect fun pcmClipOutput(sampleRate: Int, channels: Int, samples: Int): PcmClipOutput?

/** Оформление пасхалки «фейковое выключение» — как экран завершения работы системы. */
class FakeShutdownStyle(
    /** true — после экрана приложение закрывается; false — плеер возвращается по таймеру или Esc. */
    val closesApplication: Boolean,
    /** Цвет экрана завершения работы. */
    val background: Color,
    /** Надпись системы на этом экране. */
    val caption: String
)

/**
 * Android закрывает приложение чёрным экраном «Выключение...»; Desktop показывает экран своей
 * системы и возвращает в плеер.
 */
expect fun fakeShutdownStyle(): FakeShutdownStyle

/** Ресурс видео-скримера; 0 — на платформе видео не воспроизводится, пасхалка идёт запасным режимом. */
expect fun screamerVideoResource(): Int

/** Проигрывает видео-ресурс на всё отведённое место; [onFinished] — по окончании или при ошибке. */
@Composable
expect fun VideoResourcePlayer(rawResId: Int, onFinished: () -> Unit, modifier: Modifier)

/** Громкость медиа в системе: пасхалка «скример» выкручивает её на максимум и возвращает. */
interface SystemMediaVolume {
    /** Текущая громкость либо -1, если она недоступна. */
    fun current(): Int
    fun max(): Int
    fun set(volume: Int)
}

/** null — платформа не даёт менять громкость: на Desktop тракт управляет движок приложения. */
expect fun systemMediaVolume(context: Context): SystemMediaVolume?

/** Элементы поверх экрана, которых нет на других платформах: на Desktop — индикатор громкости. */
@Composable
expect fun PlatformOverlays()

/**
 * Приёмник перетаскивания на весь экран: на Desktop вызывает [onDrop] с адресами файлов,
 * на Android ничего не делает.
 */
expect fun Modifier.desktopDropTarget(onDrop: (List<Uri>) -> Unit): Modifier

/** Закрывает приложение: пасхалки «скример» и «выключение» заканчиваются выходом. */
expect suspend fun closeApplication(context: Context)

/**
 * Переключатель устройств вывода звука (Bluetooth, ЦАП, динамики). Если системного переключателя
 * нет, открывается [openDriverDialog] — диалог Hi-Fi драйвера приложения.
 */
expect fun openSystemAudioOutputSwitcher(context: Context, openDriverDialog: () -> Unit)

/** Отдаёт текст и файлы другим приложениям: Android — системный диалог «Поделиться». */
expect fun shareContent(context: Context, title: String, text: String, files: List<Uri>)

/** Средний цвет обложки (ARGB) для фона плеера; null — обложка не читается. */
expect suspend fun extractAmbientColor(context: Context, albumArtUri: Uri): Int?

/** Ресурс значка по ключу платформы. */
expect fun launcherIconResource(iconKey: String): Int

/**
 * Параметры окна Activity на Desktop: [width] и [height] в точках (0 — стандартные),
 * [iconResource] — ресурс значка окна. На Android вызов ничего не делает.
 */
expect fun ComponentActivity.setDesktopWindow(width: Int, height: Int, iconResource: Int)

/**
 * Desktop: окно активити открывается на весь экран поверх остальных окон и забирает фокус —
 * экран звонящего будильника. На Android окно будильника настраивают системные флаги окна.
 */
expect fun ComponentActivity.setDesktopAlarmWindow()

/**
 * Настройки будильника, зависящие от платформы, в диалоге будильника: на Desktop это автозапуск,
 * трей и срабатывание по расписанию. Возвращает true, если они заняли место карточки
 * разрешений Android (на Android — всегда false).
 */
@Composable
expect fun AlarmSystemSettings(context: Context): Boolean

/** Ключ значка приложения в лаунчере или меню «Пуск» (имя элемента перечисления значков). */
expect fun currentLauncherIcon(context: Context): String

/** Применяет значок; false — он уже применён либо платформа не позволяет менять значок. */
expect fun applyLauncherIcon(context: Context, iconKey: String): Boolean

/** Значок для предпросмотра; null — ресурс не читается. */
@Composable
expect fun rememberLauncherIconPainter(mipmapRes: Int): Painter?
