package com.myplayer.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.myplayer.app.shared.R

internal enum class VnScene(val image: Int, val caption: String) {
    Morning(R.drawable.vn_scene_morning, "Первая сторона"),
    Day(R.drawable.vn_scene_day, "После полудня"),
    Evening(R.drawable.vn_scene_evening, "Последний свет"),
    Night(R.drawable.vn_scene_night, "После закрытия"),
    Window(R.drawable.vn_scene_window, "У окна"),
    Corner(R.drawable.vn_scene_corner, "За стеллажом"),
    Terminal(R.drawable.vn_scene_terminal, "Пост Рей"),
    Gacha(R.drawable.vn_scene_gacha, "Ещё одна попытка"),
    Phone(R.drawable.vn_scene_phone, "Второй наушник"),
    Mixer(R.drawable.vn_scene_mixer, "Сдвиг"),
    Sparks(R.drawable.vn_scene_sparks, "Перегрузка"),
    Broken(R.drawable.vn_scene_broken, "Лишний голос"),
    Fire(R.drawable.vn_scene_fire, "Обратная сторона");

    companion object {
        fun forNode(node: VnNode?): VnScene {
            val id = node?.id.orEmpty()
            return when {
                id in setOf("d2_a4_neru_bud_2", "d3_a1_neru_test_04") -> Phone
                id in setOf("d2_a3_01", "d3_a2_01", "d5_def_12j", "d5_def_48_08") -> Mixer
                id == "d5_rei_54" -> Sparks
                id.startsWith("d5_rei_109") && id.last() in 'c'..'h' || id == "end_rei_good" -> Fire
                (id.startsWith("d5_nb_5") && id.length >= 8) ||
                    (id.startsWith("d5_n0_5") && id.length >= 8) ||
                    id in setOf(
                        "d4_start", "d4_early_32", "d5_start",
                        "d5_nb_44", "d5_nb_46b", "d5_nb_60", "d5_nb_61",
                        "d5_n0_60", "d5_n0_61", "d5_n0_62",
                        "end_neru_d5", "end_neru_early", "end_miku_d4", "end_teto_d4", "end_uta_d4"
                    ) -> Broken
                else -> when (node?.bg) {
                    "room_morning" -> Morning
                    "room_evening" -> Evening
                    "room_night" -> Night
                    "neru_corner" -> Corner
                    "window" -> Window
                    "terminal" -> Terminal
                    "gacha" -> Gacha
                    "couch" -> if (id.contains("_eve_") || id.contains("_a5_")) Evening else Day
                    else -> Day
                }
            }
        }
    }
}

@Composable
internal fun NovelBackdrop(scene: VnScene, effects: Boolean) {
    val bgModifier = Modifier
        .fillMaxSize()
        .blur(radius = 6.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
    var baseScene by remember { mutableStateOf(scene) }
    var incomingScene by remember { mutableStateOf<VnScene?>(null) }
    var transitionId by remember { mutableIntStateOf(0) }
    var startedTransitionId by remember { mutableIntStateOf(0) }
    val blend = remember { Animatable(1f) }

    val activeTarget = incomingScene ?: baseScene
    if (scene != activeTarget) {
        if (!effects) {
            baseScene = scene
            incomingScene = null
            startedTransitionId = transitionId
        } else {
            val currentProgress = if (startedTransitionId == transitionId) blend.value else 0f
            val promotedBase = incomingScene?.takeIf { currentProgress >= 0.55f } ?: baseScene
            if (scene == promotedBase) {
                baseScene = promotedBase
                incomingScene = null
                startedTransitionId = transitionId
            } else {
                baseScene = promotedBase
                incomingScene = scene
                transitionId++
            }
        }
    }

    LaunchedEffect(transitionId, effects) {
        val target = incomingScene
        if (!effects || target == null) {
            if (target != null) {
                baseScene = target
                incomingScene = null
            }
            blend.snapTo(1f)
            startedTransitionId = transitionId
            return@LaunchedEffect
        }
        val activeId = transitionId
        blend.snapTo(0f)
        startedTransitionId = activeId
        blend.animateTo(1f, tween(320))
        if (transitionId == activeId) {
            baseScene = target
            incomingScene = null
        }
    }

    Box(Modifier.fillMaxSize()) {
        Image(painterResource(baseScene.image), null, bgModifier, contentScale = ContentScale.Crop)
        incomingScene?.let { next ->
            Image(
                painter = painterResource(next.image),
                contentDescription = null,
                modifier = bgModifier.graphicsLayer {
                    alpha = if (startedTransitionId == transitionId) blend.value else 0f
                },
                contentScale = ContentScale.Crop
            )
        }
    }
    val shade = if (effects && scene == VnScene.Broken) Color(0x80270920) else Color(0x55090A1B)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(shade, Color.Transparent, shade))))
}
