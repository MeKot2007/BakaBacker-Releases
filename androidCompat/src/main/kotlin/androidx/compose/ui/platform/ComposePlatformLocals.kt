package androidx.compose.ui.platform

import android.content.Context
import android.view.View
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * CompositionLocal'ы Android, которых нет в Compose Desktop: общий код читает их так же,
 * как на Android. Значение по умолчанию — контекст приложения из AndroidCompatEnv.
 */
val LocalContext: ProvidableCompositionLocal<Context> = staticCompositionLocalOf { Context.getApplication() }

/** «View»-хост композиции: на Desktop настоящих виджетов нет, объект хранит только состояние. */
val LocalView: ProvidableCompositionLocal<View> = staticCompositionLocalOf { View(Context.getApplication()) }
