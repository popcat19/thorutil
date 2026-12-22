package dev.popcat19.thorutil.pmd

import androidx.compose.ui.geometry.Rect

// Purpose: Navigate enabled controls by rendered row, including wrapped actions of unequal height.
internal data class RowStop<T>(val item: T, val bounds: Rect)

// PMD stratified.ts nextControl, in logical coordinates so the overlap tolerance is density-independent.
internal fun <T> rowTarget(stops: List<RowStop<T>>, current: T, direction: PmdDirection): T? {
    val origin = stops.firstOrNull { it.item == current }?.bounds ?: return null
    fun Rect.overlapsRow(other: Rect) = minOf(bottom, other.bottom) - maxOf(top, other.top) > 1f
    val candidates = stops.filter { origin.overlapsRow(it.bounds) != direction.vertical }
    fun distance(stop: RowStop<T>): Float {
        val delta = stop.bounds.center - origin.center
        return (if (direction.vertical) delta.y else delta.x) * direction.delta
    }
    val nearest = candidates.filter { distance(it) > 1f }.minByOrNull(::distance) ?: return null
    if (!direction.vertical) return nearest.item
    return candidates.filter { it == nearest || nearest.bounds.overlapsRow(it.bounds) }.minBy { it.bounds.left }.item
}
