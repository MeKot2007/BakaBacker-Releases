package com.myplayer.app

import android.util.Base64
import android.util.Log
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.streaming.DesktopBrowserAuth
import com.myplayer.app.streaming.HeadlessPageResolver
import com.myplayer.app.security.DesktopServiceKeys
import com.myplayer.app.security.DpapiProtector
import com.myplayer.app.security.FileKeyProtector
import com.myplayer.app.security.KeyProtector
import com.myplayer.app.security.SecretServiceProtector
import java.io.File
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject
import org.json.JSONParserConfiguration

/**
 * Платформенная часть стримингов для Desktop. Общий код клиентов (jvmSharedMain) вызывает:
 * шифрование секрета ключом ОС, cookie встроенного браузера и резолвер ссылки YouTube через
 * страницу сервиса.
 */

/** Хранилище ключей сервисов. Тесты подменяют его, чтобы не трогать связку ключей владельца машины. */
internal object DesktopSecretStorage {
    @Volatile
    var keys: DesktopServiceKeys? = null

    fun keys(): DesktopServiceKeys = keys ?: DesktopServiceKeys(
        File(AndroidCompatEnv.filesDir, "security"),
        ::desktopKeyProtectors
    ).also { keys = it }
}

/**
 * Порядок средств защиты ключа — от сильнейшего к резервному: Windows — DPAPI (ключ связан
 * с учётной записью), Linux — Secret Service (связка ключей пользователя), далее ключ-файл.
 * В проверках ([inTests]) остаётся только ключ-файл: тесты не выходят в связку ключей
 * и DPAPI владельца машины.
 */
internal fun desktopKeyProtectorSchemes(isWindows: Boolean, isLinux: Boolean, inTests: Boolean): List<String> = when {
    inTests -> listOf("file")
    isWindows -> listOf("dpapi", "file")
    isLinux -> listOf("secret-service", "file")
    else -> listOf("file")
}

/** Средства защиты ключа для этой ОС в порядке приоритета. */
internal fun desktopKeyProtectors(alias: String): List<KeyProtector> =
    desktopKeyProtectorSchemes(AndroidCompatEnv.isWindows, AndroidCompatEnv.isLinux, System.getProperty("baka.desktopTest") == "true")
        .map { scheme ->
            when (scheme) {
                "dpapi" -> DpapiProtector
                "secret-service" -> SecretServiceProtector(alias)
                else -> FileKeyProtector
            }
        }

/**
 * Шифрование секрета AES-256-GCM ключом сервиса; ключ закрыт DPAPI (Windows), Secret Service
 * (Linux) или лежит файлом с правами владельца. Формат совпадает с Android (Keystore).
 */
actual object ServiceSecretBox {

    actual fun seal(alias: String, plain: ByteArray): Pair<String, String>? {
        val key = DesktopSecretStorage.keys().keyFor(alias) ?: return null
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
            val cipherText = cipher.doFinal(plain)
            Base64.encodeToString(cipherText, Base64.NO_WRAP) to Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        }.onFailure { Log.w(TAG, "Секрет «$alias» не зашифрован", it) }.getOrNull()
    }

    actual fun unseal(alias: String, cipherText: String, iv: String): ByteArray? {
        val key = DesktopSecretStorage.keys().keyFor(alias) ?: return null
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP))
        }.getOrNull()
    }

    private const val TAG = "ServiceSecretBox"
}

/** Очищает изолированный профиль входа только для переданных доменов сервиса. */
actual fun clearDomainCookiesOnly(origins: List<String>) {
    DesktopBrowserAuth.clearProfilesForOrigins(origins)
}

actual fun readServiceCookies(url: String): String? = null

actual fun parseLenientJsonObject(text: String): JSONObject =
    JSONObject(text, JSONParserConfiguration().withOverwriteDuplicateKey(true))

/** Ссылку на аудио вычисляет страница YouTube в скрытом системном браузере (см. HeadlessPageResolver). */
actual fun resolveViaPageScriptBlocking(
    videoId: String,
    targetUrl: String,
    disableMse: Boolean,
    timeoutSec: Long
): YouTubeResolvedAudio? = HeadlessPageResolver.resolve(videoId, targetUrl, disableMse, timeoutSec)
