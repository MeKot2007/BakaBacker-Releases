package androidx.compose.ui.res

import android.content.res.DesktopResources
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext

/**
 * Аналог painterResource(@DrawableRes Int) из Compose Android для Desktop.
 *
 * VectorDrawable-ресурс превращается в ImageVector-художник (перекрашивается через tint),
 * растровый (png/webp/jpg) — в BitmapPainter; несуществующий id даёт Resources.NotFoundException.
 *
 * В Compose Desktop уже есть painterResource(String) для compose-ресурсов; эта перегрузка
 * отличается типом аргумента, поэтому общий код разрешает её без изменений.
 */
@Composable
fun painterResource(id: Int): androidx.compose.ui.graphics.painter.Painter {
    val context = LocalContext.current
    val entry = remember(id) { DesktopResources.entry(id) }
    if (entry == null || entry.type != "drawable") {
        throw Resources.NotFoundException("Drawable resource id #0x${Integer.toHexString(id)}")
    }
    if (entry.isXml) {
        val vector = remember(id) {
            DesktopResources.imageVector(id)
                ?: throw Resources.NotFoundException("Cannot parse vector drawable ${entry.name}")
        }
        return rememberVectorPainter(vector)
    }
    val image = remember(id) {
        DesktopResources.imageBitmap(id)
            ?: throw Resources.NotFoundException("Cannot decode drawable ${entry.name}")
    }
    return remember(id) { BitmapPainter(image) }
}
