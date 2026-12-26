package com.myplayer.app

import com.myplayer.app.shared.R
import androidx.compose.foundation.focusable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.runtime.key
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Window fallback when a dialog or the media shortcut layer has taken focus. */
internal object VnWindowInput {
    var handler: ((KeyEvent) -> Boolean)? = null
}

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
        "Hatsune Miku", "Хацунэ Мику" -> Color(0xFF39C5BB)
        "Kasane Teto", "Касане Тето" -> Color(0xFFFF8296)
        "Uta Utane", "Ута Утане" -> Color(0xFFD19BFF)
        "Adachi Rei", "Адачи Рей" -> Color(0xFFFF7A18)
        "Akita Neru", "Акита Неру" -> Color(0xFFF5C518)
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
    var menuConfirm by remember { mutableStateOf("") }

    val prefs = remember { context.getSharedPreferences("vn_reading", 0) }
    val readIds = remember { prefs.getStringSet("seen", emptySet()).orEmpty().toMutableSet() }
    val gallery = remember { prefs.getStringSet("gallery", emptySet()).orEmpty().toMutableSet() }
    var large by remember { mutableStateOf(prefs.getBoolean("large", false)) }
    var effects by remember { mutableStateOf(prefs.getBoolean("effects", true)) }
    var auto by remember { mutableStateOf(false) }
    var skip by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<VnScene?>(null) }

    // Фоновая загрузка сценария и автосохранения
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
                eng to (saved != null && saved.currentNodeId == eng.currentId)
            }
        }
        loaded.onSuccess {
            engine = it.first
            showMenu = it.second
            renderTick++
        }.onFailure { err ->
            loadError = err.message ?: "Не удалось загрузить сценарий новеллы"
        }
    }

    // Обновляем живые данные плеера при смене трека / темы / заряда
    LaunchedEffect(engine, telemetry) {
        val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        while (true) {
            engine?.updateTelemetry(telemetry.copy(timeText = clock.format(java.util.Date())))
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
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
    val fullText = remember(currentEngine, tick) {
        node?.let { currentEngine.formatText(it.text) } ?: "Диалог завершён."
    }
    val dayLabel = VnCatalog.DAY_LABELS[node?.day ?: "1"] ?: (node?.day ?: "День 1")
    val routeColor = routeAccentColor(node?.route ?: "common")
    val speakerName = node?.speaker?.trim().orEmpty()
    val showSpeaker = speakerName.isNotEmpty() && speakerName != "Рассказчик"
    val speakerColor = speakerAccentColor(speakerName, node?.route ?: "common")
    val scene = remember(node) { VnScene.forNode(node) }
    LaunchedEffect(scene) {
        if (gallery.add(scene.name)) prefs.edit().putStringSet("gallery", gallery.toSet()).apply()
    }

    // Эффект печатной машинки
    var revealedChars by remember(node?.id, tick) {
        mutableIntStateOf(if (fastText) fullText.length else 0)
    }
    LaunchedEffect(node?.id, tick, fastText, fullText) {
        if (fastText) {
            revealedChars = fullText.length
        } else {
            val len = fullText.length
            var idx = 0
            while (idx < len && revealedChars < len) {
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

    fun markRead() {
        if (node != null && revealedChars >= fullText.length && readIds.add(node.id)) {
            prefs.edit().putStringSet("seen", readIds.toSet()).apply()
        }
    }

    fun handleAdvanceTap() {
        if (currentEngine.currentId != node?.id || showMenu || showBacklog) return
        if (auto || skip) {
            auto = false
            skip = false
            return
        }
        if (revealedChars < fullText.length) {
            revealedChars = fullText.length
            return
        }
        if (choices.isEmpty() && currentEngine.advanceLinear()) {
            markRead()
            persistAndRefresh()
        }
    }

    LaunchedEffect(tick, auto, skip, isTextComplete, showBacklog, showMenu) {
        if (showMenu || showBacklog) {
            auto = false
            skip = false
            return@LaunchedEffect
        }
        if (!auto && !skip) return@LaunchedEffect
        if (choices.isNotEmpty() || node == null || node.next.isBlank() || (skip && node.id !in readIds)) {
            auto = false
            skip = false
            return@LaunchedEffect
        }
        if (skip) revealedChars = fullText.length
        if (!isTextComplete) return@LaunchedEffect
        delay(if (skip) 140L else 1200L + fullText.length * 52L)
        if (currentEngine.currentId == node.id && currentEngine.advanceLinear()) {
            markRead()
            persistAndRefresh()
        }
    }

    fun stepBack() {
        auto = false
        skip = false
        if (currentEngine.goBack()) persistAndRefresh()
    }

    fun navigateBack() {
        when {
            preview != null -> preview = null
            menuConfirm.isNotBlank() -> menuConfirm = ""
            showBacklog -> showBacklog = false
            else -> showMenu = !showMenu
        }
    }

    val desktopKeys = AppPlatform.current.handlesGameKeys
    BackHandler(enabled = desktopKeys || showMenu || showBacklog) { navigateBack() }
    fun novelKey(event: KeyEvent): Boolean {
        if (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed || event.isShiftPressed) return false
        val down = event.type == KeyEventType.KeyDown
        return when {
            event.key == Key.Escape -> {
                if (down) navigateBack()
                true
            }
            preview != null -> {
                if (down && (event.key == Key.Enter || event.key == Key.Spacebar)) preview = null
                true
            }
            showMenu || showBacklog -> {
                event.key == Key.Spacebar || event.key == Key.DirectionLeft || event.key == Key.DirectionRight
            }
            event.key == Key.Spacebar || event.key == Key.Enter || event.key == Key.DirectionRight -> {
                if (down) handleAdvanceTap()
                true
            }
            event.key == Key.DirectionLeft -> {
                if (down) stepBack()
                true
            }
            else -> false
        }
    }

    val currentHandler = rememberUpdatedState<(KeyEvent) -> Boolean> { event -> novelKey(event) }
    if (desktopKeys) {
        DisposableEffect(Unit) {
            val handler: (KeyEvent) -> Boolean = { currentHandler.value(it) }
            VnWindowInput.handler = handler
            onDispose {
                if (VnWindowInput.handler === handler) VnWindowInput.handler = null
            }
        }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(showMenu, showBacklog, preview) { focus.requestFocus() }
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0E0F17))
            .focusRequester(focus).onPreviewKeyEvent { currentHandler.value(it) }.focusable()
    ) {
        val isCompactPhone = maxWidth < 600.dp
        NovelBackdrop(scene, effects)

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
                dayLabel = when {
                    auto -> "Авто"
                    skip -> "Пропуск"
                    else -> dayLabel
                },
                routeColor = routeColor,
                canGoBack = currentEngine.canGoBack(),
                hasTrack = !currentTrackTitle.isNullOrBlank(),
                isPlaying = isPlaying,
                onBackStep = ::stepBack,
                onTogglePlayPause = onTogglePlayPause,
                onSkipNext = onSkipNext,
                onOpenBacklog = { showBacklog = true },
                onOpenMenu = { auto = false; skip = false; showMenu = true },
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
                NovelCharacters(node, scene, isCompactPhone, effects && !skip)
            }

            // Нижний диалоговый блок + варианты выбора
            Box(
                Modifier.align(Alignment.CenterHorizontally)
                    .animateContentSize(tween(if (effects && !skip) 260 else 0))
            ) {
                key(tick) {
                    VnDialogueBox(
                        large = large,
                        reading = auto || skip,
                        speakerName = speakerName,
                        showSpeaker = showSpeaker,
                        speakerColor = speakerColor,
                        routeColor = routeColor,
                        fullText = fullText,
                        visibleText = visibleText,
                        isTextComplete = isTextComplete,
                        isEnding = node?.day == "ending",
                        hasNextLinear = choices.isEmpty() && !node?.next.isNullOrBlank(),
                        choices = choices,
                        formatChoiceText = { currentEngine.formatText(it) },
                        onTapBox = { handleAdvanceTap() },
                        onSelectChoice = { ch ->
                            markRead()
                            currentEngine.choose(ch)
                            persistAndRefresh()
                        },
                        modifier = Modifier
                            .widthIn(max = 820.dp)
                            .fillMaxWidth()
                            .heightIn(max = this@BoxWithConstraints.maxHeight * 0.76f)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Модалка истории реплик (Backlog)
        AnimatedVisibility(
            visible = showBacklog,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(140))
        ) {
            VnBacklogOverlay(
                entries = currentEngine.backlog.toList(),
                effects = effects,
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
                confirm = menuConfirm,
                onConfirmChange = { menuConfirm = it },
                controls = {
                    VnAction("Продолжить · " + dayLabel) { showMenu = false }
                    VnReadingControls(
                        engine = currentEngine, large = large, effects = effects,
                        onLarge = { large = it; prefs.edit().putBoolean("large", it).apply() },
                        onEffects = { effects = it; prefs.edit().putBoolean("effects", it).apply() },
                        onAuto = { auto = true; skip = false; showMenu = false },
                        canSkip = node?.id in readIds && choices.isEmpty(),
                        onSkip = { skip = true; auto = false; showMenu = false },
                        onChanged = { persistAndRefresh(); showMenu = false },
                        gallery = gallery, onPreview = { preview = it }
                    )
                },
                fastText = fastText,
                unlockedEndings = currentEngine.unlockedEndings.toSet(),
                availableDays = VnCatalog.DAY_START_NODES.filter { currentEngine.canStartDay(it.second) && it.second != "start" },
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
        preview?.let { art ->
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { preview = null }, contentAlignment = Alignment.Center) {
                Image(painterResource(art.image), art.caption, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                Text("×   Закрыть", color = Color.White, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(20.dp).background(Color(0xCC111320)).padding(10.dp))
            }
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
    large: Boolean,
    reading: Boolean,
    speakerName: String,
    showSpeaker: Boolean,
    speakerColor: Color,
    routeColor: Color,
    fullText: String,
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
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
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

                // Резервируем высоту итоговой реплики (без попадания в semantics),
                // чтобы окно диалога и портрет над ним не прыгали при печати и быстром клике.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                ) {
                    Text(
                        text = fullText,
                        color = Color.Transparent,
                        fontSize = if (large) 19.sp else 16.sp,
                        lineHeight = if (large) 27.sp else 23.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clearAndSetSemantics {}
                    )
                    Text(
                        text = visibleText,
                        color = Color(0xFFEDF0FA),
                        fontSize = if (large) 19.sp else 16.sp,
                        lineHeight = if (large) 27.sp else 23.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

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
                        Column(
                            modifier = Modifier
                                .fillMaxWidth(),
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
                            text = when {
                                reading -> "Нажми, чтобы остановить Ⅱ"
                                isTextComplete -> "Нажми, чтобы продолжить ▸"
                                else -> "…"
                            },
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
    effects: Boolean,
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
                                // The extra voice exists only in the rendered log. Rewinds and saves stay intact.
                                val echo = if (effects) when (entry.nodeId) {
                                    "d3_a1_bfast_05" -> "Я тоже здесь."
                                    "d4_start" -> "Ты опять пропустил мою песню."
                                    "d5_nb_44" -> "Теперь слушай."
                                    else -> null
                                } else null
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
                                if (echo != null) {
                                    Text("00:00   ·   $echo", color = Color(0xFFFFDA70), fontStyle = FontStyle.Italic, fontSize = 14.sp)
                                }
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
    confirm: String,
    onConfirmChange: (String) -> Unit,
    controls: @Composable () -> Unit,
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
                .widthIn(max = 540.dp)
                .fillMaxWidth()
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

                controls()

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

                if (availableDays.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Вернуться к началу дня с прежними решениями", color = Color(0xFFBAC2DE), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
                                    .clickable { onConfirmChange(dayKey) }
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

                if (confirm.isNotBlank()) {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { onConfirmChange("") },
                        title = { Text("Вернуться к началу дня $confirm?") },
                        text = { Text("Автосохранение будет заменено. Ручные сохранения и открытые концовки останутся.") },
                        confirmButton = { VnAction("Начать") {
                            if (confirm == "1") onRestart() else onJumpToDay(confirm)
                            onConfirmChange("")
                        } },
                        dismissButton = { VnAction("Отмена") { onConfirmChange("") } }
                    )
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
                            .clickable { onConfirmChange("1") }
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
