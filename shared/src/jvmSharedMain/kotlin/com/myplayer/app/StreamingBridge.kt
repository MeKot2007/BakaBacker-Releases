package com.myplayer.app

import androidx.compose.runtime.Composable
import org.json.JSONObject

/**
 * Стриминги для общего кода. Клиенты (`YandexMusicApi`/`YandexMusicManager`,
 * `SoundCloudApi`/`SoundCloudManager`, `YouTubeMusicApi`/`YouTubeMusicManager`, `SpotifyClient`)
 * лежат в `jvmSharedMain` и на Android, и на Desktop — это один и тот же код. От платформы
 * зависят только шифрование секрета, cookie встроенного браузера, резолвер ссылки YouTube
 * через страницу сервиса и диалоги входа.
 */

/**
 * Шифрование секрета ключом операционной системы: на Android ключ не покидает Android Keystore,
 * на Desktop лежит в хранилище секретов ОС (с резервным ключом-файлом). Формат на обеих
 * платформах один: AES-256-GCM, результат — шифртекст и вектор (12 байт) в Base64 без переносов.
 *
 * @param alias имя ключа сервиса (на Android — псевдоним в Keystore)
 * @return null, если ключ недоступен; тогда секрет хранится резервной открытой записью
 */
internal expect object ServiceSecretBox {
    fun seal(alias: String, plain: ByteArray): Pair<String, String>?

    fun unseal(alias: String, cipherText: String, iv: String): ByteArray?
}

/** Очищает cookie встроенного браузера только для доменов сервиса (другие сервисы не задеваются). */
internal expect fun clearDomainCookiesOnly(origins: List<String>)

/** Cookie встроенного браузера для адреса в виде заголовка Cookie; null — встроенного браузера нет. */
internal expect fun readServiceCookies(url: String): String?

/**
 * Разбирает JSON-объект с перезаписью дублирующихся ключей (поведение встроенного `org.json` Android):
 * ответы API стримингов (например, поиск Яндекс Музыки) содержат повторяющиеся ключи вроде `"albums"`,
 * на которых строгий `org.json` на JVM падает с `Duplicate key`.
 */
internal expect fun parseLenientJsonObject(text: String): JSONObject

/**
 * Резолвер ссылки на аудио YouTube через страницу самого сервиса с её плеерным скриптом:
 * на Android это скрытый WebView, на Desktop — скрытый системный браузер (Chromium) с теми же
 * шагами. Вызывается, когда клиенты InnerTube не дали подтверждённой ссылки.
 */
internal expect fun resolveViaPageScriptBlocking(
    videoId: String,
    targetUrl: String,
    disableMse: Boolean,
    timeoutSec: Long
): YouTubeResolvedAudio?

/**
 * Диалоги входа в сервисы. На Android это встроенный браузер (WebView) плюс ручной ввод
 * токена. На Desktop используется системный браузер.
 */
@Composable
expect fun YandexAuthDialog(
    isLoading: Boolean,
    errorText: String?,
    onTokenCaptured: (String) -> Unit,
    onDismiss: () -> Unit
)

@Composable
expect fun SoundCloudAuthDialog(
    isLoading: Boolean,
    errorText: String?,
    onTokenCaptured: (String) -> Unit,
    onDismiss: () -> Unit
)

@Composable
expect fun YouTubeMusicAuthDialog(
    isLoading: Boolean,
    errorText: String?,
    onCookiesCaptured: (String) -> Unit,
    onDismiss: () -> Unit
)

@Composable
internal expect fun PlatformSpotifyAuthDialog(
    state: SpotifyAccountState, onStartOAuth: (String) -> Unit, onDismiss: () -> Unit
)

/**
 * Диагностика YouTube Music («Не играет?»): отчёт о сети и клиентах зависит от платформы
 * (на Android — проверка WebView-клиентов), поэтому диалог подключает сама платформа.
 * Пока диалога нет, кнопки диагностики в интерфейсе скрыты.
 */
object YouTubeDiagnosticsDialogs {
    @Volatile
    var current: (@Composable (onDismiss: () -> Unit) -> Unit)? = null

    val isAvailable: Boolean get() = current != null
}
