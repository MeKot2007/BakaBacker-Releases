package androidx.activity

import android.app.Activity
import android.content.res.Resources

/**
 * androidx.activity.SystemBarStyle и enableEdgeToEdge: на Android управляют системными полосами.
 * На ПК системных полос нет — вызовы ничего не делают, но общий код компилируется без изменений.
 */
class SystemBarStyle private constructor(
    internal val lightScrim: Int,
    internal val darkScrim: Int,
    internal val detectDarkMode: (Resources) -> Boolean
) {
    companion object {
        fun dark(scrim: Int): SystemBarStyle = SystemBarStyle(scrim, scrim, { true })

        fun light(scrim: Int, darkScrim: Int): SystemBarStyle = SystemBarStyle(scrim, darkScrim, { false })

        fun auto(
            lightScrim: Int,
            darkScrim: Int,
            detectDarkMode: (Resources) -> Boolean = { resources ->
                (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
            }
        ): SystemBarStyle = SystemBarStyle(lightScrim, darkScrim, detectDarkMode)
    }
}

/** На ПК «от края до края» ничего не настраивается: окно и так занимает всю клиентскую область. */
fun ComponentActivity.enableEdgeToEdge(
    statusBarStyle: SystemBarStyle = SystemBarStyle.auto(DEFAULT_LIGHT_SCRIM, DEFAULT_DARK_SCRIM),
    navigationBarStyle: SystemBarStyle = SystemBarStyle.auto(DEFAULT_LIGHT_SCRIM, DEFAULT_DARK_SCRIM)
) {
    // системных полос на Desktop нет
}

private const val DEFAULT_LIGHT_SCRIM: Int = 0xE6FFFFFF.toInt()
private const val DEFAULT_DARK_SCRIM: Int = 0x801B1B1B.toInt()
