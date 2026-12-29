package com.myplayer.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Единый набор векторных SVG-иконок реакций для чата (24×24, скруглённый duotone-стиль).
 * В сети и базе по-прежнему передаются стандартные Unicode-ключи эмодзи для полной
 * совместимости со старыми клиентами и историей сообщений.
 */
object MessengerReactionIcons {
    private val InkDark = Color(0xFF1E2433)
    private val Crimson = Color(0xFFF43F5E)
    private val CrimsonLight = Color(0xFFFDA4AF)
    private val Sky = Color(0xFF38BDF8)
    private val SkyDeep = Color(0xFF0284C7)
    private val Slate = Color(0xFF94A3B8)
    private val SlateDeep = Color(0xFF64748B)
    private val FlameOuter = Color(0xFFF97316)
    private val FlameInner = Color(0xFFFDE047)
    private val FaceGold = Color(0xFFFACC15)
    private val FaceHighlight = Color(0x55FFFFFF)
    private val AngryRed = Color(0xFFEF4444)
    private val AngryDark = Color(0xFF450A0A)
    private val Bone = Color(0xFFE2E8F0)
    private val BoneShadow = Color(0xFFCBD5E1)
    private val Amber = Color(0xFFF59E0B)
    private val Peach = Color(0xFFFBBF24)
    private val StarInner = Color(0xFFFEF08A)
    private val MikuTeal = Color(0xFF39C5BB)
    private val MikuTealLight = Color(0xFF5EEAD4)
    private val UtaPurple = Color(0xFFA855F7)
    private val UtaPurpleLight = Color(0xFFC084FC)
    private val UtaPurpleDeep = Color(0xFF7E22CE)

    val ALL_REACTIONS: List<String> = listOf(
        "❤️", "👍", "👎", "🔥",
        "😂", "😍", "😮", "😢",
        "😡", "💀", "🎉", "👏",
        "⭐", "🎵", "🎧", "⚡"
    )

    private val iconsByKey: Map<String, ImageVector> by lazy {
        mapOf(
            "❤️" to buildHeart(),
            "❤" to buildHeart(),
            "👍" to buildThumbUp(),
            "👎" to buildThumbDown(),
            "🔥" to buildFire(),
            "😂" to buildLaugh(),
            "😍" to buildHeartEyes(),
            "😮" to buildSurprised(),
            "😢" to buildSad(),
            "😡" to buildAngry(),
            "💀" to buildSkull(),
            "🎉" to buildParty(),
            "👏" to buildClap(),
            "⭐" to buildStar(),
            "🎵" to buildMusicNote(),
            "🎧" to buildHeadphones(),
            "⚡" to buildLightning()
        )
    }

    fun vectorFor(emoji: String): ImageVector? = iconsByKey[emoji]

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, true, true, cx + r, cy)
        arcTo(r, r, 0f, true, true, cx - r, cy)
        close()
    }

    private fun ImageVector.Builder.faceBase(baseColor: Color) {
        path(fill = SolidColor(baseColor)) {
            circle(12f, 12f, 9.5f)
        }
        path(
            stroke = SolidColor(FaceHighlight),
            strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(6.6f, 7.6f)
            quadTo(8.8f, 5.2f, 12.2f, 5.1f)
        }
    }

    // 1. ❤️ Сердце
    private fun buildHeart() = icon("reaction_heart") {
        path(fill = SolidColor(Crimson)) {
            moveTo(12f, 20.5f)
            curveTo(11.4f, 20.5f, 3.2f, 15.2f, 3.2f, 9.3f)
            curveTo(3.2f, 6.0f, 5.7f, 3.6f, 8.7f, 3.6f)
            curveTo(10.3f, 3.6f, 11.4f, 4.4f, 12f, 5.4f)
            curveTo(12.6f, 4.4f, 13.7f, 3.6f, 15.3f, 3.6f)
            curveTo(18.3f, 3.6f, 20.8f, 6.0f, 20.8f, 9.3f)
            curveTo(20.8f, 15.2f, 12.6f, 20.5f, 12f, 20.5f)
            close()
        }
        path(
            stroke = SolidColor(CrimsonLight),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(6.6f, 8.8f)
            curveTo(6.7f, 7.3f, 7.7f, 6.3f, 9.0f, 6.2f)
        }
    }

    // 2. 👍 Лайк
    private fun buildThumbUp() = icon("reaction_thumb_up") {
        path(fill = SolidColor(SkyDeep)) {
            moveTo(3.5f, 10.5f)
            lineTo(6.7f, 10.5f)
            curveTo(7.4f, 10.5f, 7.9f, 11.0f, 7.9f, 11.7f)
            lineTo(7.9f, 19.3f)
            curveTo(7.9f, 20.0f, 7.4f, 20.5f, 6.7f, 20.5f)
            lineTo(3.5f, 20.5f)
            curveTo(2.8f, 20.5f, 2.3f, 20.0f, 2.3f, 19.3f)
            lineTo(2.3f, 11.7f)
            curveTo(2.3f, 11.0f, 2.8f, 10.5f, 3.5f, 10.5f)
            close()
        }
        path(fill = SolidColor(Sky)) {
            moveTo(9.3f, 10.6f)
            lineTo(12.8f, 4.2f)
            curveTo(13.3f, 3.3f, 14.6f, 3.2f, 15.2f, 4.1f)
            curveTo(15.6f, 4.6f, 15.6f, 5.4f, 15.3f, 6.1f)
            lineTo(14.3f, 9.0f)
            lineTo(19.0f, 9.0f)
            curveTo(20.4f, 9.0f, 21.4f, 10.2f, 21.1f, 11.6f)
            lineTo(19.9f, 18.2f)
            curveTo(19.6f, 19.5f, 18.5f, 20.5f, 17.1f, 20.5f)
            lineTo(10.6f, 20.5f)
            curveTo(9.8f, 20.5f, 9.2f, 19.9f, 9.2f, 19.1f)
            lineTo(9.2f, 11.1f)
            curveTo(9.2f, 10.9f, 9.2f, 10.7f, 9.3f, 10.6f)
            close()
        }
    }

    // 3. 👎 Дизлайк (зеркальная пара к 👍)
    private fun buildThumbDown() = icon("reaction_thumb_down") {
        path(fill = SolidColor(SlateDeep)) {
            moveTo(17.3f, 3.5f)
            lineTo(20.5f, 3.5f)
            curveTo(21.2f, 3.5f, 21.7f, 4.0f, 21.7f, 4.7f)
            lineTo(21.7f, 12.3f)
            curveTo(21.7f, 13.0f, 21.2f, 13.5f, 20.5f, 13.5f)
            lineTo(17.3f, 13.5f)
            curveTo(16.6f, 13.5f, 16.1f, 13.0f, 16.1f, 12.3f)
            lineTo(16.1f, 4.7f)
            curveTo(16.1f, 4.0f, 16.6f, 3.5f, 17.3f, 3.5f)
            close()
        }
        path(fill = SolidColor(Slate)) {
            moveTo(14.7f, 13.4f)
            lineTo(11.2f, 19.8f)
            curveTo(10.7f, 20.7f, 9.4f, 20.8f, 8.8f, 19.9f)
            curveTo(8.4f, 19.4f, 8.4f, 18.6f, 8.7f, 17.9f)
            lineTo(9.7f, 15.0f)
            lineTo(5.0f, 15.0f)
            curveTo(3.6f, 15.0f, 2.6f, 13.8f, 2.9f, 12.4f)
            lineTo(4.1f, 5.8f)
            curveTo(4.4f, 4.5f, 5.5f, 3.5f, 6.9f, 3.5f)
            lineTo(13.4f, 3.5f)
            curveTo(14.2f, 3.5f, 14.8f, 4.1f, 14.8f, 4.9f)
            lineTo(14.8f, 12.9f)
            curveTo(14.8f, 13.1f, 14.8f, 13.3f, 14.7f, 13.4f)
            close()
        }
    }

    // 4. 🔥 Огонь
    private fun buildFire() = icon("reaction_fire") {
        path(fill = SolidColor(FlameOuter)) {
            moveTo(12.6f, 2.4f)
            curveTo(13.2f, 5.5f, 16.6f, 7.6f, 17.9f, 10.7f)
            curveTo(18.7f, 12.5f, 18.8f, 14.8f, 17.9f, 16.8f)
            curveTo(16.9f, 19.3f, 14.5f, 21.2f, 11.9f, 21.2f)
            curveTo(8.3f, 21.2f, 5.5f, 18.4f, 5.5f, 14.8f)
            curveTo(5.5f, 12.3f, 6.7f, 10.1f, 8.3f, 8.5f)
            curveTo(8.3f, 10.1f, 8.9f, 11.1f, 9.7f, 11.5f)
            curveTo(9.3f, 8.0f, 10.8f, 4.6f, 12.6f, 2.4f)
            close()
        }
        path(fill = SolidColor(FlameInner)) {
            moveTo(12.2f, 11.4f)
            curveTo(13.7f, 13.0f, 15.1f, 14.7f, 15.1f, 16.6f)
            curveTo(15.1f, 18.6f, 13.7f, 19.9f, 11.9f, 19.9f)
            curveTo(10.1f, 19.9f, 8.8f, 18.6f, 8.8f, 16.8f)
            curveTo(8.8f, 15.2f, 9.9f, 13.7f, 12.2f, 11.4f)
            close()
        }
    }

    // 5. 😂 Смех
    private fun buildLaugh() = icon("reaction_laugh") {
        faceBase(FaceGold)
        // Прищуренные весёлые глаза
        path(
            stroke = SolidColor(InkDark),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(6.8f, 10.4f)
            lineTo(8.6f, 9.1f)
            lineTo(10.2f, 10.4f)
            moveTo(13.8f, 10.4f)
            lineTo(15.4f, 9.1f)
            lineTo(17.2f, 10.4f)
        }
        // Открытая улыбка
        path(fill = SolidColor(InkDark)) {
            moveTo(7.4f, 13.2f)
            lineTo(16.6f, 13.2f)
            curveTo(16.5f, 16.3f, 14.5f, 18.2f, 12.0f, 18.2f)
            curveTo(9.5f, 18.2f, 7.5f, 16.3f, 7.4f, 13.2f)
            close()
        }
        path(fill = SolidColor(Crimson)) {
            moveTo(9.6f, 16.6f)
            curveTo(10.4f, 15.7f, 13.6f, 15.7f, 14.4f, 16.6f)
            curveTo(13.8f, 17.6f, 12.9f, 18.1f, 12.0f, 18.1f)
            curveTo(11.1f, 18.1f, 10.2f, 17.6f, 9.6f, 16.6f)
            close()
        }
        // Слёзки смеха
        path(fill = SolidColor(Sky)) {
            moveTo(5.6f, 11.6f)
            curveTo(4.0f, 12.2f, 2.8f, 13.7f, 3.4f, 14.8f)
            curveTo(4.0f, 15.8f, 5.5f, 15.4f, 6.2f, 14.0f)
            curveTo(6.6f, 13.2f, 6.3f, 12.1f, 5.6f, 11.6f)
            close()
            moveTo(18.4f, 11.6f)
            curveTo(20.0f, 12.2f, 21.2f, 13.7f, 20.6f, 14.8f)
            curveTo(20.0f, 15.8f, 18.5f, 15.4f, 17.8f, 14.0f)
            curveTo(17.4f, 13.2f, 17.7f, 12.1f, 18.4f, 11.6f)
            close()
        }
    }

    // 6. 😍 Влюблённые глаза-сердечки
    private fun buildHeartEyes() = icon("reaction_heart_eyes") {
        faceBase(FaceGold)
        path(fill = SolidColor(Crimson)) {
            // Левое сердечко
            moveTo(8.5f, 11.8f)
            curveTo(8.5f, 11.8f, 5.7f, 10.0f, 5.7f, 8.2f)
            curveTo(5.7f, 7.2f, 6.5f, 6.6f, 7.3f, 6.6f)
            curveTo(7.9f, 6.6f, 8.3f, 6.9f, 8.5f, 7.3f)
            curveTo(8.7f, 6.9f, 9.1f, 6.6f, 9.7f, 6.6f)
            curveTo(10.5f, 6.6f, 11.3f, 7.2f, 11.3f, 8.2f)
            curveTo(11.3f, 10.0f, 8.5f, 11.8f, 8.5f, 11.8f)
            close()
            // Правое сердечко
            moveTo(15.5f, 11.8f)
            curveTo(15.5f, 11.8f, 12.7f, 10.0f, 12.7f, 8.2f)
            curveTo(12.7f, 7.2f, 13.5f, 6.6f, 14.3f, 6.6f)
            curveTo(14.9f, 6.6f, 15.3f, 6.9f, 15.5f, 7.3f)
            curveTo(15.7f, 6.9f, 16.1f, 6.6f, 16.7f, 6.6f)
            curveTo(17.5f, 6.6f, 18.3f, 7.2f, 18.3f, 8.2f)
            curveTo(18.3f, 10.0f, 15.5f, 11.8f, 15.5f, 11.8f)
            close()
        }
        path(
            stroke = SolidColor(InkDark),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(8.3f, 14.6f)
            quadTo(12.0f, 18.0f, 15.7f, 14.6f)
        }
    }

    // 7. 😮 Удивление
    private fun buildSurprised() = icon("reaction_surprised") {
        faceBase(FaceGold)
        path(fill = SolidColor(InkDark)) {
            circle(8.8f, 9.7f, 1.35f)
            circle(15.2f, 9.7f, 1.35f)
        }
        path(
            stroke = SolidColor(InkDark),
            strokeLineWidth = 1.4f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(7.2f, 7.0f)
            quadTo(8.8f, 6.0f, 10.3f, 7.0f)
            moveTo(13.7f, 7.0f)
            quadTo(15.2f, 6.0f, 16.8f, 7.0f)
        }
        path(fill = SolidColor(InkDark)) {
            moveTo(12f, 12.8f)
            curveTo(13.7f, 12.8f, 14.8f, 14.1f, 14.8f, 15.7f)
            curveTo(14.8f, 17.3f, 13.7f, 18.5f, 12f, 18.5f)
            curveTo(10.3f, 18.5f, 9.2f, 17.3f, 9.2f, 15.7f)
            curveTo(9.2f, 14.1f, 10.3f, 12.8f, 12f, 12.8f)
            close()
        }
    }

    // 8. 😢 Грусть
    private fun buildSad() = icon("reaction_sad") {
        faceBase(FaceGold)
        path(fill = SolidColor(InkDark)) {
            circle(8.8f, 10.2f, 1.25f)
            circle(15.2f, 10.2f, 1.25f)
        }
        path(
            stroke = SolidColor(InkDark),
            strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(6.9f, 8.0f)
            lineTo(9.8f, 7.2f)
            moveTo(17.1f, 8.0f)
            lineTo(14.2f, 7.2f)
            moveTo(8.6f, 16.8f)
            quadTo(12.0f, 14.0f, 15.4f, 16.8f)
        }
        // Капля слезы
        path(fill = SolidColor(Sky)) {
            moveTo(16.9f, 12.2f)
            curveTo(17.9f, 13.9f, 18.7f, 15.1f, 18.7f, 16.0f)
            curveTo(18.7f, 17.1f, 17.9f, 17.9f, 16.9f, 17.9f)
            curveTo(15.9f, 17.9f, 15.1f, 17.1f, 15.1f, 16.0f)
            curveTo(15.1f, 15.1f, 15.9f, 13.9f, 16.9f, 12.2f)
            close()
        }
    }

    // 9. 😡 Злость
    private fun buildAngry() = icon("reaction_angry") {
        faceBase(AngryRed)
        path(fill = SolidColor(AngryDark)) {
            circle(8.9f, 11.4f, 1.25f)
            circle(15.1f, 11.4f, 1.25f)
        }
        path(
            stroke = SolidColor(AngryDark),
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(6.8f, 8.3f)
            lineTo(10.8f, 10.0f)
            moveTo(17.2f, 8.3f)
            lineTo(13.2f, 10.0f)
            moveTo(8.5f, 16.8f)
            quadTo(12.0f, 14.3f, 15.5f, 16.8f)
        }
    }

    // 10. 💀 Череп
    private fun buildSkull() = icon("reaction_skull") {
        path(fill = SolidColor(Bone)) {
            moveTo(12f, 3.0f)
            curveTo(7.1f, 3.0f, 3.8f, 6.4f, 3.8f, 10.8f)
            curveTo(3.8f, 13.5f, 5.1f, 15.7f, 7.1f, 16.9f)
            lineTo(7.1f, 19.3f)
            curveTo(7.1f, 20.2f, 7.8f, 20.8f, 8.7f, 20.8f)
            lineTo(15.3f, 20.8f)
            curveTo(16.2f, 20.8f, 16.9f, 20.2f, 16.9f, 19.3f)
            lineTo(16.9f, 16.9f)
            curveTo(18.9f, 15.7f, 20.2f, 13.5f, 20.2f, 10.8f)
            curveTo(20.2f, 6.4f, 16.9f, 3.0f, 12f, 3.0f)
            close()
        }
        path(fill = SolidColor(BoneShadow)) {
            moveTo(7.1f, 17.5f)
            lineTo(16.9f, 17.5f)
            lineTo(16.9f, 19.3f)
            curveTo(16.9f, 20.2f, 16.2f, 20.8f, 15.3f, 20.8f)
            lineTo(8.7f, 20.8f)
            curveTo(7.8f, 20.8f, 7.1f, 20.2f, 7.1f, 19.3f)
            close()
        }
        path(fill = SolidColor(InkDark)) {
            circle(8.7f, 11.4f, 2.0f)
            circle(15.3f, 11.4f, 2.0f)
            // Нос
            moveTo(12f, 13.6f)
            lineTo(13.2f, 15.6f)
            lineTo(10.8f, 15.6f)
            close()
        }
        path(
            stroke = SolidColor(InkDark),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(9.8f, 18.2f)
            lineTo(9.8f, 20.5f)
            moveTo(12.0f, 18.2f)
            lineTo(12.0f, 20.5f)
            moveTo(14.2f, 18.2f)
            lineTo(14.2f, 20.5f)
        }
    }

    // 11. 🎉 Праздник / Хлопушка
    private fun buildParty() = icon("reaction_party") {
        // Конус хлопушки
        path(fill = SolidColor(Amber)) {
            moveTo(3.4f, 20.6f)
            lineTo(7.8f, 8.8f)
            lineTo(15.2f, 16.2f)
            close()
        }
        path(
            stroke = SolidColor(FlameInner),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(6.6f, 13.6f)
            lineTo(10.4f, 17.4f)
        }
        // Конфетти и ленточки
        path(
            stroke = SolidColor(Crimson),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(12.4f, 9.6f)
            quadTo(14.6f, 6.2f, 18.2f, 6.4f)
        }
        path(
            stroke = SolidColor(Sky),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(14.6f, 12.2f)
            quadTo(17.8f, 10.6f, 20.4f, 12.4f)
        }
        path(fill = SolidColor(UtaPurple)) {
            circle(11.6f, 4.7f, 1.35f)
            circle(19.6f, 16.0f, 1.25f)
        }
        path(fill = SolidColor(Crimson)) {
            circle(19.8f, 3.9f, 1.15f)
        }
        path(fill = SolidColor(MikuTeal)) {
            circle(16.1f, 3.6f, 1.0f)
        }
    }

    // 12. 👏 Аплодисменты
    private fun buildClap() = icon("reaction_clap") {
        // Задняя ладонь
        path(fill = SolidColor(Amber)) {
            moveTo(11.6f, 6.0f)
            curveTo(12.3f, 5.2f, 13.5f, 5.2f, 14.2f, 6.0f)
            lineTo(19.4f, 11.4f)
            curveTo(21.1f, 13.2f, 21.0f, 16.1f, 19.2f, 17.9f)
            curveTo(17.4f, 19.7f, 14.5f, 19.6f, 12.7f, 17.8f)
            lineTo(8.8f, 13.8f)
            lineTo(11.6f, 6.0f)
            close()
        }
        // Передняя ладонь
        path(fill = SolidColor(Peach)) {
            moveTo(7.4f, 8.2f)
            curveTo(8.1f, 7.5f, 9.2f, 7.5f, 9.9f, 8.2f)
            lineTo(16.4f, 14.7f)
            curveTo(17.7f, 16.0f, 17.7f, 18.2f, 16.4f, 19.5f)
            curveTo(15.0f, 20.9f, 12.7f, 20.9f, 11.3f, 19.5f)
            lineTo(6.1f, 14.3f)
            curveTo(4.9f, 13.1f, 4.9f, 11.2f, 6.0f, 9.9f)
            lineTo(7.4f, 8.2f)
            close()
        }
        // Лучи хлопка
        path(
            stroke = SolidColor(FlameOuter),
            strokeLineWidth = 1.75f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(6.0f, 4.2f)
            lineTo(7.2f, 6.0f)
            moveTo(3.2f, 7.2f)
            lineTo(5.2f, 7.8f)
            moveTo(9.7f, 3.0f)
            lineTo(9.9f, 5.0f)
        }
    }

    // 13. ⭐ Звезда
    private fun buildStar() = icon("reaction_star") {
        path(fill = SolidColor(FaceGold)) {
            moveTo(12.0f, 2.8f)
            lineTo(14.8f, 8.5f)
            lineTo(21.1f, 9.4f)
            lineTo(16.5f, 13.8f)
            lineTo(17.6f, 20.1f)
            lineTo(12.0f, 17.1f)
            lineTo(6.4f, 20.1f)
            lineTo(7.5f, 13.8f)
            lineTo(2.9f, 9.4f)
            lineTo(9.2f, 8.5f)
            close()
        }
        path(fill = SolidColor(StarInner)) {
            moveTo(12.0f, 5.2f)
            lineTo(13.6f, 9.4f)
            lineTo(12.0f, 14.6f)
            lineTo(8.1f, 10.0f)
            lineTo(10.3f, 9.4f)
            close()
        }
    }

    // 14. 🎵 Музыкальная нота (фирменная бирюза Мику)
    private fun buildMusicNote() = icon("reaction_music") {
        path(fill = SolidColor(MikuTeal)) {
            moveTo(9.2f, 5.4f)
            lineTo(19.0f, 3.3f)
            curveTo(19.7f, 3.2f, 20.3f, 3.7f, 20.3f, 4.4f)
            lineTo(20.3f, 15.6f)
            curveTo(20.3f, 17.5f, 18.7f, 19.0f, 16.7f, 19.0f)
            curveTo(14.8f, 19.0f, 13.4f, 17.7f, 13.4f, 16.1f)
            curveTo(13.4f, 14.4f, 14.9f, 13.1f, 16.8f, 13.1f)
            curveTo(17.3f, 13.1f, 17.8f, 13.2f, 18.2f, 13.4f)
            lineTo(18.2f, 7.4f)
            lineTo(10.5f, 9.1f)
            lineTo(10.5f, 17.5f)
            curveTo(10.5f, 19.4f, 8.9f, 20.9f, 6.9f, 20.9f)
            curveTo(5.0f, 20.9f, 3.6f, 19.6f, 3.6f, 18.0f)
            curveTo(3.6f, 16.3f, 5.1f, 15.0f, 7.0f, 15.0f)
            curveTo(7.5f, 15.0f, 8.0f, 15.1f, 8.4f, 15.3f)
            lineTo(8.4f, 6.5f)
            curveTo(8.4f, 5.9f, 8.7f, 5.5f, 9.2f, 5.4f)
            close()
        }
        path(
            stroke = SolidColor(MikuTealLight),
            strokeLineWidth = 1.4f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(10.4f, 6.8f)
            lineTo(18.1f, 5.2f)
        }
    }

    // 15. 🎧 Наушники (фирменный фиолетовый Уты)
    private fun buildHeadphones() = icon("reaction_headphones") {
        path(
            stroke = SolidColor(UtaPurple),
            strokeLineWidth = 2.4f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(4.2f, 13.2f)
            curveTo(4.2f, 7.8f, 7.7f, 4.3f, 12.0f, 4.3f)
            curveTo(16.3f, 4.3f, 19.8f, 7.8f, 19.8f, 13.2f)
        }
        // Внешние чаши
        path(fill = SolidColor(UtaPurpleDeep)) {
            moveTo(4.2f, 12.4f)
            lineTo(6.2f, 12.4f)
            curveTo(7.4f, 12.4f, 8.3f, 13.3f, 8.3f, 14.5f)
            lineTo(8.3f, 18.0f)
            curveTo(8.3f, 19.2f, 7.4f, 20.1f, 6.2f, 20.1f)
            lineTo(4.8f, 20.1f)
            curveTo(3.4f, 20.1f, 2.6f, 19.1f, 2.6f, 17.7f)
            lineTo(2.6f, 14.2f)
            curveTo(2.6f, 13.2f, 3.3f, 12.4f, 4.2f, 12.4f)
            close()

            moveTo(17.8f, 12.4f)
            lineTo(19.8f, 12.4f)
            curveTo(20.7f, 12.4f, 21.4f, 13.2f, 21.4f, 14.2f)
            lineTo(21.4f, 17.7f)
            curveTo(21.4f, 19.1f, 20.6f, 20.1f, 19.2f, 20.1f)
            lineTo(17.8f, 20.1f)
            curveTo(16.6f, 20.1f, 15.7f, 19.2f, 15.7f, 18.0f)
            lineTo(15.7f, 14.5f)
            curveTo(15.7f, 13.3f, 16.6f, 12.4f, 17.8f, 12.4f)
            close()
        }
        // Мягкие амбушюры
        path(fill = SolidColor(UtaPurpleLight)) {
            moveTo(6.8f, 13.3f)
            lineTo(8.0f, 13.3f)
            curveTo(8.6f, 13.3f, 9.0f, 13.8f, 9.0f, 14.4f)
            lineTo(9.0f, 18.1f)
            curveTo(9.0f, 18.7f, 8.6f, 19.2f, 8.0f, 19.2f)
            lineTo(6.8f, 19.2f)
            close()

            moveTo(16.0f, 13.3f)
            lineTo(17.2f, 13.3f)
            lineTo(17.2f, 19.2f)
            lineTo(16.0f, 19.2f)
            curveTo(15.4f, 19.2f, 15.0f, 18.7f, 15.0f, 18.1f)
            lineTo(15.0f, 14.4f)
            curveTo(15.0f, 13.8f, 15.4f, 13.3f, 16.0f, 13.3f)
            close()
        }
    }

    // 16. ⚡ Молния
    private fun buildLightning() = icon("reaction_lightning") {
        path(fill = SolidColor(FaceGold), pathFillType = PathFillType.NonZero) {
            moveTo(13.6f, 2.3f)
            lineTo(5.5f, 13.0f)
            curveTo(5.1f, 13.5f, 5.5f, 14.3f, 6.2f, 14.3f)
            lineTo(11.3f, 14.3f)
            lineTo(9.9f, 20.9f)
            curveTo(9.7f, 21.7f, 10.7f, 22.1f, 11.2f, 21.5f)
            lineTo(18.7f, 11.1f)
            curveTo(19.1f, 10.6f, 18.7f, 9.8f, 18.0f, 9.8f)
            lineTo(13.0f, 9.8f)
            lineTo(14.8f, 3.1f)
            curveTo(15.0f, 2.4f, 14.1f, 1.8f, 13.6f, 2.3f)
            close()
        }
        path(
            stroke = SolidColor(Amber),
            strokeLineWidth = 1.2f,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(11.3f, 14.3f)
            lineTo(13.0f, 9.8f)
        }
    }
}

/**
 * Отображает иконку реакции в едином векторном SVG-стиле (с мягким фоллбэком на текст
 * для любых сторонних или устаревших эмодзи).
 */
@Composable
fun MessengerReactionIcon(
    emoji: String,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val vector = MessengerReactionIcons.vectorFor(emoji)
    if (vector != null) {
        Image(
            imageVector = vector,
            contentDescription = emoji,
            modifier = modifier.size(size)
        )
    } else {
        Text(
            text = emoji,
            fontSize = (size.value * 0.85f).sp,
            modifier = modifier
        )
    }
}
