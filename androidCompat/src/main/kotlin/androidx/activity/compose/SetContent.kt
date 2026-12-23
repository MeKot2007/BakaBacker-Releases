package androidx.activity.compose

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable

/**
 * androidx.activity.compose.setContent для Desktop: содержимое сохраняется в активити,
 * и ComponentHost показывает его в окне (см. com.myplayer.app.compat.ComponentHost).
 */
fun ComponentActivity.setContent(content: @Composable () -> Unit) {
    show(content)
}
