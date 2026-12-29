package com.myplayer.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import com.myplayer.app.shared.R
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal expect fun SuccessResult.vnBitmap(): ImageBitmap?

internal data class Pose(val id: String, val resource: Int, val active: Boolean, val description: String)
private data class Portrait(val pose: Pose, val bitmap: ImageBitmap, val position: Float, val widthPx: Int)
private val characters = listOf("miku", "teto", "uta", "rei", "neru")

internal fun poses(node: VnNode?, scene: VnScene): List<Pose> {
    if (node == null || scene == VnScene.Fire || scene == VnScene.Phone ||
        scene == VnScene.Sparks || scene == VnScene.Mixer) return emptyList()
    val resource = VnSpriteMapper.resolveDrawableRes(node.sprite) ?: return emptyList()
    val id = node.sprite.substringBefore('_').lowercase()
    val speaker = Pose(id, resource, true, node.speaker)
    val isSoloCouch = node.id.startsWith("d1_a5_") || node.id.startsWith("d2_a5_") ||
        node.id.startsWith("d3_eve_") || node.id.startsWith("d3_lock_")
    val duet = (id == "miku" || id == "teto") && node.day in listOf("1", "2", "3") &&
        ((node.bg == "couch" && !isSoloCouch) || node.id in listOf(
            "d1_a1_01", "d1_a1_02", "d1_a1_03", "d1_a1_04", "d1_a1_06",
            "d1_a1_08", "d1_a1_10", "d1_a1_11", "d1_a1_12", "d1_a1_15"
        ))
    if (!duet) return listOf(speaker)
    return listOf(
        if (id == "miku") speaker else Pose("miku", R.drawable.vn_miku_neutral, false, "Мику"),
        if (id == "teto") speaker else Pose("teto", R.drawable.vn_teto_neutral, false, "Тето")
    )
}

@Composable
internal fun NovelCharacters(node: VnNode?, scene: VnScene, compact: Boolean, effects: Boolean) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val width = if (compact) 460.dp else 560.dp
    val widthPx = with(density) { width.roundToPx() }
    val requested = remember(node, scene) { poses(node, scene) }

    // Не убираем предыдущую сцену до готовности обеих картинок.
    // При быстрой смене реплик produceState отменяет устаревшие запросы.
    val ready by produceState<List<Portrait>>(emptyList(), requested, width, density) {
        val previous = value
        value = coroutineScope {
            requested.mapIndexed { index, pose ->
                async {
                    val existing = previous.firstOrNull {
                        it.pose.resource == pose.resource && it.widthPx == widthPx
                    }
                    val bitmap = existing?.bitmap ?: run {
                        val request = ImageRequest.Builder(context).data(pose.resource)
                            .size(widthPx, with(density) { 960.dp.roundToPx() })
                            .scale(Scale.FIT).crossfade(false).build()
                        (context.imageLoader.execute(request) as? SuccessResult)?.vnBitmap()
                    }
                    val x = if (requested.size == 1) 0f else if (index == 0) -0.25f else 0.25f
                    bitmap?.let { Portrait(pose, it, x, widthPx) }
                }
            }.awaitAll().filterNotNull()
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        for (id in characters) {
            val portrait = ready.firstOrNull { it.pose.id == id }
            // Слой принадлежит героине, а не её месту в ряду.
            AnimatedVisibility(
                visible = portrait != null,
                enter = fadeIn(tween(if (effects) 340 else 0)) +
                    slideInVertically(tween(if (effects) 340 else 0)) { it / 42 },
                exit = fadeOut(tween(if (effects) 230 else 0))
            ) {
                // Уходящий портрет освобождается после завершения анимации.
                var last by remember { mutableStateOf(portrait) }
                if (portrait != null) SideEffect { last = portrait }
                (portrait ?: last)?.let { PortraitLayer(it, compact, effects) }
            }
        }
    }
}

@Composable
private fun PortraitLayer(portrait: Portrait, compact: Boolean, effects: Boolean) {
    val motion = tween<Float>(if (effects) 320 else 0)
    val x by animateFloatAsState(portrait.position, motion, label = "vn_position")
    val focus by animateFloatAsState(if (portrait.pose.active) 1f else 0f, motion, label = "vn_speaker")
    // Skia выдаёт null для полностью прозрачного SrcAtop, включая округление до нуля.
    val shade = (80 * (1f - focus)).toInt()
    val dim = remember(shade) {
        if (shade == 0) null else ColorFilter.tint(Color(16, 22, 50, shade), BlendMode.SrcAtop)
    }
    val maxWidth = if (compact) 460.dp else 560.dp
    val fraction = 1f - 2f * kotlin.math.abs(x)

    // Смена эмоции без просадки прозрачности: при быстрой смене реплик Crossfade
    // накладывает несколько затухающих слоёв и делает спрайт полупрозрачным (~0.34).
    var baseBitmap by remember { mutableStateOf(portrait.bitmap) }
    var incomingBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var transitionId by remember { mutableIntStateOf(0) }
    var startedTransitionId by remember { mutableIntStateOf(0) }
    val blend = remember { Animatable(1f) }

    val activeTarget = incomingBitmap ?: baseBitmap
    if (portrait.bitmap !== activeTarget) {
        if (!effects) {
            baseBitmap = portrait.bitmap
            incomingBitmap = null
            startedTransitionId = transitionId
        } else {
            val currentProgress = if (startedTransitionId == transitionId) blend.value else 0f
            val promotedBase = incomingBitmap?.takeIf { currentProgress >= 0.55f } ?: baseBitmap
            if (portrait.bitmap === promotedBase) {
                baseBitmap = promotedBase
                incomingBitmap = null
                startedTransitionId = transitionId
            } else {
                baseBitmap = promotedBase
                incomingBitmap = portrait.bitmap
                transitionId++
            }
        }
    }

    LaunchedEffect(transitionId, effects) {
        val target = incomingBitmap
        if (!effects || target == null) {
            if (target != null) {
                baseBitmap = target
                incomingBitmap = null
            }
            blend.snapTo(1f)
            startedTransitionId = transitionId
            return@LaunchedEffect
        }
        val activeId = transitionId
        blend.snapTo(0f)
        startedTransitionId = activeId
        blend.animateTo(1f, tween(180))
        if (transitionId == activeId) {
            baseBitmap = target
            incomingBitmap = null
        }
    }

    Box(
        Modifier.fillMaxSize().graphicsLayer {
            translationX = size.width * x
            transformOrigin = TransformOrigin(0.5f, 1f)
            scaleX = 0.95f + 0.05f * focus
            scaleY = scaleX
        },
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(fraction).fillMaxHeight(0.98f),
            contentAlignment = Alignment.BottomCenter
        ) {
            Image(
                bitmap = baseBitmap,
                contentDescription = if (incomingBitmap == null) portrait.pose.description else null,
                modifier = Modifier.widthIn(max = maxWidth).fillMaxSize().graphicsLayer {
                    if (incomingBitmap == null) {
                        alpha = 1f
                    } else {
                        val p = if (startedTransitionId == transitionId) blend.value else 0f
                        // Держим базу плотной, пока новая эмоция не наберёт 65%, затем мягко уводим силуэт.
                        alpha = if (p < 0.65f) 1f else ((1f - p) / 0.35f).coerceIn(0f, 1f)
                    }
                },
                colorFilter = dim,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomCenter
            )
            incomingBitmap?.let { next ->
                Image(
                    bitmap = next,
                    contentDescription = portrait.pose.description,
                    modifier = Modifier.widthIn(max = maxWidth).fillMaxSize().graphicsLayer {
                        alpha = if (startedTransitionId == transitionId) blend.value else 0f
                    },
                    colorFilter = dim,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomCenter
                )
            }
        }
    }
}
