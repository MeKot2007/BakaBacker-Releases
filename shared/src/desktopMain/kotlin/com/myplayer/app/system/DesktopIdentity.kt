package com.myplayer.app.system

import android.content.Context
import kotlin.random.Random

/**
 * Как компьютер называется в сети: в списке сессий аккаунта и в комнатах онлайн-игр.
 * Единственные места, где сервер отличает Desktop от телефона; форматы запросов те же.
 */
internal object DesktopIdentity {
    private const val KEY_PLAYER_NAME = "online_player_name"

    /** Система и разрядность («Linux x64», «Windows ARM64») — как модель телефона на Android. */
    fun deviceName(
        osName: String = System.getProperty("os.name").orEmpty(),
        arch: String = System.getProperty("os.arch").orEmpty()
    ): String {
        val os = when {
            osName.startsWith("Windows", ignoreCase = true) -> "Windows"
            osName.startsWith("Linux", ignoreCase = true) -> "Linux"
            osName.startsWith("Mac", ignoreCase = true) -> "macOS"
            osName.isBlank() -> "Desktop"
            else -> osName
        }
        val machine = when (arch) {
            "amd64", "x86_64" -> "x64"
            "aarch64", "arm64" -> "ARM64"
            else -> arch
        }
        return if (machine.isBlank()) os else "$os $machine"
    }

    /**
     * Имя игрока онлайн-комнат, пока он не выбрал своё. У всех компьютеров на одной системе модель
     * одна, и двое таких игроков в комнате получили бы одинаковый ник — поэтому к слову «Игрок»
     * добавляется номер, который хранится в настройках и не меняется от запуска к запуску.
     */
    fun playerName(context: Context): String {
        val prefs = DesktopSettings.prefs(context)
        prefs.getString(KEY_PLAYER_NAME, null)?.let { return it }
        val name = "Игрок-" + Random.nextInt(0x10000).toString(16).uppercase().padStart(4, '0')
        prefs.edit().putString(KEY_PLAYER_NAME, name).apply()
        return name
    }
}
