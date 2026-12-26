package com.myplayer.app

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PlayerWidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setResult(RESULT_CANCELED)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val initialConfig = WidgetConfigStore.load(this, appWidgetId)
        val previewState = PlayerWidgetUpdater.loadPreviewState(this)

        setContent {
            MinimalPlayerTheme(
                appTheme = previewState.theme,
                amoledBlack = previewState.contrastBlack
            ) {
                var config by remember { mutableStateOf(initialConfig) }
                var rawCover by remember { mutableStateOf<Bitmap?>(null) }

                LaunchedEffect(previewState.artUri) {
                    if (previewState.artUri.isNotBlank()) {
                        rawCover = withContext(Dispatchers.IO) {
                            PlayerWidgetUpdater.loadCoverForPreview(
                                this@PlayerWidgetConfigActivity,
                                previewState.artUri
                            ).first
                        }
                    }
                }

                WidgetConfigScreen(
                    previewState = previewState,
                    rawCover = rawCover,
                    config = config,
                    onConfigChange = { config = it },
                    onCancel = { finish() },
                    onSave = {
                        WidgetConfigStore.save(this@PlayerWidgetConfigActivity, appWidgetId, config)
                        PlayerWidgetUpdater.refreshWidgets(
                            this@PlayerWidgetConfigActivity,
                            intArrayOf(appWidgetId)
                        )
                        val resultIntent = Intent().apply {
                            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        }
                        setResult(RESULT_OK, resultIntent)
                        finish()
                    }
                )
            }
        }
    }
}

@Composable
private fun WidgetConfigScreen(
    previewState: WidgetPreviewState,
    rawCover: Bitmap?,
    config: WidgetConfig,
    onConfigChange: (WidgetConfig) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit
) {
    val autoPalette = remember(rawCover) {
        rawCover?.let { WidgetColorExtractor.extractFromBitmap(it) }
    }
    val demoAutoPalette = remember {
        WidgetPalette(
            cardBg = 0xFFD8DFB8.toInt(),
            fgPrimary = 0xFF1B28C8.toInt(),
            fgSecondary = 0xBF1B28C8.toInt(),
            fgInactive = 0x701B28C8,
            coverPlaceholderBg = 0xFFC5CCA4.toInt()
        )
    }
    val themePalette = remember(previewState.theme, previewState.contrastBlack) {
        WidgetColorExtractor.paletteFromTheme(previewState.theme, previewState.contrastBlack)
    }
    val activePalette = if (config.autoColor) {
        autoPalette ?: demoAutoPalette
    } else {
        themePalette
    }

    val previewTitle = if (previewState.artUri.isBlank() && previewState.title == "Baka Backer") {
        "I'M Talking To You! (feat. Kasane Teto)"
    } else {
        previewState.title
    }
    val previewArtist = if (previewState.artUri.isBlank() && previewState.artist == "Нажмите, чтобы открыть") {
        "Kasane Teto"
    } else {
        previewState.artist
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Настройка виджета",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onCancel) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Отмена"
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Предпросмотр виджета-пилюли на тёмной подложке рабочего стола
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF0A0B0E),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    WidgetPillPreview(
                        title = previewTitle,
                        artist = previewArtist,
                        coverBitmap = rawCover,
                        isPlaying = previewState.isPlaying,
                        shuffleEnabled = previewState.shuffleEnabled,
                        repeatMode = previewState.repeatMode,
                        config = config,
                        palette = activePalette
                    )
                    if (config.autoColor && rawCover == null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Цвета автоматически подстроятся под 2 главных цвета обложки",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF9EA4B0),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Внешний вид",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                WidgetSettingSwitchRow(
                    icon = Icons.Rounded.Palette,
                    title = "Авто-цвет из обложки",
                    subtitle = if (config.autoColor) "2 преобладающих цвета текущей обложки" else "Используется тема приложения",
                    checked = config.autoColor,
                    onCheckedChange = { onConfigChange(config.copy(autoColor = it)) }
                )

                WidgetSettingSwitchRow(
                    icon = Icons.Rounded.Person,
                    title = "Показывать исполнителя",
                    subtitle = "Вторая строка под названием трека",
                    checked = config.showArtist,
                    onCheckedChange = { onConfigChange(config.copy(showArtist = it)) }
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = "Кнопки управления",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                WidgetSettingSwitchRow(
                    icon = Icons.Rounded.SkipPrevious,
                    title = "Предыдущий трек",
                    subtitle = "Кнопка переключения назад",
                    checked = config.showPrev,
                    onCheckedChange = { onConfigChange(config.copy(showPrev = it)) }
                )

                WidgetSettingSwitchRow(
                    icon = Icons.Rounded.PlayArrow,
                    title = "Воспроизведение / Пауза",
                    subtitle = "Центральная кнопка управления",
                    checked = config.showPlayPause,
                    onCheckedChange = { onConfigChange(config.copy(showPlayPause = it)) }
                )

                WidgetSettingSwitchRow(
                    icon = Icons.Rounded.SkipNext,
                    title = "Следующий трек",
                    subtitle = "Кнопка переключения вперёд",
                    checked = config.showNext,
                    onCheckedChange = { onConfigChange(config.copy(showNext = it)) }
                )

                WidgetSettingSwitchRow(
                    icon = Icons.Rounded.Shuffle,
                    title = "Перемешать (Shuffle)",
                    subtitle = "Быстрое переключение случайного порядка",
                    checked = config.showShuffle,
                    onCheckedChange = { onConfigChange(config.copy(showShuffle = it)) }
                )

                WidgetSettingSwitchRow(
                    icon = Icons.Rounded.Repeat,
                    title = "Повтор (Repeat)",
                    subtitle = "Цикличное переключение режима повтора",
                    checked = config.showRepeat,
                    onCheckedChange = { onConfigChange(config.copy(showRepeat = it)) }
                )
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = onSave,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Сохранить виджет",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

@Composable
private fun WidgetPillPreview(
    title: String,
    artist: String,
    coverBitmap: Bitmap?,
    isPlaying: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    config: WidgetConfig,
    palette: WidgetPalette
) {
    val bgColor = Color(palette.cardBg)
    val fgPrimary = Color(palette.fgPrimary)
    val fgSecondary = Color(palette.fgSecondary)
    val fgInactive = Color(palette.fgInactive)
    val placeholderBg = Color(palette.coverPlaceholderBg)

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = bgColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(placeholderBg),
                contentAlignment = Alignment.Center
            ) {
                if (coverBitmap != null) {
                    Image(
                        bitmap = coverBitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = fgPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    color = fgPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                if (config.showArtist) {
                    Text(
                        text = artist,
                        color = fgSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }

                val anyControls = config.showShuffle || config.showPrev || config.showPlayPause ||
                    config.showNext || config.showRepeat
                if (anyControls) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (config.showShuffle) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = null,
                                    tint = if (shuffleEnabled) fgPrimary else fgInactive,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        if (config.showPrev) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipPrevious,
                                    contentDescription = null,
                                    tint = fgPrimary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                        if (config.showPlayPause) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = fgPrimary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        if (config.showNext) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = null,
                                    tint = fgPrimary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                        if (config.showRepeat) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Repeat,
                                    contentDescription = null,
                                    tint = if (repeatMode != 0) fgPrimary else fgInactive,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetSettingSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (checked) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (checked) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                Color.Transparent
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.scale(0.84f)
            )
        }
    }
}
