package com.myplayer.app

/** Индексы видимых строк вычисляются лениво, даже когда окно непрерывно меняет ширину. */
internal fun gridRowCount(size: Int, columns: Int): Int =
    if (size == 0) 0 else (size - 1) / columns + 1

internal fun miniProgressStepMs(durationMs: Long, widthPx: Int): Long {
    if (widthPx <= 0) return 0
    // Не больше половины физического пикселя за шаг, от 8 Гц до частоты экрана.
    val step = durationMs / widthPx / 2
    return if (step < 32) 0 else step.coerceAtMost(125)
}

internal fun extendTrackSelection(selected: Set<Long>, target: Long, visible: List<AudioTrack>): Set<Long> {
    val anchor = selected.lastOrNull() ?: return setOf(target)
    val from = visible.indexOfFirst { it.id == anchor }
    val to = visible.indexOfFirst { it.id == target }
    if (from < 0 || to < 0) return selected + target
    return LinkedHashSet(selected).apply {
        for (i in minOf(from, to)..maxOf(from, to)) add(visible[i].id)
        remove(target)
        add(target)
    }
}
