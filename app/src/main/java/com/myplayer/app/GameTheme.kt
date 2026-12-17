package com.myplayer.app

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class GameTheme(
    val title: String,
    val shortTitle: String,
    val description: String
) {
    NEON("Неоновая", "Неон", "Тёмный кибер-фон и светящиеся неоновые фигуры"),
    SIMPLE("Простая", "Простой", "Чистый плоский минимализм без лишних эффектов"),
    CLASSIC("Классическая", "Классика", "Ретро-палитра и классический объём фигур")
}

enum class BlockRenderStyle {
    NEON_GLOW,
    FLAT_SIMPLE,
    CLASSIC_BEVEL
}

data class TetrisThemePalette(
    val screenBg: Color,
    val cardBg: Color,
    val wellBg: Color,
    val gridLine: Color,
    val wellBorder: Color,
    val accent: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val controlBg: Color,
    val previewBg: Color,
    val renderStyle: BlockRenderStyle,
    val pieceColors: List<Color>
) {
    fun colorForId(id: Int): Color = pieceColors.getOrElse(id - 1) { Color.Transparent }
}

data class MinesweeperThemePalette(
    val screenBg: Color,
    val cardBg: Color,
    val boardBg: Color,
    val boardBorder: Color,
    val closedCellBg: Color,
    val openCellBg: Color,
    val closedBorder: Color,
    val openBorder: Color,
    val accent: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val flagColor: Color,
    val mineColor: Color,
    val isClassicBevel: Boolean,
    val isNeonGlow: Boolean,
    val numberColors: List<Color>
) {
    fun colorForNumber(count: Int): Color = numberColors.getOrElse(count - 1) { numberColors.last() }
}

data class CheckersThemePalette(
    val screenBg: Color,
    val cardBg: Color,
    val frameBg: Color,
    val frameBorder: Color,
    val lightSquare: Color,
    val darkSquare: Color,
    val whitePieceFill: Color,
    val whitePieceRing: Color,
    val blackPieceFill: Color,
    val blackPieceRing: Color,
    val crownWhite: Color,
    val crownBlack: Color,
    val selectionRing: Color,
    val validMoveDot: Color,
    val lastMoveTint: Color,
    val captureHintRing: Color,
    val accent: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val isNeon: Boolean,
    val isClassicWood: Boolean
)

data class SekaiThemePalette(
    val highwayBg: Color,
    val railColor: Color,
    val dividerColor: Color,
    val beatLineColor: Color,
    val keyColor: Color,
    val tapColor: Color,
    val doubleColor: Color,
    val holdColor: Color,
    val receptorBg: Color,
    val receptorBorder: Color,
    val accent: Color,
    val isNeon: Boolean,
    val isFlatSimple: Boolean
)

data class ChessThemePalette(
    val screenBg: Color,
    val cardBg: Color,
    val frameBg: Color,
    val frameBorder: Color,
    val lightSquare: Color,
    val darkSquare: Color,
    val whiteFill: Color,
    val whiteStroke: Color,
    val blackFill: Color,
    val blackStroke: Color,
    val selectionRing: Color,
    val validMoveDot: Color,
    val captureRing: Color,
    val lastMoveTint: Color,
    val checkGlow: Color,
    val coordColor: Color,
    val accent: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val isNeon: Boolean,
    val isClassicWood: Boolean
)

data class BattleshipThemePalette(
    val screenBg: Color,
    val cardBg: Color,
    val frameBg: Color,
    val frameBorder: Color,
    val cellBg: Color,
    val gridLine: Color,
    val coordColor: Color,
    val myShipFill: Color,
    val myShipStroke: Color,
    val enemyShipFill: Color,
    val enemyShipStroke: Color,
    val hitColor: Color,
    val sunkFill: Color,
    val missColor: Color,
    val lastShotTint: Color,
    val accent: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val isNeon: Boolean,
    val isClassicPaper: Boolean
)

private fun resolveSecondaryAccent(secondaryTheme: AppTheme, onDarkSurface: Boolean): Color {
    return when {
        onDarkSurface && secondaryTheme.isLight ->
            appThemeColorScheme(secondaryTheme, amoledBlack = true).primary
        !onDarkSurface && secondaryTheme == AppTheme.DARK ->
            appThemeColorScheme(AppTheme.DARK, amoledBlack = false).onPrimary
        else ->
            appThemeColorScheme(secondaryTheme, amoledBlack = false).primary
    }
}

private fun contrastingOn(bg: Color): Color = if (bg.luminance() > 0.52f) Color.Black else Color.White

private fun invertColor(color: Color): Color = Color(
    red = (1f - color.red).coerceIn(0f, 1f),
    green = (1f - color.green).coerceIn(0f, 1f),
    blue = (1f - color.blue).coerceIn(0f, 1f),
    alpha = color.alpha
)

fun GameTheme.tetrisPalette(
    primaryTheme: AppTheme = AppTheme.MIKU,
    amoledBlack: Boolean = false
): TetrisThemePalette = when (this) {
    GameTheme.NEON -> {
        val pScheme = appThemeColorScheme(primaryTheme, amoledBlack = amoledBlack || primaryTheme.isLight)
        val pAccent = pScheme.primary
        TetrisThemePalette(
            screenBg = if (amoledBlack) Color.Black else lerp(pScheme.background, Color.Black, 0.25f),
            cardBg = pScheme.surface,
            wellBg = lerp(pScheme.background, Color.Black, 0.35f),
            gridLine = lerp(pScheme.surfaceVariant, pAccent, 0.16f),
            wellBorder = pAccent,
            accent = pAccent,
            onAccent = pScheme.onPrimary,
            textPrimary = pScheme.onBackground,
            textMuted = pScheme.onSurfaceVariant,
            controlBg = pScheme.surfaceVariant,
            previewBg = lerp(pScheme.background, Color.Black, 0.22f),
            renderStyle = BlockRenderStyle.NEON_GLOW,
            pieceColors = listOf(
                Color(0xFF00F5FF), // I
                Color(0xFFFFE600), // O
                Color(0xFFD946EF), // T
                Color(0xFF39FF14), // S
                Color(0xFFFF2A6D), // Z
                Color(0xFF3B82F6), // J
                Color(0xFFFF7A00)  // L
            )
        )
    }

    GameTheme.SIMPLE -> {
        val pScheme = appThemeColorScheme(primaryTheme, amoledBlack = amoledBlack)
        val pAccent = pScheme.primary
        TetrisThemePalette(
            screenBg = pScheme.background,
            cardBg = pScheme.surface,
            wellBg = lerp(pScheme.background, pScheme.surfaceVariant, 0.35f),
            gridLine = pScheme.surfaceVariant.copy(alpha = 0.72f),
            wellBorder = pAccent.copy(alpha = 0.45f),
            accent = pAccent,
            onAccent = pScheme.onPrimary,
            textPrimary = pScheme.onBackground,
            textMuted = pScheme.onSurfaceVariant,
            controlBg = pScheme.surfaceVariant,
            previewBg = pScheme.background,
            renderStyle = BlockRenderStyle.FLAT_SIMPLE,
            pieceColors = listOf(
                Color(0xFF4CC9C0), // I
                Color(0xFFE9C46A), // O
                Color(0xFFA78BFA), // T
                Color(0xFF6EE7B7), // S
                Color(0xFFF87171), // Z
                Color(0xFF60A5FA), // J
                Color(0xFFFB923C)  // L
            )
        )
    }

    GameTheme.CLASSIC -> TetrisThemePalette(
        screenBg = Color(0xFF0D1116),
        cardBg = Color(0xFF18202A),
        wellBg = Color(0xFF11161A),
        gridLine = Color(0xFF222B33),
        wellBorder = Color(0xFF7A8599),
        accent = Color(0xFFFFD700),
        onAccent = Color.Black,
        textPrimary = Color(0xFFF5F7FA),
        textMuted = Color(0xFF9AA5B4),
        controlBg = Color(0xFF212B38),
        previewBg = Color(0xFF11161A),
        renderStyle = BlockRenderStyle.CLASSIC_BEVEL,
        pieceColors = listOf(
            Color(0xFF00CED1), // I
            Color(0xFFFFD700), // O
            Color(0xFF9B30FF), // T
            Color(0xFF32CD32), // S
            Color(0xFFE52B2B), // Z
            Color(0xFF1E56E0), // J
            Color(0xFFFF8C00)  // L
        )
    )
}

fun GameTheme.minesweeperPalette(
    primaryTheme: AppTheme = AppTheme.MIKU,
    amoledBlack: Boolean = false
): MinesweeperThemePalette = when (this) {
    GameTheme.NEON -> {
        val pScheme = appThemeColorScheme(primaryTheme, amoledBlack = amoledBlack || primaryTheme.isLight)
        val pAccent = pScheme.primary
        MinesweeperThemePalette(
            screenBg = if (amoledBlack) Color.Black else lerp(pScheme.background, Color.Black, 0.25f),
            cardBg = pScheme.surface,
            boardBg = lerp(pScheme.background, Color.Black, 0.35f),
            boardBorder = pAccent.copy(alpha = 0.72f),
            closedCellBg = lerp(pScheme.surfaceVariant, pAccent, 0.14f),
            openCellBg = lerp(pScheme.background, Color.Black, 0.28f),
            closedBorder = pAccent.copy(alpha = 0.36f),
            openBorder = pScheme.surfaceVariant,
            accent = pAccent,
            onAccent = pScheme.onPrimary,
            textPrimary = pScheme.onBackground,
            textMuted = pScheme.onSurfaceVariant,
            flagColor = Color(0xFFFF2A6D),
            mineColor = lerp(pAccent, Color.White, 0.72f),
            isClassicBevel = false,
            isNeonGlow = true,
            numberColors = listOf(
                Color(0xFF00E5FF),
                Color(0xFF39FF14),
                Color(0xFFFF2A6D),
                Color(0xFFD946EF),
                Color(0xFFFF8C00),
                Color(0xFF22D3EE),
                Color(0xFFFACC15),
                Color(0xFFFFFFFF)
            )
        )
    }

    GameTheme.SIMPLE -> {
        val pScheme = appThemeColorScheme(primaryTheme, amoledBlack = amoledBlack)
        val pAccent = pScheme.primary
        val isDark = !primaryTheme.isLight || amoledBlack
        val baseNumbers = listOf(
            Color(0xFF60A5FA),
            Color(0xFF6EE7B7),
            Color(0xFFF87171),
            Color(0xFFA78BFA),
            Color(0xFFFB923C),
            Color(0xFF4CC9C0),
            Color(0xFFD1D5DB),
            Color(0xFFE9C46A)
        )
        MinesweeperThemePalette(
            screenBg = pScheme.background,
            cardBg = pScheme.surface,
            boardBg = lerp(pScheme.background, pScheme.surfaceVariant, 0.38f),
            boardBorder = pAccent.copy(alpha = 0.38f),
            closedCellBg = pScheme.surfaceVariant,
            openCellBg = pScheme.background,
            closedBorder = lerp(pScheme.surfaceVariant, pScheme.onBackground, 0.16f),
            openBorder = pScheme.surfaceVariant.copy(alpha = 0.65f),
            accent = pAccent,
            onAccent = pScheme.onPrimary,
            textPrimary = pScheme.onBackground,
            textMuted = pScheme.onSurfaceVariant,
            flagColor = Color(0xFFF87171),
            mineColor = pScheme.onBackground,
            isClassicBevel = false,
            isNeonGlow = false,
            numberColors = if (isDark) baseNumbers else baseNumbers.map { lerp(it, Color.Black, 0.35f) }
        )
    }

    GameTheme.CLASSIC -> MinesweeperThemePalette(
        screenBg = Color(0xFF1D2228),
        cardBg = Color(0xFF272D35),
        boardBg = Color(0xFFA6A6A6),
        boardBorder = Color(0xFF7B7B7B),
        closedCellBg = Color(0xFFC0C0C0),
        openCellBg = Color(0xFFBDBDBD),
        closedBorder = Color(0xFF7B7B7B),
        openBorder = Color(0xFF808080),
        accent = Color(0xFF56B4FF),
        onAccent = Color.Black,
        textPrimary = Color(0xFFF5F5F5),
        textMuted = Color(0xFFB0B8C2),
        flagColor = Color(0xFFE01B24),
        mineColor = Color(0xFF141414),
        isClassicBevel = true,
        isNeonGlow = false,
        numberColors = listOf(
            Color(0xFF0000FF),
            Color(0xFF008000),
            Color(0xFFFF0000),
            Color(0xFF000080),
            Color(0xFF800000),
            Color(0xFF008080),
            Color(0xFF000000),
            Color(0xFF555555)
        )
    )
}

fun GameTheme.checkersPalette(
    primaryTheme: AppTheme = AppTheme.MIKU,
    amoledBlack: Boolean = false,
    secondaryTheme: AppTheme = AppTheme.TETO
): CheckersThemePalette = when (this) {
    GameTheme.NEON -> {
        val pScheme = appThemeColorScheme(primaryTheme, amoledBlack = amoledBlack || primaryTheme.isLight)
        val pAccent = pScheme.primary
        val sameAsPrimary = secondaryTheme == primaryTheme
        val sAccent = if (sameAsPrimary) invertColor(pAccent) else resolveSecondaryAccent(secondaryTheme, onDarkSurface = true)
        val oppFill = if (sameAsPrimary && sAccent.luminance() < 0.14f) sAccent else lerp(Color.Black, sAccent, 0.30f)
        val oppRing = if (sameAsPrimary && sAccent.luminance() < 0.14f) lerp(sAccent, Color.White, 0.45f) else lerp(sAccent, Color.White, 0.18f)
        CheckersThemePalette(
            screenBg = if (amoledBlack) Color.Black else lerp(pScheme.background, Color.Black, 0.25f),
            cardBg = pScheme.surface,
            frameBg = lerp(pScheme.background, Color.Black, 0.35f),
            frameBorder = pAccent.copy(alpha = 0.72f),
            lightSquare = lerp(pScheme.surfaceVariant, pAccent, 0.14f),
            darkSquare = lerp(pScheme.background, Color.Black, 0.25f),
            whitePieceFill = lerp(Color.Black, pAccent, 0.30f),
            whitePieceRing = lerp(pAccent, Color.White, 0.18f),
            blackPieceFill = oppFill,
            blackPieceRing = oppRing,
            crownWhite = Color(0xFFFFE600),
            crownBlack = Color(0xFFFFE600),
            selectionRing = lerp(pAccent, Color.White, 0.55f),
            validMoveDot = pAccent,
            lastMoveTint = pAccent.copy(alpha = 0.18f),
            captureHintRing = sAccent,
            accent = pAccent,
            onAccent = pScheme.onPrimary,
            textPrimary = pScheme.onBackground,
            textMuted = pScheme.onSurfaceVariant,
            isNeon = true,
            isClassicWood = false
        )
    }

    GameTheme.SIMPLE -> {
        val pScheme = appThemeColorScheme(primaryTheme, amoledBlack = amoledBlack)
        val pAccent = pScheme.primary
        val isDark = !primaryTheme.isLight || amoledBlack
        val sameAsPrimary = secondaryTheme == primaryTheme
        val sAccent = if (sameAsPrimary) invertColor(pAccent) else resolveSecondaryAccent(secondaryTheme, onDarkSurface = isDark)
        val opponentFill = sAccent
        val opponentRing = lerp(sAccent, contrastingOn(sAccent), 0.32f)
        CheckersThemePalette(
            screenBg = pScheme.background,
            cardBg = pScheme.surface,
            frameBg = pScheme.surfaceVariant,
            frameBorder = pAccent.copy(alpha = 0.38f),
            lightSquare = if (isDark) lerp(pScheme.surfaceVariant, pScheme.onBackground, 0.20f) else pScheme.surface,
            darkSquare = if (isDark) lerp(pScheme.background, pAccent, 0.09f) else lerp(pScheme.surfaceVariant, pAccent, 0.22f),
            whitePieceFill = pAccent,
            whitePieceRing = lerp(pAccent, pScheme.onPrimary, 0.34f),
            blackPieceFill = opponentFill,
            blackPieceRing = opponentRing,
            crownWhite = pScheme.onPrimary,
            crownBlack = contrastingOn(opponentFill),
            selectionRing = pAccent,
            validMoveDot = pAccent,
            lastMoveTint = pAccent.copy(alpha = 0.24f),
            captureHintRing = sAccent,
            accent = pAccent,
            onAccent = pScheme.onPrimary,
            textPrimary = pScheme.onBackground,
            textMuted = pScheme.onSurfaceVariant,
            isNeon = false,
            isClassicWood = false
        )
    }

    GameTheme.CLASSIC -> CheckersThemePalette(
        screenBg = Color(0xFF16110D),
        cardBg = Color(0xFF241B14),
        frameBg = Color(0xFF5C3A1E),
        frameBorder = Color(0xFF3E2410),
        lightSquare = Color(0xFFF0D9B5),
        darkSquare = Color(0xFF8B5A2B),
        whitePieceFill = Color(0xFFFAF3E0),
        whitePieceRing = Color(0xFFC8B28C),
        blackPieceFill = Color(0xFF261C18),
        blackPieceRing = Color(0xFF5A4338),
        crownWhite = Color(0xFFC98A1B),
        crownBlack = Color(0xFFFFD54F),
        selectionRing = Color(0xFFFFD54F),
        validMoveDot = Color(0xFF76E05C),
        lastMoveTint = Color(0xFFFFD54F).copy(alpha = 0.24f),
        captureHintRing = Color(0xFFFF7A18),
        accent = Color(0xFFE6B667),
        onAccent = Color.Black,
        textPrimary = Color(0xFFFAF2E8),
        textMuted = Color(0xFFC2AD99),
        isNeon = false,
        isClassicWood = true
    )
}

fun GameTheme.sekaiPalette(
    primaryTheme: AppTheme = AppTheme.MIKU,
    amoledBlack: Boolean = false,
    secondaryTheme: AppTheme = AppTheme.TETO
): SekaiThemePalette = when (this) {
    GameTheme.NEON -> {
        val pScheme = appThemeColorScheme(primaryTheme, amoledBlack = amoledBlack || primaryTheme.isLight)
        val pAccent = pScheme.primary
        val sAccent = resolveSecondaryAccent(secondaryTheme, onDarkSurface = true)
        SekaiThemePalette(
            highwayBg = (if (amoledBlack) Color.Black else lerp(pScheme.background, Color.Black, 0.35f)).copy(alpha = 0.90f),
            railColor = pAccent,
            dividerColor = pAccent.copy(alpha = 0.24f),
            beatLineColor = pAccent.copy(alpha = 0.14f),
            keyColor = sAccent,
            tapColor = sAccent,
            doubleColor = Color(0xFFFFE600),
            holdColor = Color(0xFF39FF88),
            receptorBg = sAccent.copy(alpha = 0.13f),
            receptorBorder = sAccent.copy(alpha = 0.78f),
            accent = pAccent,
            isNeon = true,
            isFlatSimple = false
        )
    }

    GameTheme.SIMPLE -> {
        val pScheme = appThemeColorScheme(primaryTheme, amoledBlack = amoledBlack)
        val pAccent = pScheme.primary
        val isDark = !primaryTheme.isLight || amoledBlack
        val sAccent = resolveSecondaryAccent(secondaryTheme, onDarkSurface = isDark)
        SekaiThemePalette(
            highwayBg = pScheme.background.copy(alpha = 0.92f),
            railColor = pAccent,
            dividerColor = pScheme.onBackground.copy(alpha = 0.16f),
            beatLineColor = pScheme.onBackground.copy(alpha = 0.08f),
            keyColor = sAccent,
            tapColor = sAccent,
            doubleColor = Color(0xFFFBBF24),
            holdColor = Color(0xFF34D399),
            receptorBg = sAccent.copy(alpha = 0.12f),
            receptorBorder = sAccent.copy(alpha = 0.65f),
            accent = pAccent,
            isNeon = false,
            isFlatSimple = true
        )
    }

    GameTheme.CLASSIC -> SekaiThemePalette(
        highwayBg = Color(0xFF0D1226).copy(alpha = 0.90f),
        railColor = Color(0xFFF5C518),
        dividerColor = Color.White.copy(alpha = 0.20f),
        beatLineColor = Color(0xFFF5C518).copy(alpha = 0.10f),
        keyColor = Color(0xFFF5C518),
        tapColor = Color(0xFF38BDF8),
        doubleColor = Color(0xFFFFD54F),
        holdColor = Color(0xFF4ADE80),
        receptorBg = Color(0xFFF5C518).copy(alpha = 0.08f),
        receptorBorder = Color(0xFFF5C518).copy(alpha = 0.55f),
        accent = Color(0xFFF5C518),
        isNeon = false,
        isFlatSimple = false
    )
}

fun GameTheme.chessPalette(
    primaryTheme: AppTheme = AppTheme.MIKU,
    amoledBlack: Boolean = false,
    secondaryTheme: AppTheme = AppTheme.TETO
): ChessThemePalette = when (this) {
    GameTheme.NEON -> {
        val pScheme = appThemeColorScheme(primaryTheme, amoledBlack = amoledBlack || primaryTheme.isLight)
        val pAccent = pScheme.primary
        val sameAsPrimary = secondaryTheme == primaryTheme
        val sAccent = if (sameAsPrimary) invertColor(pAccent) else resolveSecondaryAccent(secondaryTheme, onDarkSurface = true)
        val oppFill = if (sameAsPrimary && sAccent.luminance() < 0.14f) sAccent else lerp(Color.Black, sAccent, 0.30f)
        val oppStroke = if (sameAsPrimary && sAccent.luminance() < 0.14f) lerp(sAccent, Color.White, 0.45f) else lerp(sAccent, Color.White, 0.18f)
        ChessThemePalette(
            screenBg = if (amoledBlack) Color.Black else lerp(pScheme.background, Color.Black, 0.25f),
            cardBg = pScheme.surface,
            frameBg = lerp(pScheme.background, Color.Black, 0.35f),
            frameBorder = pAccent.copy(alpha = 0.72f),
            lightSquare = lerp(pScheme.surfaceVariant, pAccent, 0.14f),
            darkSquare = lerp(pScheme.background, Color.Black, 0.25f),
            whiteFill = lerp(Color.Black, pAccent, 0.30f),
            whiteStroke = lerp(pAccent, Color.White, 0.18f),
            blackFill = oppFill,
            blackStroke = oppStroke,
            selectionRing = lerp(pAccent, Color.White, 0.55f),
            validMoveDot = pAccent,
            captureRing = sAccent,
            lastMoveTint = pAccent.copy(alpha = 0.18f),
            checkGlow = Color(0xFFFF2A55),
            coordColor = pScheme.onSurfaceVariant,
            accent = pAccent,
            onAccent = pScheme.onPrimary,
            textPrimary = pScheme.onBackground,
            textMuted = pScheme.onSurfaceVariant,
            isNeon = true,
            isClassicWood = false
        )
    }

    GameTheme.SIMPLE -> {
        val pScheme = appThemeColorScheme(primaryTheme, amoledBlack = amoledBlack)
        val pAccent = pScheme.primary
        val isDark = !primaryTheme.isLight || amoledBlack
        val sameAsPrimary = secondaryTheme == primaryTheme
        val sAccent = if (sameAsPrimary) invertColor(pAccent) else resolveSecondaryAccent(secondaryTheme, onDarkSurface = isDark)
        val opponentFill = sAccent
        val opponentStroke = lerp(opponentFill, contrastingOn(opponentFill), 0.55f)
        ChessThemePalette(
            screenBg = pScheme.background,
            cardBg = pScheme.surface,
            frameBg = pScheme.surfaceVariant,
            frameBorder = pAccent.copy(alpha = 0.38f),
            lightSquare = if (isDark) lerp(pScheme.surfaceVariant, pScheme.onBackground, 0.20f) else pScheme.surface,
            darkSquare = if (isDark) lerp(pScheme.background, pAccent, 0.09f) else lerp(pScheme.surfaceVariant, pAccent, 0.22f),
            whiteFill = pAccent,
            whiteStroke = lerp(pAccent, pScheme.onPrimary, 0.55f),
            blackFill = opponentFill,
            blackStroke = opponentStroke,
            selectionRing = pAccent,
            validMoveDot = pAccent,
            captureRing = sAccent,
            lastMoveTint = pAccent.copy(alpha = 0.24f),
            checkGlow = Color(0xFFEF4444),
            coordColor = pScheme.onSurfaceVariant,
            accent = pAccent,
            onAccent = pScheme.onPrimary,
            textPrimary = pScheme.onBackground,
            textMuted = pScheme.onSurfaceVariant,
            isNeon = false,
            isClassicWood = false
        )
    }

    GameTheme.CLASSIC -> ChessThemePalette(
        screenBg = Color(0xFF16110D),
        cardBg = Color(0xFF241B14),
        frameBg = Color(0xFF5C3A1E),
        frameBorder = Color(0xFF3E2410),
        lightSquare = Color(0xFFF0D9B5),
        darkSquare = Color(0xFFB58863),
        whiteFill = Color(0xFFFAF3E0),
        whiteStroke = Color(0xFF4A3728),
        blackFill = Color(0xFF261C18),
        blackStroke = Color(0xFFCBB59D),
        selectionRing = Color(0xFFFFD54F),
        validMoveDot = Color(0xFF2E7D32),
        captureRing = Color(0xFFE65100),
        lastMoveTint = Color(0xFFFFD54F).copy(alpha = 0.30f),
        checkGlow = Color(0xFFD32F2F),
        coordColor = Color(0xFFE8D5B7),
        accent = Color(0xFFE6B667),
        onAccent = Color.Black,
        textPrimary = Color(0xFFFAF2E8),
        textMuted = Color(0xFFC2AD99),
        isNeon = false,
        isClassicWood = true
    )
}

fun GameTheme.battleshipPalette(
    primaryTheme: AppTheme = AppTheme.MIKU,
    amoledBlack: Boolean = false,
    secondaryTheme: AppTheme = AppTheme.TETO
): BattleshipThemePalette = when (this) {
    GameTheme.NEON -> {
        val pScheme = appThemeColorScheme(primaryTheme, amoledBlack = amoledBlack || primaryTheme.isLight)
        val pAccent = pScheme.primary
        val sameAsPrimary = secondaryTheme == primaryTheme
        val sAccent = if (sameAsPrimary) invertColor(pAccent) else resolveSecondaryAccent(secondaryTheme, onDarkSurface = true)
        val enemyFill = if (sameAsPrimary && sAccent.luminance() < 0.14f) sAccent else lerp(Color.Black, sAccent, 0.28f)
        val enemyStroke = if (sameAsPrimary && sAccent.luminance() < 0.14f) lerp(sAccent, Color.White, 0.45f) else lerp(sAccent, Color.White, 0.18f)
        val hitAccent = if (sameAsPrimary && sAccent.luminance() < 0.14f) lerp(sAccent, Color.White, 0.50f) else sAccent
        BattleshipThemePalette(
            screenBg = if (amoledBlack) Color.Black else lerp(pScheme.background, Color.Black, 0.25f),
            cardBg = pScheme.surface,
            frameBg = lerp(pScheme.background, Color.Black, 0.35f),
            frameBorder = pAccent.copy(alpha = 0.72f),
            cellBg = lerp(pScheme.background, Color.Black, 0.28f),
            gridLine = pAccent.copy(alpha = 0.22f),
            coordColor = pScheme.onSurfaceVariant,
            myShipFill = lerp(Color.Black, pAccent, 0.28f),
            myShipStroke = lerp(pAccent, Color.White, 0.20f),
            enemyShipFill = enemyFill,
            enemyShipStroke = enemyStroke,
            hitColor = hitAccent,
            sunkFill = hitAccent.copy(alpha = 0.22f),
            missColor = pScheme.onSurfaceVariant.copy(alpha = 0.62f),
            lastShotTint = pAccent.copy(alpha = 0.22f),
            accent = pAccent,
            onAccent = pScheme.onPrimary,
            textPrimary = pScheme.onBackground,
            textMuted = pScheme.onSurfaceVariant,
            isNeon = true,
            isClassicPaper = false
        )
    }

    GameTheme.SIMPLE -> {
        val pScheme = appThemeColorScheme(primaryTheme, amoledBlack = amoledBlack)
        val pAccent = pScheme.primary
        val isDark = !primaryTheme.isLight || amoledBlack
        val sameAsPrimary = secondaryTheme == primaryTheme
        val sAccent = if (sameAsPrimary) invertColor(pAccent) else resolveSecondaryAccent(secondaryTheme, onDarkSurface = isDark)
        BattleshipThemePalette(
            screenBg = pScheme.background,
            cardBg = pScheme.surface,
            frameBg = pScheme.surfaceVariant,
            frameBorder = pAccent.copy(alpha = 0.38f),
            cellBg = pScheme.background,
            gridLine = lerp(pScheme.background, pScheme.onBackground, 0.16f),
            coordColor = pScheme.onSurfaceVariant,
            myShipFill = pAccent,
            myShipStroke = lerp(pAccent, pScheme.onPrimary, 0.35f),
            enemyShipFill = sAccent,
            enemyShipStroke = lerp(sAccent, contrastingOn(sAccent), 0.35f),
            hitColor = sAccent,
            sunkFill = sAccent.copy(alpha = 0.20f),
            missColor = pScheme.onSurfaceVariant.copy(alpha = 0.55f),
            lastShotTint = pAccent.copy(alpha = 0.20f),
            accent = pAccent,
            onAccent = pScheme.onPrimary,
            textPrimary = pScheme.onBackground,
            textMuted = pScheme.onSurfaceVariant,
            isNeon = false,
            isClassicPaper = false
        )
    }

    GameTheme.CLASSIC -> BattleshipThemePalette(
        screenBg = Color(0xFF101824),
        cardBg = Color(0xFF182436),
        frameBg = Color(0xFFE7EFF8),
        frameBorder = Color(0xFF3A5B85),
        cellBg = Color(0xFFF6F9FD),
        gridLine = Color(0xFF9AC0E5),
        coordColor = Color(0xFF284B7A),
        myShipFill = Color(0xFF24497A),
        myShipStroke = Color(0xFF142B4A),
        enemyShipFill = Color(0xFF5D6B7D),
        enemyShipStroke = Color(0xFF2D3947),
        hitColor = Color(0xFFD93025),
        sunkFill = Color(0xFFD93025).copy(alpha = 0.22f),
        missColor = Color(0xFF456D9B),
        lastShotTint = Color(0xFFF5B700).copy(alpha = 0.28f),
        accent = Color(0xFF4DA3FF),
        onAccent = Color.Black,
        textPrimary = Color(0xFFF3F7FC),
        textMuted = Color(0xFF9AB0C9),
        isNeon = false,
        isClassicPaper = true
    )
}

@Composable
fun GameThemeSettingsDialog(
    currentStyle: GameTheme,
    currentSecondaryTheme: AppTheme,
    amoledBlack: Boolean,
    onSelectStyle: (GameTheme) -> Unit,
    onSelectSecondaryTheme: (AppTheme) -> Unit,
    onDismiss: () -> Unit
) {
    val stylesOrder = remember { listOf(GameTheme.CLASSIC, GameTheme.SIMPLE, GameTheme.NEON) }
    val isClassic = currentStyle == GameTheme.CLASSIC

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text("Темы мини-игр")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Стиль игр",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    stylesOrder.forEach { style ->
                        val selected = style == currentStyle
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            border = if (selected) null else BorderStroke(0.dp, Color.Transparent),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectStyle(style) }
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = style.shortTitle,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                Text(
                    text = currentStyle.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

                Column {
                    Text(
                        text = "Второй цвет",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isClassic) {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (isClassic) {
                            "Не применяется в классическом стиле"
                        } else {
                            "Оппонент, попадания и клавиши Секай • ${currentSecondaryTheme.title}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isClassic) 0.5f else 0.85f)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 230.dp)
                        .alpha(if (isClassic) 0.42f else 1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    val context = LocalContext.current
                    val glitchUnlocked = remember { NamelessDeityStatsStore.load(context).victories > 0 }
                    AppTheme.entries.forEachIndexed { index, theme ->
                        val isLocked = theme.requiresSecretBossVictory && !glitchUnlocked
                        val previewBg = if (amoledBlack) Color.Black else theme.previewBg
                        val previewAccent = theme.previewAccentFor(amoledBlack)
                        val selected = theme == currentSecondaryTheme
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !isClassic) {
                                    if (isLocked) {
                                        Toast.makeText(context, "Победите секретного босса, чтобы открыть GLITCH!", Toast.LENGTH_SHORT).show()
                                    } else {
                                        onSelectSecondaryTheme(theme)
                                    }
                                }
                                .alpha(if (isLocked) 0.55f else 1f)
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(previewBg)
                                    .border(BorderStroke(2.dp, previewAccent), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(previewAccent)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = theme.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isLocked) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Закрыто",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                            } else if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (index < AppTheme.entries.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } }
    )
}

@Composable
fun GameThemeIconButton(
    currentTheme: GameTheme,
    currentSecondaryTheme: AppTheme,
    amoledBlack: Boolean,
    onSelectTheme: (GameTheme) -> Unit,
    onSelectSecondaryTheme: (AppTheme) -> Unit,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    var showDialog by remember { mutableStateOf(false) }

    IconButton(onClick = { showDialog = true }, modifier = Modifier.size(38.dp)) {
        Icon(
            imageVector = Icons.Rounded.Palette,
            contentDescription = "Темы мини-игр",
            tint = tint
        )
    }

    if (showDialog) {
        GameThemeSettingsDialog(
            currentStyle = currentTheme,
            currentSecondaryTheme = currentSecondaryTheme,
            amoledBlack = amoledBlack,
            onSelectStyle = onSelectTheme,
            onSelectSecondaryTheme = onSelectSecondaryTheme,
            onDismiss = { showDialog = false }
        )
    }
}

/**
 * Единое компактное меню (3 полоски) для шапки всех игр.
 * При открытии автоматически ставит игру на паузу (через onMenuOpened) и объединяет:
 * Продолжить (если на паузе), Рекорды (если игра рейтинговая), Темы и Рестарт.
 */
@Composable
fun GameMenuIconButton(
    currentTheme: GameTheme,
    currentSecondaryTheme: AppTheme,
    amoledBlack: Boolean,
    onSelectTheme: (GameTheme) -> Unit,
    onSelectSecondaryTheme: (AppTheme) -> Unit,
    tint: Color = MaterialTheme.colorScheme.primary,
    leaderboardGame: LeaderboardGame? = null,
    onRestart: (() -> Unit)? = null,
    restartLabel: String = "Заново",
    restartEnabled: Boolean = true,
    onMenuOpened: (() -> Unit)? = null,
    isPaused: Boolean = false,
    onResume: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLeaderboardDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(
            onClick = {
                onMenuOpened?.invoke()
                menuExpanded = true
            },
            modifier = Modifier.size(38.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Menu,
                contentDescription = "Меню игры",
                tint = tint
            )
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false }
        ) {
            if (isPaused && onResume != null) {
                DropdownMenuItem(
                    text = { Text("Продолжить", fontWeight = FontWeight.SemiBold) },
                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onResume()
                    }
                )
            }
            if (leaderboardGame != null) {
                DropdownMenuItem(
                    text = { Text("Рекорды") },
                    leadingIcon = { Icon(Icons.Rounded.EmojiEvents, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        showLeaderboardDialog = true
                    }
                )
            }
            DropdownMenuItem(
                text = { Text("Темы") },
                leadingIcon = { Icon(Icons.Rounded.Palette, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    showThemeDialog = true
                }
            )
            if (onRestart != null && restartEnabled) {
                DropdownMenuItem(
                    text = { Text(restartLabel) },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onRestart()
                    }
                )
            }
        }
    }

    if (showThemeDialog) {
        GameThemeSettingsDialog(
            currentStyle = currentTheme,
            currentSecondaryTheme = currentSecondaryTheme,
            amoledBlack = amoledBlack,
            onSelectStyle = onSelectTheme,
            onSelectSecondaryTheme = onSelectSecondaryTheme,
            onDismiss = { showThemeDialog = false }
        )
    }

    if (showLeaderboardDialog && leaderboardGame != null) {
        GlobalLeaderboardDialog(
            initialGame = leaderboardGame,
            onDismiss = { showLeaderboardDialog = false }
        )
    }
}
