package com.myplayer.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Общий адаптивный каркас мини-игр.
 *
 * - **Телефон**: вёрстка не меняется — шапка, HUD, поле и кнопки в одну колонку.
 * - **Планшет в альбоме** ([AdaptiveLayoutInfo.useTwoPane]): шапка, HUD и кнопки уходят
 *   в боковую колонку слева, а поле получает всю остальную площадь и держит пропорции.
 * - **Планшет в портрете**: поле центрируется и держит пропорции.
 *
 * Единое правило: игровое поле никогда не растягивается с искажением пропорций —
 * для этого используется [AdaptiveLayoutMath.fitPlayfieldDp].
 *
 * @param playfieldAspectRatio пропорция поля (ширина / высота); `null` — поле занимает
 *   всю свободную область (игра сама ограничивает доску внутри)
 * @param maxPlayfieldWidth потолок ширины поля (например, чтобы дорожки ритм-игры
 *   оставались удобными для пальцев)
 * @param contentPadding внутренние отступы каркаса (как у исходного корня игры)
 */
@Composable
fun AdaptiveGameScaffold(
    modifier: Modifier = Modifier,
    playfieldAspectRatio: Float? = null,
    maxPlayfieldWidth: Dp = Dp.Infinity,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    top: @Composable () -> Unit = {},
    controls: @Composable () -> Unit = {},
    playfield: @Composable BoxScope.() -> Unit
) {
    val adaptive = LocalAdaptiveLayout.current
    // Планшет в альбоме: шапка, HUD и кнопки уходят в боковую колонку
    val sidePanel = adaptive.useTwoPane
    // Пропорции поля держим только на планшетах: на телефоне вёрстка игр не меняется
    val keepAspectRatio = adaptive.isTabletLayout && playfieldAspectRatio != null

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (sidePanel) {
            Row(modifier = Modifier.fillMaxSize()) {
                // Боковая колонка прокручивается: на низком альбоме всё помещается
                Column(
                    modifier = Modifier
                        .width(adaptive.gameSidePanelWidth)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(contentPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = horizontalAlignment
                ) {
                    top()
                    controls()
                }
                AdaptiveGamePlayfieldArea(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    keepAspectRatio = keepAspectRatio,
                    aspectRatio = playfieldAspectRatio,
                    maxPlayfieldWidth = maxPlayfieldWidth,
                    playfield = playfield
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(contentPadding),
                horizontalAlignment = horizontalAlignment
            ) {
                top()
                AdaptiveGamePlayfieldArea(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    keepAspectRatio = keepAspectRatio,
                    aspectRatio = playfieldAspectRatio,
                    maxPlayfieldWidth = maxPlayfieldWidth,
                    playfield = playfield
                )
                controls()
            }
        }
    }
}

/**
 * Область игрового поля: на планшете вписывает поле с нужной пропорцией и центрирует его,
 * свободные бока остаются под фоном игры; иначе поле занимает всю область.
 */
@Composable
private fun AdaptiveGamePlayfieldArea(
    modifier: Modifier,
    keepAspectRatio: Boolean,
    aspectRatio: Float?,
    maxPlayfieldWidth: Dp,
    playfield: @Composable BoxScope.() -> Unit
) {
    val ratio = if (keepAspectRatio) aspectRatio else null
    if (ratio != null) {
        BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
            val fieldWidth = AdaptiveLayoutMath.fitPlayfieldDp(
                availableWidthDp = maxWidth.value,
                availableHeightDp = maxHeight.value,
                aspectRatio = ratio,
                maxWidthDp = maxPlayfieldWidth.value
            ).first
            Box(modifier = Modifier.width(fieldWidth.dp).fillMaxHeight(), content = playfield)
        }
    } else {
        // Телефонный и «без пропорции» путь: обычный Box, вёрстка игры не меняется
        Box(modifier = modifier, content = playfield)
    }
}

/**
 * Простейший вариант для Canvas-игр без колонок (Baka Sekai, Nameless Deity): весь экран игры
 * вписывается в пропорцию [aspectRatio] и центрируется, а по бокам остаётся фон игры.
 */
@Composable
fun AdaptiveGameStage(
    aspectRatio: Float,
    maxStageWidth: Dp = Dp.Infinity,
    modifier: Modifier = Modifier,
    background: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit
) {
    val adaptive = LocalAdaptiveLayout.current
    Box(modifier = modifier.fillMaxSize()) {
        background()
        if (!adaptive.isTabletLayout) {
            content()
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val stageWidth = AdaptiveLayoutMath.fitPlayfieldDp(
                    availableWidthDp = maxWidth.value,
                    availableHeightDp = maxHeight.value,
                    aspectRatio = aspectRatio,
                    maxWidthDp = maxStageWidth.value
                ).first
                Box(modifier = Modifier.width(stageWidth.dp).fillMaxHeight(), content = content)
            }
        }
    }
}
