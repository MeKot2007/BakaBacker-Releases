package com.myplayer.app

internal class CoverCachePolicy(lowRam: Boolean, memoryClassMb: Int) {
    val memoryFraction = when {
        lowRam || memoryClassMb <= 128 -> 0.16
        memoryClassMb <= 256 -> 0.20
        else -> 0.24
    }
    private val radius = if (lowRam || memoryClassMb <= 128) 1 else 2

    fun <T> adjacent(center: Int, size: Int, artAt: (Int) -> T): Set<T> {
        if (center !in 0 until size) return emptySet()
        val current = artAt(center)
        val covers = linkedSetOf<T>()
        for (distance in 1..radius) {
            if (center + distance < size) covers.add(artAt(center + distance))
            if (center >= distance) covers.add(artAt(center - distance))
        }
        covers.remove(current)
        return covers
    }
}
