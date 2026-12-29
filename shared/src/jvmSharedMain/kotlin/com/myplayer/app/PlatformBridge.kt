package com.myplayer.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.Closeable
import java.io.File

/**
 * Платформенные операции, которые общий код не может выполнить сам.
 *
 * Android устанавливает реализацию в Application (MediaStore, Media3-сервис, виджеты),
 * Desktop — при запуске (сканер папок, десктопный аудиодвижок), unit-тесты — подменную.
 */
interface PlatformBridge {
    /** Контекст приложения. */
    fun appContext(): Context

    fun coverCachePolicy(): CoverCachePolicy = CoverCachePolicy(lowRam = false, memoryClassMb = 512)
    fun batteryPercent(): Int? = null

    /** Фоновый анализ может подождать, пока настольный плеер занят игрой. */
    suspend fun awaitAnalysisSlot() = Unit
    fun onArcadeChanged(open: Boolean) = Unit
    fun onPlayerVisible(visible: Boolean) = Unit

    /**
     * Подключает транспорт сервисного плеера (на Android — MediaController к PlaybackService).
     * [onConnected] вызывается в UI-потоке; null — подключиться не удалось.
     */
    fun connectPlaybackTransport(context: Context, onConnected: (PlayerTransport?) -> Unit): PlaybackConnection

    /** Внутрипроцессный плеер для игр и предпрослушивания (ритм-игра, проверка будильника). */
    fun createInProcessPlayer(context: Context): PlayerTransport

    /**
     * Пакет обновления для этой платформы среди файлов релиза (на Desktop — установщик под свою
     * систему и архитектуру); null — платформа обновляется иначе (Android ставит APK из релиза).
     */
    fun updatePackageFor(release: AppReleaseInfo): UpdatePackage? = null

    /** Сообщение, когда в релизе нет файла обновления для этой платформы. */
    fun missingUpdatePackageMessage(release: AppReleaseInfo): String =
        "В релизе v${release.versionName} пока не прикреплён APK-файл."

    /**
     * На Desktop правая кнопка мыши заменяет долгое нажатие: модификатор перехватывает её и вызывает
     * [onLongClick]. Android — без изменений.
     */
    fun rightClickModifier(onLongClick: (() -> Unit)?): Modifier = Modifier

    fun modifiedTrackClick(toggle: () -> Unit, extend: () -> Unit): Modifier = Modifier

    /**
     * Полоса прокрутки у правого края прокручиваемой области (Desktop). С [reserveSpace] полоса сама
     * занимает место за счёт содержимого; иначе место под неё уже оставлено отступом. Android — без полосы.
     */
    @Composable
    fun verticalScrollbar(state: ScrollableState, reserveSpace: Boolean): Modifier = Modifier

    /** Ширина полосы прокрутки; 0 — полосы нет (Android). */
    val scrollbarWidth: Dp get() = 0.dp

    @Composable
    fun profileBackupEntry() { BackupEntry() }

    @Composable
    fun libraryTitle(title: @Composable () -> Unit) { title() }

    @Composable
    fun playerControls(layout: ControlsLayout, gradient: Boolean, controls: @Composable () -> Unit) {
        controls()
    }

    /** Пункты меню настроек, которые есть только на платформе; Android их не добавляет. */
    @Composable
    fun extraSettings() {
    }

    /** Первый запуск настраивается самой платформой (Desktop); иначе показываются разрешения Android. */
    val hasSetupOnboarding: Boolean get() = false

    /** Шаг настройки при первом запуске: папки с музыкой, тема, устройство вывода, вход в аккаунт. */
    @Composable
    fun onboardingSetupStep() {
    }

    /** Запускает скачанный пакет обновления (Desktop; после сверки контрольной суммы). */
    fun launchUpdate(context: Context, file: File, pkg: UpdatePackage): UpdateLaunch = UpdateLaunch.FAILED

    /** Локальная медиатека (на Android — MediaStore, на Desktop — выбранные папки с музыкой). */
    fun queryLocalAudioTracks(context: Context): List<AudioTrack>

    /** Явный запрос пользователя обходит кэш наблюдаемых папок. */
    fun refreshLocalAudioTracks(context: Context): List<AudioTrack> = queryLocalAudioTracks(context)

    /**
     * Треки по адресам, пришедшим извне (перетаскивание, системная медиасессия): локальные файлы
     * и папки — с метаданными, сетевые адреса — по одному на адрес. Пусто — платформа не умеет.
     */
    fun externalTracks(context: Context, uris: List<Uri>): List<AudioTrack> = emptyList()

    /** Строка качества звука («FLAC • 24 bit • 96 kHz» и т.п.) либо null, если определить не удалось. */
    fun probeAudioQualityLabel(context: Context, track: AudioTrack): String?

    /** Изменилась тема/внешний вид: платформа обновляет то, что живёт вне Compose (виджет, окно). */
    fun onAppearanceChanged(context: Context, appearance: AppearanceSettings)

    /**
     * Оформление системных панелей (статус-бар, панель навигации): светлый текст на тёмном фоне
     * при [lightBars] = false, тёмный текст на светлом — при true.
     */
    fun setSystemBarsAppearance(context: Context, lightBars: Boolean)

    /** Intent открытия главного экрана приложения (уведомления, будильник, виджет). */
    fun mainActivityIntent(context: Context): Intent

    /**
     * Декодирует аудио в PCM, передавая порции в [sink] (синхронно, в вызывающем потоке).
     *
     * На Android — MediaExtractor + MediaCodec, на Desktop — движок приложения. [seekFraction] — доля
     * длительности (0..1), с которой начинать; [fallbackDurationMs] используется для прогресса, если
     * длительность источника неизвестна. Возвращает false, если открыть или декодировать не удалось.
     */
    fun decodeAudioToPcm(context: Context, uri: android.net.Uri, seekFraction: Float, fallbackDurationMs: Long, sink: PcmSink): Boolean

    /**
     * Имя устройства для списка сессий аккаунта (вход, регистрация): на Android — модель телефона,
     * на Desktop — система и разрядность. Это единственная метка платформы в запросах сервера;
     * сами запросы не меняются.
     */
    fun deviceName(): String = defaultDeviceName()

    /**
     * Имя игрока онлайн-комнат, пока он не выбрал своё. null — берётся модель устройства (Android);
     * на Desktop модель у всех одна, поэтому платформа подбирает различимое имя.
     */
    fun defaultPlayerName(): String? = null

    /** Название платформы для файлов и отчётов («android», «desktop»). */
    val platformName: String get() = "android"

    /** Платформа играет с клавиатуры: игры держат фокус и получают клавиши (Desktop). */
    val handlesGameKeys: Boolean get() = false

    /** Как клавиша называется в подсказках игр («D», «Пробел», «←»); null — платформа не знает кода. */
    fun keyLabel(keyCode: Long): String? = null
}

/** Имя устройства по данным Android (Build): модель, как её видит система. */
internal fun defaultDeviceName(): String {
    val brand = Build.MANUFACTURER.orEmpty().trim()
    val model = Build.MODEL.orEmpty().trim()
    val combined = if (model.startsWith(brand, ignoreCase = true)) model else "$brand $model"
    return combined.trim().take(34).ifEmpty { "Android" }
}

/** Кодировки PCM в [PcmChunk] — те же значения, что android.media.AudioFormat.ENCODING_*. */
object PcmEncodings {
    const val PCM_16BIT = 2
    const val PCM_FLOAT = 4
}

/**
 * Порция декодированного PCM: interleaved-фреймы в [bytes] ([offset]..[offset] + [length]),
 * little-endian: 16-битные целые ([PcmEncodings.PCM_16BIT]) либо float32 ([PcmEncodings.PCM_FLOAT]).
 */
class PcmChunk(
    /** Момент времени первого фрейма порции, мкс. */
    val presentationTimeUs: Long,
    /** Прогресс декодирования 0..1 либо -1, если длительность неизвестна. */
    val progress: Float,
    val sampleRate: Int,
    val channels: Int,
    val encoding: Int,
    val bytes: ByteArray,
    val offset: Int,
    val length: Int
)

/** Обработать данные синхронно. Массив bytes переиспользуется после возврата. false останавливает декодер. */
fun interface PcmSink {
    fun onChunk(chunk: PcmChunk): Boolean
}

/** Чтение little-endian семплов из [PcmChunk] (такую байтовую запись отдают декодеры обеих платформ). */
object PcmChunks {
    fun readShortLE(bytes: ByteArray, index: Int): Short =
        ((bytes[index].toInt() and 0xFF) or (bytes[index + 1].toInt() shl 8)).toShort()

    fun readFloatLE(bytes: ByteArray, index: Int): Float = java.lang.Float.intBitsToFloat(
        (bytes[index].toInt() and 0xFF) or
            ((bytes[index + 1].toInt() and 0xFF) shl 8) or
            ((bytes[index + 2].toInt() and 0xFF) shl 16) or
            (bytes[index + 3].toInt() shl 24)
    )
}

/** Глобальный мост; устанавливается до первого обращения общего кода к платформе. */
object AppPlatform {
    @Volatile
    var bridge: PlatformBridge? = null

    val current: PlatformBridge
        get() = bridge ?: error("PlatformBridge is not installed: set AppPlatform.bridge at app start")
}

/** Подключение к транспорту; закрывается вместе с владельцем. */
fun interface PlaybackConnection : Closeable
