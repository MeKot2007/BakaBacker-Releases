package com.myplayer.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun VnAction(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, action: () -> Unit) {
    Surface(
        modifier = modifier,
        onClick = action,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = if (enabled) Color(0xFF243247) else Color(0xFF1E2030)
    ) {
        Text(label, color = if (enabled) Color(0xFFBAF4EB) else Color(0xFF9094AB),
            fontSize = 14.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
    }
}

@Composable
internal fun VnReadingControls(
    engine: VisualNovelEngine,
    large: Boolean,
    effects: Boolean,
    onLarge: (Boolean) -> Unit,
    onEffects: (Boolean) -> Unit,
    onAuto: () -> Unit,
    canSkip: Boolean,
    onSkip: () -> Unit,
    onChanged: () -> Unit,
    gallery: Set<String>,
    onPreview: (VnScene) -> Unit
) {
    val context = LocalContext.current
    var panel by remember { mutableStateOf("") }
    val textColor = Color(0xFFCDD6F4)
    if (AppPlatform.current.platformName == "desktop") {
        Text("Пробел, Enter или → дальше    ·    ← назад    ·    Esc меню", color = textColor, fontSize = 12.sp)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VnAction("Авто", enabled = engine.visibleChoices().isEmpty(), action = onAuto)
        VnAction("Пропустить прочитанное", Modifier.weight(1f), canSkip, onSkip)
    }
    VnAction("К предыдущему выбору", Modifier.fillMaxWidth(), engine.previousChoiceIndex() >= 0) {
        if (engine.previousChoice()) onChanged()
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VnAction("Сохранения", Modifier.weight(1f)) { panel = if (panel == "slots") "" else "slots" }
        VnAction("Галерея · ${gallery.size}/${VnScene.entries.size}", Modifier.weight(1f)) {
            panel = if (panel == "gallery") "" else "gallery"
        }
    }
    if (panel == "slots") {
        var confirm by remember { mutableIntStateOf(0) }
        var notice by remember { mutableStateOf("") }
        for (i in 1..3) {
            var data by remember { mutableStateOf(VnSaveStore.load(context, i)) }
            val saved = data
            val node = saved?.let { engine.nodes[it.currentNodeId] }
            val title = node?.let { VnCatalog.DAY_LABELS[it.day] } ?: "Пусто"
            Text("$i  ·  $title   " + saved?.backlog?.lastOrNull()?.text.orEmpty().take(50),
                color = textColor, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VnAction(if (confirm == i) "Заменить?" else "Записать", Modifier.weight(1f)) {
                    if (saved != null && confirm != i) confirm = i else {
                        data = engine.exportSave().also { VnSaveStore.save(context, it, i) }
                        confirm = 0
                        notice = "Сохранено в ячейку $i"
                    }
                }
                VnAction(if (confirm == -i) "Подтвердить" else "Загрузить", Modifier.weight(1f), node != null) {
                    if (confirm != -i) confirm = -i else if (saved != null && engine.restoreSave(saved)) onChanged()
                }
            }
        }
        if (notice.isNotBlank()) Text(notice, color = textColor)
    }
    if (panel == "gallery") {
        for (pair in VnScene.entries.filter { it.name in gallery }.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (scene in pair) Column(Modifier.weight(1f).clickable { onPreview(scene) }) {
                    Image(painterResource(scene.image), scene.caption, Modifier.fillMaxWidth().aspectRatio(16f / 9),
                        contentScale = ContentScale.Crop)
                    Text(scene.caption, color = textColor, fontSize = 12.sp)
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Крупный текст", Modifier.weight(1f), color = textColor)
        Switch(large, onLarge)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Переходы и эффекты в истории", Modifier.weight(1f), color = textColor)
        Switch(effects, onEffects)
    }
}
