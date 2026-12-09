package dev.popcat19.thorutil.trackpad

import kotlin.math.min
import kotlin.math.roundToInt

internal class AbsoluteAimMap(
    touchWidth: Int,
    touchHeight: Int,
    private val targetWidth: Int,
    private val targetHeight: Int,
) {
    data class Point(val x: Int, val y: Int)

    private val scale = min(touchWidth.toFloat() / targetWidth, touchHeight.toFloat() / targetHeight)
    private val width = targetWidth * scale
    private val height = targetHeight * scale
    val left = (touchWidth - width) / 2f
    val top = (touchHeight - height) / 2f
    val right = left + width
    val bottom = top + height

    fun point(x: Float, y: Float): Point = Point(
        ((x - left) / width).coerceIn(0f, 1f).times(targetWidth - 1).roundToInt(),
        ((y - top) / height).coerceIn(0f, 1f).times(targetHeight - 1).roundToInt(),
    )
}

internal class AbsoluteAimContact {
    private var pointerId: Int? = null

    fun start(id: Int) {
        pointerId = id
    }

    fun owns(id: Int): Boolean = pointerId == id

    fun lift(id: Int) {
        if (owns(id)) cancel()
    }

    fun cancel() {
        pointerId = null
    }
}
