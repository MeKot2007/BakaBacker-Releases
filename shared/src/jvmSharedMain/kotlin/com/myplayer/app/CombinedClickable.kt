package com.myplayer.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.combinedClickable as foundationCombinedClickable
import androidx.compose.ui.Modifier

/**
 * Клик и долгое нажатие. На Desktop правая кнопка мыши заменяет долгое нажатие: контекстное меню
 * трека, альбома, плейлиста и сообщения чата открывается правым кликом; на Android всё как раньше.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.combinedClickable(
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = rightClick(onLongClick) { foundationCombinedClickable(enabled = enabled, onLongClick = onLongClick, onClick = onClick) }

/** То же с явным источником взаимодействий и подсветкой нажатия. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.combinedClickable(
    interactionSource: MutableInteractionSource,
    indication: Indication?,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = rightClick(onLongClick) {
    foundationCombinedClickable(
        interactionSource = interactionSource,
        indication = indication,
        onLongClick = onLongClick,
        onClick = onClick
    )
}

private fun rightClick(onLongClick: (() -> Unit)?, base: () -> Modifier): Modifier =
    AppPlatform.current.rightClickModifier(onLongClick).then(base())
