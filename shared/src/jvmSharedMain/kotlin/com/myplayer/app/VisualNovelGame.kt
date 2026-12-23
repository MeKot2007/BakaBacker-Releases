package com.myplayer.app

import com.myplayer.app.shared.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

object VnSpriteMapper {
    /**
     * Явная карта drawable-ресурсов (безопасна для R8/ProGuard и работает на Android + Desktop).
     * Для 12 ещё не сгенерированных эмоций предусмотрен фолбек на ближайшую эмоцию той же героини.
     */
    fun resolveDrawableRes(spriteName: String): Int? {
        val raw = spriteName.trim().lowercase()
        if (raw.isEmpty()) return null
        val stem = if (raw.endsWith(".png")) raw.dropLast(4) else raw
        return when (stem) {
            // Hatsune Miku (11/11)
            "miku_neutral" -> R.drawable.vn_miku_neutral
            "miku_happy" -> R.drawable.vn_miku_happy
            "miku_teasing" -> R.drawable.vn_miku_teasing
            "miku_awkward" -> R.drawable.vn_miku_awkward
            "miku_surprised" -> R.drawable.vn_miku_surprised
            "miku_annoyed" -> R.drawable.vn_miku_annoyed
            "miku_sad" -> R.drawable.vn_miku_sad
            "miku_worried" -> R.drawable.vn_miku_worried
            "miku_shadow_smile" -> R.drawable.vn_miku_shadow_smile
            "miku_empty" -> R.drawable.vn_miku_empty
            "miku_creepy" -> R.drawable.vn_miku_creepy

            // Kasane Teto (12/12)
            "teto_neutral" -> R.drawable.vn_teto_neutral
            "teto_happy" -> R.drawable.vn_teto_happy
            "teto_proud" -> R.drawable.vn_teto_proud
            "teto_teasing" -> R.drawable.vn_teto_teasing
            "teto_awkward" -> R.drawable.vn_teto_awkward
            "teto_surprised" -> R.drawable.vn_teto_surprised
            "teto_annoyed" -> R.drawable.vn_teto_annoyed
            "teto_sad" -> R.drawable.vn_teto_sad
            "teto_worried" -> R.drawable.vn_teto_worried
            "teto_shadow_smile" -> R.drawable.vn_teto_shadow_smile
            "teto_empty" -> R.drawable.vn_teto_empty
            "teto_creepy" -> R.drawable.vn_teto_creepy

            // Uta Utane / Defoko (8/11 + фолбек для 3 хоррор-эмоций)
            "uta_neutral" -> R.drawable.vn_uta_neutral
            "uta_happy" -> R.drawable.vn_uta_happy
            "uta_teasing" -> R.drawable.vn_uta_teasing
            "uta_awkward" -> R.drawable.vn_uta_awkward
            "uta_surprised" -> R.drawable.vn_uta_surprised
            "uta_annoyed" -> R.drawable.vn_uta_annoyed
            "uta_sad" -> R.drawable.vn_uta_sad
            "uta_worried" -> R.drawable.vn_uta_worried
            "uta_shadow_smile" -> R.drawable.vn_uta_teasing
            "uta_empty" -> R.drawable.vn_uta_sad
            "uta_creepy" -> R.drawable.vn_uta_annoyed

            // Adachi Rei (9/12 + фолбек для 3 хоррор-эмоций)
            "rei_neutral" -> R.drawable.vn_rei_neutral
            "rei_happy" -> R.drawable.vn_rei_happy
            "rei_happy_open" -> R.drawable.vn_rei_happy_open
            "rei_teasing" -> R.drawable.vn_rei_teasing
            "rei_awkward" -> R.drawable.vn_rei_awkward
            "rei_surprised" -> R.drawable.vn_rei_surprised
            "rei_annoyed" -> R.drawable.vn_rei_annoyed
            "rei_sad" -> R.drawable.vn_rei_sad
            "rei_worried" -> R.drawable.vn_rei_worried
            "rei_shadow_smile" -> R.drawable.vn_rei_teasing
            "rei_empty" -> R.drawable.vn_rei_sad
            "rei_creepy" -> R.drawable.vn_rei_annoyed

            // Akita Neru (5/11 + фолбек для 6 недостающих эмоций)
            "neru_neutral" -> R.drawable.vn_neru_neutral
            "neru_happy" -> R.drawable.vn_neru_happy
            "neru_annoyed" -> R.drawable.vn_neru_annoyed
            "neru_awkward" -> R.drawable.vn_neru_awkward
            "neru_worried" -> R.drawable.vn_neru_worried
            "neru_teasing" -> R.drawable.vn_neru_happy
            "neru_surprised" -> R.drawable.vn_neru_awkward
            "neru_sad" -> R.drawable.vn_neru_worried
            "neru_shadow_smile" -> R.drawable.vn_neru_annoyed
            "neru_empty" -> R.drawable.vn_neru_worried
            "neru_creepy" -> R.drawable.vn_neru_annoyed

            else -> when {
                stem.startsWith("miku_") -> R.drawable.vn_miku_neutral
                stem.startsWith("teto_") -> R.drawable.vn_teto_neutral
                stem.startsWith("uta_") -> R.drawable.vn_uta_neutral
                stem.startsWith("rei_") -> R.drawable.vn_rei_neutral
                stem.startsWith("neru_") -> R.drawable.vn_neru_neutral
                else -> null
            }
        }
    }
}

private fun speakerAccentColor(speaker: String, route: String): Color {
    return when (speaker.trim()) {
        "Hatsune Miku" -> Color(0xFF39C5BB)
        "Kasane Teto" -> Color(0xFFE63956)
        "Uta Utane" -> Color(0xFFA855F7)
        "Adachi Rei" -> Color(0xFFFF7A18)
        "Akita Neru" -> Color(0xFFF5C518)
        "Безымянное Божество", "Система" -> Color(0xFFF38BA8)
        else -> routeAccentColor(route)
    }
}

private fun routeAccentColor(route: String): Color = when (route.trim()) {
    "miku" -> Color(0xFF39C5BB)
    "teto" -> Color(0xFFE63956)
    "uta" -> Color(0xFFA855F7)
    "rei" -> Color(0xFFFF7A18)
    "neru" -> Color(0xFFF5C518)
    "horror" -> Color(0xFFF38BA8)
    "good" -> Color(0xFFA6E3A1)
    else -> Color(0xFF89B4FA)
}

@Composable
fun VisualNovelScreen(
    telemetry: VnTelemetry,
    currentTrackTitle: String?,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var engine by remember { mutableStateOf<VisualNovelEngine?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var renderTick by remember { mutableIntStateOf(0) }
    var fastText by remember { mutableStateOf(VnSaveStore.isFastText(context)) }
    var showBacklog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    // Фоновая загрузка JSON (3,254 узла) и автосохранения
    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.Default) {
            runCatching {
                val jsonText = context.resources
                    .openRawResource(R.raw.baka_backer_vn_alpha)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                val nodes = VnScriptParser.parse(jsonText)
                val eng = VisualNovelEngine(nodes, telemetry)
                val saved = VnSaveStore.load(context)
                if (saved != null && eng.restoreSave(saved)) {
                    eng.unlockedEndings.addAll(VnSaveStore.loadUnlockedEndings(context))
                } else {
                    eng.unlockedEndings.addAll(VnSaveStore.loadUnlockedEndings(context))
                    eng.startNew("start")
                }
                eng
            }
        }
        loaded.onSuccess {
            engine = it
            renderTick++
        }.onFailure { err ->
            loadError = err.message ?: "Не удалось загрузить сценарий новеллы"
        }
    }

    // Обновляем живые данные плеера при смене трека / темы / заряда
    LaunchedEffect(engine, telemetry) {
        engine?.updateTelemetry(telemetry)
    }

    val currentEngine = engine
    if (loadError != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0E0F17))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Ошибка запуска новеллы", color = Color(0xFFF38BA8), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(loadError ?: "", color = Color(0xFFCDD6F4), fontSize = 14.sp)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF313244),
                    modifier = Modifier.clickable { onClose() }
                ) {
                    Text(
                        "Закрыть",
                        color = Color(0xFFCDD6F4),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
                }
            }
        }
        return
    }

    if (currentEngine == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0E0F17))
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator(color = Color(0xFF39C5BB))
                Text("Загрузка Baka Backer VN...", color = Color(0xFFBAC2DE), fontSize = 14.sp)
            }
        }
        return
    }

    // Форсируем перечитывание после каждого шага движка
    val tick = renderTick
    val node = remember(currentEngine, tick) { currentEngine.currentNode() }
    val choices = remember(currentEngine, tick) { currentEngine.visibleChoices(node) }
    val fullText = remember(currentEngine, tick, telemetry) {
        node?.let { currentEngine.formatText(it.text) } ?: "Диалог завершён."
    }
    val dayLabel = VnCatalog.DAY_LABELS[node?.day ?: "1"] ?: (node?.day ?: "День 1")
    val routeColor = routeAccentColor(node?.route ?: "common")
    val speakerName = node?.speaker?.trim().orEmpty()
    val showSpeaker = speakerName.isNotEmpty() && speakerName != "Рассказчик"
    val speakerColor = speakerAccentColor(speakerName, node?.route ?: "common")
    val bgKey = remember(node?.id, node?.bg, node?.day) {
        val rawBg = node?.bg.orEmpty()
        if (rawBg.isNotEmpty()) rawBg else if (node?.day == "ending") "room_night" else "room_day"
    }
    val spriteRes = remember(node?.sprite) {
        VnSpriteMapper.resolveDrawableRes(node?.sprite.orEmpty())
    }

    // Эффект печатной машинки
    var revealedChars by remember(node?.id, tick) {
        mutableIntStateOf(if (fastText) fullText.length else 0)
    }
    LaunchedEffect(node?.id, tick, fastText, fullText) {
        if (fastText) {
            revealedChars = fullText.length
        } else {
            revealedChars = 0
            val len = fullText.length
            var idx = 0
            while (idx < len) {
                idx = (idx + 2).coerceAtMost(len)
                revealedChars = idx
                delay(16L)
            }
        }
    }
    val isTextComplete = revealedChars >= fullText.length
    val visibleText = if (isTextComplete) fullText else fullText.substring(0, revealedChars.coerceIn(0, fullText.length))

    fun persistAndRefresh() {
        VnSaveStore.save(context, currentEngine.exportSave())
        renderTick++
    }

    fun handleAdvanceTap() {
        if (!isTextComplete) {
            revealedChars = fullText.length
            return
        }
        if (choices.isEmpty() && currentEngine.advanceLinear()) {
            persistAndRefresh()
        }
    }

    // Статичные сцены не требуют кадров. Фаза читается только при рисовании фона.
    val ambientPhase = when (bgKey) {
        "window", "terminal", "glitch", "campfire" ->
            rememberInfiniteTransition(label = "vn_ambient").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 6000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "vn_ambient_phase"
            )
        else -> null
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0F17))
    ) {
        val isCompactPhone = maxWidth < 600.dp

        // 1. Полноэкранный процедурный фон комнаты / локации
        VnProceduralBackground(
            bgKey = bgKey,
            phaseState = ambientPhase,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Тап по фону/сцене ускоряет текст или листает линейную реплику
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { handleAdvanceTap() }
        )

        // 3. Основной вертикальный каркас: верхний HUD, крупный спрайт по центру, диалоговый блок снизу
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Верхняя компактная панель HUD
            VnTopHudBar(
                dayLabel = dayLabel,
                routeColor = routeColor,
                canGoBack = currentEngine.canGoBack(),
                hasTrack = !currentTrackTitle.isNullOrBlank(),
                isPlaying = isPlaying,
                onBackStep = {
                    if (currentEngine.goBack()) persistAndRefresh()
                },
                onTogglePlayPause = onTogglePlayPause,
                onSkipNext = onSkipNext,
                onOpenBacklog = { showBacklog = true },
                onOpenMenu = { showMenu = true },
                onClose = {
                    VnSaveStore.save(context, currentEngine.exportSave())
                    onClose()
                }
            )

            // Зона персонажа: занимает всё свободное пространство между HUD и текстовым блоком
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { handleAdvanceTap() },
                contentAlignment = Alignment.BottomCenter
            ) {
                Crossfade(
                    targetState = spriteRes,
                    animationSpec = tween(durationMillis = 200),
                    label = "vn_sprite_crossfade"
                ) { resId ->
                    if (resId != null) {
                        val width = if (isCompactPhone) 460.dp else 560.dp
                        val spriteModifier = Modifier.fillMaxHeight(0.98f)
                            .widthIn(max = width).padding(horizontal = 6.dp)
                        val description = speakerName.ifEmpty { "Персонаж" }
                        if (AppPlatform.current.platformName == "desktop") {
                            // Один ключ на размер и DPI, без нового декодирования на каждом пикселе ресайза.
                            val density = androidx.compose.ui.platform.LocalDensity.current
                            val request = remember(context, resId, width, density) {
                                with(density) {
                                    coil.request.ImageRequest.Builder(context).data(resId)
                                        .size(width.roundToPx(), 960.dp.roundToPx())
                                        .scale(coil.size.Scale.FIT).build()
                                }
                            }
                            coil.compose.AsyncImage(
                                model = request,
                                contentDescription = description,
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.BottomCenter,
                                modifier = spriteModifier
                            )
                        } else {
                            Image(
                                painter = painterResource(resId),
                                contentDescription = description,
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.BottomCenter,
                                modifier = spriteModifier
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.fillMaxSize())
                    }
                }
            }

            // Нижний диалоговый блок + варианты выбора
            VnDialogueBox(
                speakerName = speakerName,
                showSpeaker = showSpeaker,
                speakerColor = speakerColor,
                routeColor = routeColor,
                visibleText = visibleText,
                isTextComplete = isTextComplete,
                isEnding = node?.day == "ending",
                hasNextLinear = choices.isEmpty() && !node?.next.isNullOrBlank(),
                choices = choices,
                formatChoiceText = { currentEngine.formatText(it) },
                onTapBox = { handleAdvanceTap() },
                onSelectChoice = { ch ->
                    currentEngine.choose(ch)
                    persistAndRefresh()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }

        // Модалка истории реплик (Backlog)
        AnimatedVisibility(
            visible = showBacklog,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(140))
        ) {
            VnBacklogOverlay(
                entries = currentEngine.backlog.toList(),
                onDismiss = { showBacklog = false }
            )
        }

        // Модалка меню (быстрый текст, прыжок по дням, концовки, сброс)
        AnimatedVisibility(
            visible = showMenu,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(140))
        ) {
            VnMenuOverlay(
                fastText = fastText,
                unlockedEndings = currentEngine.unlockedEndings.toSet(),
                availableDays = VnCatalog.DAY_START_NODES.filter { currentEngine.nodes.containsKey(it.second) },
                onToggleFastText = { enabled ->
                    fastText = enabled
                    VnSaveStore.setFastText(context, enabled)
                },
                onJumpToDay = { dayKey ->
                    currentEngine.startDay(dayKey)
                    persistAndRefresh()
                    showMenu = false
                },
                onRestart = {
                    currentEngine.startNew("start")
                    persistAndRefresh()
                    showMenu = false
                },
                onCloseGame = {
                    VnSaveStore.save(context, currentEngine.exportSave())
                    showMenu = false
                    onClose()
                },
                onDismiss = { showMenu = false }
            )
        }
    }
}

@Composable
private fun VnTopHudBar(
    dayLabel: String,
    routeColor: Color,
    canGoBack: Boolean,
    hasTrack: Boolean,
    isPlaying: Boolean,
    onBackStep: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onOpenBacklog: () -> Unit,
    onOpenMenu: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Левый блок: закрыть + плашка дня
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                shape = CircleShape,
                color = Color(0xB811121B),
                border = BorderStroke(1.dp, Color(0x40CDD6F4))
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Выйти",
                        tint = Color(0xFFCDD6F4),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xC211121B),
                border = BorderStroke(1.dp, routeColor.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(routeColor)
                    )
                    Text(
                        text = dayLabel,
                        color = Color(0xFFECEFF8),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        // Правый блок: плеер + назад + история + меню
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (hasTrack) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xB811121B),
                    border = BorderStroke(1.dp, Color(0x33CDD6F4))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Пауза" else "Играть",
                                tint = Color(0xFFCDD6F4),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onSkipNext, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Следующий трек",
                                tint = Color(0xFFCDD6F4),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Surface(
                shape = CircleShape,
                color = Color(0xB811121B),
                border = BorderStroke(1.dp, Color(0x33CDD6F4))
            ) {
                IconButton(onClick = onBackStep, enabled = canGoBack, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = "Шаг назад",
                        tint = if (canGoBack) Color(0xFFCDD6F4) else Color(0x55CDD6F4),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = Color(0xB811121B),
                border = BorderStroke(1.dp, Color(0x33CDD6F4))
            ) {
                IconButton(onClick = onOpenBacklog, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = "История диалога",
                        tint = Color(0xFFCDD6F4),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = Color(0xB811121B),
                border = BorderStroke(1.dp, Color(0x33CDD6F4))
            ) {
                IconButton(onClick = onOpenMenu, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Меню новеллы",
                        tint = Color(0xFFCDD6F4),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VnDialogueBox(
    speakerName: String,
    showSpeaker: Boolean,
    speakerColor: Color,
    routeColor: Color,
    visibleText: String,
    isTextComplete: Boolean,
    isEnding: Boolean,
    hasNextLinear: Boolean,
    choices: List<VnChoice>,
    formatChoiceText: (String) -> String,
    onTapBox: () -> Unit,
    onSelectChoice: (VnChoice) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xEA12131E),
        border = BorderStroke(1.dp, routeColor.copy(alpha = 0.55f)),
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onTapBox() }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Тонкая верхняя полоска цвета рута
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(routeColor)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showSpeaker || isEnding) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (showSpeaker) {
                            Text(
                                text = speakerName,
                                color = speakerColor,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Spacer(Modifier.width(1.dp))
                        }
                        if (isEnding) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = routeColor.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, routeColor.copy(alpha = 0.7f))
                            ) {
                                Text(
                                    text = "КОНЦОВКА",
                                    color = routeColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                // Текст реплики (прокручивается, если вдруг абзац длинный)
                val textScroll = rememberScrollState()
                Text(
                    text = visibleText,
                    color = Color(0xFFEDF0FA),
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp, max = 148.dp)
                        .verticalScroll(textScroll)
                )

                // Варианты ответа или подсказка «Далее»
                if (choices.isNotEmpty() && isTextComplete) {
                    val isYesNoPair = choices.size == 2 &&
                        choices[0].text.trim().equals("Да", ignoreCase = true) &&
                        choices[1].text.trim().equals("Нет", ignoreCase = true)

                    if (isYesNoPair) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (ch in choices) {
                                VnChoiceButton(
                                    text = formatChoiceText(ch.text.ifBlank { "Продолжить" }),
                                    accentColor = routeColor,
                                    onClick = { onSelectChoice(ch) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else {
                        val choiceScroll = rememberScrollState()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 228.dp)
                                .verticalScroll(choiceScroll),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            for (ch in choices) {
                                VnChoiceButton(
                                    text = formatChoiceText(ch.text.ifBlank { "Продолжить" }),
                                    accentColor = routeColor,
                                    onClick = { onSelectChoice(ch) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                } else if (hasNextLinear) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isTextComplete) "Нажми, чтобы продолжить ▸" else "...",
                            color = routeColor.copy(alpha = if (isTextComplete) 0.9f else 0.45f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else if (choices.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = "Нажми, чтобы показать выбор...",
                            color = Color(0x88BAC2DE),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VnChoiceButton(
    text: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF1F2233),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.42f)),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        Text(
            text = text,
            color = Color(0xFFF2F5FF),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 19.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
        )
    }
}

@Composable
private fun VnBacklogOverlay(
    entries: List<VnBacklogEntry>,
    onDismiss: () -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty()) {
            listState.scrollToItem(entries.lastIndex)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD90A0B12))
            .statusBarsPadding()
            .navigationBarsPadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF151624),
            border = BorderStroke(1.dp, Color(0x4489B4FA)),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "История диалога",
                        color = Color(0xFFECEFF8),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = Color(0xFFCDD6F4))
                    }
                }
                HorizontalDivider(color = Color(0x28CDD6F4))

                if (entries.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Пока пусто", color = Color(0xFF9399B2))
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(entries) { entry ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF1D1F30))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val sp = entry.speaker.trim()
                                if (sp.isNotEmpty() && sp != "Рассказчик") {
                                    Text(
                                        text = sp,
                                        color = speakerAccentColor(sp, "common"),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = entry.text,
                                    color = Color(0xFFE4E8F5),
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp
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
private fun VnMenuOverlay(
    fastText: Boolean,
    unlockedEndings: Set<String>,
    availableDays: List<Pair<String, String>>,
    onToggleFastText: (Boolean) -> Unit,
    onJumpToDay: (String) -> Unit,
    onRestart: () -> Unit,
    onCloseGame: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD90A0B12))
            .statusBarsPadding()
            .navigationBarsPadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF151624),
            border = BorderStroke(1.dp, Color(0x4439C5BB)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Меню новеллы",
                        color = Color(0xFFECEFF8),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = Color(0xFFCDD6F4))
                    }
                }

                // Мгновенный текст
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1D1F30))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color(0xFFF5C518), modifier = Modifier.size(20.dp))
                        Column {
                            Text("Мгновенный текст", color = Color(0xFFECEFF8), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("Без анимации печати букв", color = Color(0xFF9399B2), fontSize = 12.sp)
                        }
                    }
                    Switch(checked = fastText, onCheckedChange = onToggleFastText)
                }

                // Переход к началу дня
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Начать с дня", color = Color(0xFFBAC2DE), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for ((dayKey, _) in availableDays) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF22253A),
                                border = BorderStroke(1.dp, Color(0x4489B4FA)),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onJumpToDay(dayKey) }
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Д$dayKey", color = Color(0xFFECEFF8), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }

                // Открытые концовки
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = Color(0xFFF9E2AF), modifier = Modifier.size(18.dp))
                        Text(
                            text = "Концовки (${unlockedEndings.size} / ${VnCatalog.ENDINGS.size})",
                            color = Color(0xFFBAC2DE),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    for (ending in VnCatalog.ENDINGS) {
                        val isOpen = ending.id in unlockedEndings
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isOpen) Color(0xFF21263B) else Color(0xFF191B29))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isOpen) Icons.Rounded.Check else Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = if (isOpen) Color(0xFFA6E3A1) else Color(0xFF6C7086),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isOpen) ending.title else "???",
                                color = if (isOpen) Color(0xFFECEFF8) else Color(0xFF6C7086),
                                fontSize = 13.sp,
                                fontStyle = if (isOpen) FontStyle.Normal else FontStyle.Italic
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color(0x28CDD6F4))

                // Кнопки управления
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF282236),
                        border = BorderStroke(1.dp, Color(0x66F38BA8)),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onRestart() }
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color(0xFFF38BA8), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Сначала", color = Color(0xFFF38BA8), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF1F2A33),
                        border = BorderStroke(1.dp, Color(0x6639C5BB)),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onCloseGame() }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("В плеер", color = Color(0xFF39C5BB), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VnProceduralBackground(
    bgKey: String,
    phaseState: androidx.compose.runtime.State<Float>?,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val phase = phaseState?.value ?: 0f
        val w = size.width
        val h = size.height
        val floorY = h * 0.68f

        when (bgKey) {
            "room_morning" -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF2B3552), Color(0xFF222842), Color(0xFF1A1E32))
                    ),
                    size = Size(w, floorY)
                )
                drawRect(Color(0xFF1A1B2A), Offset(0f, floorY), Size(w, h - floorY))
                // Окно с тёплым утренним светом
                val wx = w * 0.08f
                val wy = h * 0.14f
                val ww = w * 0.34f
                val wh = h * 0.28f
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFFFDE5B6), Color(0xFFE8B97E))),
                    topLeft = Offset(wx, wy),
                    size = Size(ww, wh),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = Color(0xFF3A4364),
                    topLeft = Offset(wx, wy),
                    size = Size(ww, wh),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = 6f)
                )
                drawLine(Color(0xFF3A4364), Offset(wx + ww / 2f, wy), Offset(wx + ww / 2f, wy + wh), strokeWidth = 5f)
                drawLine(Color(0xFF3A4364), Offset(wx, wy + wh / 2f), Offset(wx + ww, wy + wh / 2f), strokeWidth = 5f)
                // Постер на стене
                drawRect(Color(0xFF232946), Offset(w * 0.68f, h * 0.16f), Size(w * 0.22f, h * 0.20f))
                drawRect(Color(0xFF39C5BB), Offset(w * 0.68f, h * 0.16f), Size(w * 0.22f, h * 0.20f), style = Stroke(3f))
                drawFloorLine(w, floorY, Color(0xFF343A55))
            }

            "room_evening" -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF34223B), Color(0xFF261A30), Color(0xFF1A1424))
                    ),
                    size = Size(w, floorY)
                )
                drawRect(Color(0xFF171220), Offset(0f, floorY), Size(w, h - floorY))
                val wx = w * 0.08f
                val wy = h * 0.14f
                val ww = w * 0.34f
                val wh = h * 0.28f
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFFE65C4F), Color(0xFFF59E42))),
                    topLeft = Offset(wx, wy),
                    size = Size(ww, wh),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = Color(0xFF3E2947),
                    topLeft = Offset(wx, wy),
                    size = Size(ww, wh),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = 6f)
                )
                drawFloorLine(w, floorY, Color(0xFF472E4E))
            }

            "room_night" -> {
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFF101322), Color(0xFF14182B))),
                    size = Size(w, floorY)
                )
                drawRect(Color(0xFF0C0E18), Offset(0f, floorY), Size(w, h - floorY))
                val wx = w * 0.08f
                val wy = h * 0.14f
                val ww = w * 0.34f
                val wh = h * 0.28f
                drawRect(Color(0xFF090C18), Offset(wx, wy), Size(ww, wh))
                drawRect(Color(0xFF2E344D), Offset(wx, wy), Size(ww, wh), style = Stroke(5f))
                drawCircle(Color(0xFFF9E2AF), radius = ww * 0.11f, center = Offset(wx + ww * 0.72f, wy + wh * 0.32f))
                drawFloorLine(w, floorY, Color(0xFF22263A))
            }

            "couch" -> {
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFF1F2238), Color(0xFF17192B))),
                    size = Size(w, floorY)
                )
                drawRect(Color(0xFF121320), Offset(0f, floorY), Size(w, h - floorY))
                // Диван на заднем плане
                val cx = w * 0.10f
                val cy = floorY - h * 0.16f
                val cw = w * 0.80f
                val ch = h * 0.16f
                drawRoundRect(Color(0xFF332A42), Offset(cx, cy), Size(cw, ch), CornerRadius(18f, 18f))
                drawRoundRect(Color(0xFF4F4166), Offset(cx, cy), Size(cw, ch), CornerRadius(18f, 18f), style = Stroke(3f))
                // Подушки цветов Мику и Тето
                drawRoundRect(Color(0x5539C5BB), Offset(cx + cw * 0.08f, cy + ch * 0.2f), Size(cw * 0.16f, ch * 0.5f), CornerRadius(12f, 12f))
                drawRoundRect(Color(0x55E63956), Offset(cx + cw * 0.76f, cy + ch * 0.2f), Size(cw * 0.16f, ch * 0.5f), CornerRadius(12f, 12f))
                drawFloorLine(w, floorY, Color(0xFF2D314A))
            }

            "window" -> {
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFF161326), Color(0xFF1D1833))),
                    size = Size(w, floorY)
                )
                drawRect(Color(0xFF100E1B), Offset(0f, floorY), Size(w, h - floorY))
                // Большое панорамное окно с мягкой фиолетовой дымкой
                val wx = w * 0.12f
                val wy = h * 0.12f
                val ww = w * 0.76f
                val wh = h * 0.42f
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFF1A1538), Color(0xFF32245C))),
                    topLeft = Offset(wx, wy),
                    size = Size(ww, wh)
                )
                drawRect(Color(0xFF4E4078), Offset(wx, wy), Size(ww, wh), style = Stroke(6f))
                drawLine(Color(0xFF4E4078), Offset(wx + ww / 2f, wy), Offset(wx + ww / 2f, wy + wh), strokeWidth = 5f)
                // Плавающие огни за окном
                for (i in 0..7) {
                    val fx = wx + ww * ((i * 0.137f + phase * 0.08f) % 0.92f + 0.04f)
                    val fy = wy + wh * (0.2f + 0.6f * ((i * 0.29f) % 1f)) + sin((phase * 2f * PI + i).toDouble()).toFloat() * 8f
                    drawCircle(Color(0x55A855F7), radius = 4f + (i % 3) * 2f, center = Offset(fx, fy))
                }
                drawFloorLine(w, floorY, Color(0xFF3A3059))
            }

            "terminal" -> {
                drawRect(Color(0xFF0E131D), size = Size(w, floorY))
                drawRect(Color(0xFF0A0E16), Offset(0f, floorY), Size(w, h - floorY))
                // Два монитора с осциллограммой и логами
                val m1 = Offset(w * 0.08f, h * 0.16f)
                val ms = Size(w * 0.38f, h * 0.24f)
                drawRect(Color(0xFF080D16), m1, ms)
                drawRect(Color(0xFF39C5BB), m1, ms, style = Stroke(3f))
                val wavePath = Path()
                val steps = 28
                for (i in 0..steps) {
                    val frac = i / steps.toFloat()
                    val px = m1.x + 12f + (ms.width - 24f) * frac
                    val py = m1.y + ms.height * 0.5f + sin((frac * 10f + phase * 6.28f).toDouble()).toFloat() * (ms.height * 0.22f)
                    if (i == 0) wavePath.moveTo(px, py) else wavePath.lineTo(px, py)
                }
                drawPath(wavePath, Color(0xFF39C5BB), style = Stroke(width = 3f, cap = StrokeCap.Round))

                val m2 = Offset(w * 0.54f, h * 0.16f)
                drawRect(Color(0xFF080D16), m2, ms)
                drawRect(Color(0xFFFF7A18), m2, ms, style = Stroke(3f))
                for (row in 0..6) {
                    val ly = m2.y + 18f + row * (ms.height - 34f) / 6f
                    val lw = (ms.width - 28f) * (0.4f + 0.45f * (((row * 37) % 10) / 10f))
                    val col = if (row == 2) Color(0xFFFF7A18) else Color(0xFF74C7EC)
                    drawLine(col, Offset(m2.x + 14f, ly), Offset(m2.x + 14f + lw, ly), strokeWidth = 3f)
                }
                drawFloorLine(w, floorY, Color(0xFF263248))
            }

            "neru_corner" -> {
                drawRect(Color(0xFF151520), size = Size(w, floorY))
                drawRect(Color(0xFF0F0F18), Offset(0f, floorY), Size(w, h - floorY))
                // Стеллаж с кассетами
                drawRect(Color(0xFF1F1F30), Offset(w * 0.06f, h * 0.14f), Size(w * 0.24f, floorY - h * 0.14f))
                drawRect(Color(0xFF3C3E52), Offset(w * 0.06f, h * 0.14f), Size(w * 0.24f, floorY - h * 0.14f), style = Stroke(3f))
                // Жёлтый акцентный блик телефона
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0x44F5C518), Color.Transparent),
                        center = Offset(w * 0.72f, h * 0.44f),
                        radius = w * 0.35f
                    ),
                    radius = w * 0.35f,
                    center = Offset(w * 0.72f, h * 0.44f)
                )
                drawFloorLine(w, floorY, Color(0xFF323246))
            }

            "gacha" -> {
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFF1E1A33), Color(0xFF151326))),
                    size = Size(w, floorY)
                )
                drawRect(Color(0xFF110F1E), Offset(0f, floorY), Size(w, h - floorY))
                // Сияющий автомат гачи
                val gx = w * 0.58f
                val gy = h * 0.14f
                val gw = w * 0.32f
                val gh = floorY - gy
                drawRoundRect(Color(0xFF2B284C), Offset(gx, gy), Size(gw, gh), CornerRadius(14f, 14f))
                drawRoundRect(Color(0xFF89B4FA), Offset(gx, gy), Size(gw, gh), CornerRadius(14f, 14f), style = Stroke(3f))
                drawCircle(Color(0xFFF9E2AF), radius = gw * 0.12f, center = Offset(gx + gw * 0.35f, gy + gh * 0.32f))
                drawCircle(Color(0xFF39C5BB), radius = gw * 0.12f, center = Offset(gx + gw * 0.65f, gy + gh * 0.34f))
                drawCircle(Color(0xFFE63956), radius = gw * 0.12f, center = Offset(gx + gw * 0.50f, gy + gh * 0.45f))
                drawFloorLine(w, floorY, Color(0xFF37325C))
            }

            "glitch" -> {
                drawRect(Color(0xFF0A0812), size = Size(w, h))
                val shift = (sin(phase * 12.56f) * 18f)
                for (i in 0..14) {
                    val y = h * ((i * 0.068f + phase * 0.25f) % 1f)
                    val col = when (i % 3) {
                        0 -> Color(0x30FF0050)
                        1 -> Color(0x2800F2EA)
                        else -> Color(0x22FFFFFF)
                    }
                    drawRect(col, Offset(shift * (if (i % 2 == 0) 1f else -1f), y), Size(w, 4f + (i % 4) * 3f))
                }
            }

            "campfire" -> {
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFF0C1021), Color(0xFF1E1520), Color(0xFF2D1916))),
                    size = Size(w, h)
                )
                // Тёплое свечение костра
                val pulse = 0.92f + 0.08f * sin(phase * 6.28f * 3f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0x88FF7A18), Color(0x33E63956), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.66f),
                        radius = w * 0.65f * pulse
                    ),
                    radius = w * 0.65f * pulse,
                    center = Offset(w * 0.5f, h * 0.66f)
                )
                // Летящие вверх искры
                for (i in 0..12) {
                    val t = (phase + i * 0.083f) % 1f
                    val ex = w * (0.25f + 0.5f * ((i * 0.31f) % 1f)) + sin(t * 6.28f + i) * 18f
                    val ey = h * (0.68f - t * 0.55f)
                    drawCircle(
                        color = Color(0xFFF9E2AF).copy(alpha = (1f - t) * 0.75f),
                        radius = 2.5f + (i % 3),
                        center = Offset(ex, ey)
                    )
                }
            }

            "dark_void" -> {
                drawRect(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFF15121F), Color(0xFF050508)),
                        center = Offset(w * 0.5f, h * 0.42f),
                        radius = h * 0.65f
                    ),
                    size = Size(w, h)
                )
            }

            else -> {
                // room_day по умолчанию
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFF232946), Color(0xFF1A1E34))),
                    size = Size(w, floorY)
                )
                drawRect(Color(0xFF141624), Offset(0f, floorY), Size(w, h - floorY))
                val wx = w * 0.08f
                val wy = h * 0.14f
                val ww = w * 0.34f
                val wh = h * 0.28f
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFF8ECAE6), Color(0xFF5FA8D3))),
                    topLeft = Offset(wx, wy),
                    size = Size(ww, wh),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = Color(0xFF333B59),
                    topLeft = Offset(wx, wy),
                    size = Size(ww, wh),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = 6f)
                )
                drawLine(Color(0xFF333B59), Offset(wx + ww / 2f, wy), Offset(wx + ww / 2f, wy + wh), strokeWidth = 5f)
                drawLine(Color(0xFF333B59), Offset(wx, wy + wh / 2f), Offset(wx + ww, wy + wh / 2f), strokeWidth = 5f)
                drawFloorLine(w, floorY, Color(0xFF2D334E))
            }
        }
    }
}

private fun DrawScope.drawFloorLine(w: Float, floorY: Float, color: Color) {
    drawLine(color, Offset(0f, floorY), Offset(w, floorY), strokeWidth = 3f)
}
