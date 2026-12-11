package dev.popcat19.thorutil.trackpad

import kotlin.math.roundToInt

// Purpose: Size the bottom aim and tap areas and map them to top-display regions.
internal object AbsoluteAimMap {
    data class Point(val x: Int, val y: Int)

    data class Region(val left: Int, val top: Int, val width: Int, val height: Int) {
        fun point(x: Float, y: Float) = Point(
            left + x.coerceIn(0f, 1f).times(width - 1).roundToInt(),
            top + y.coerceIn(0f, 1f).times(height - 1).roundToInt(),
        )
    }

    data class Placement(val width: Int, val height: Int, val x: Int = 50, val y: Int = 50) {
        fun square(displayWidth: Int, displayHeight: Int): Region {
            val side = pixels(minOf(displayWidth, displayHeight), width)
            return place(displayWidth, displayHeight, side, side)
        }

        fun rectangle(displayWidth: Int, displayHeight: Int): Region =
            place(displayWidth, displayHeight, pixels(displayWidth, width), pixels(displayHeight, height))

        private fun place(displayWidth: Int, displayHeight: Int, width: Int, height: Int) = Region(
            pixels(displayWidth - width, x, minimum = 0),
            pixels(displayHeight - height, y, minimum = 0),
            width, height,
        )
    }

    data class BottomLayout(val aim: Region, val taps: Region? = null)

    fun bottomLayout(width: Int, height: Int, placement: Placement, buttonsOnly: Boolean): BottomLayout {
        if (buttonsOnly) return BottomLayout(placement.rectangle(width, height))
        val aimLimit = pixels(height, 80).coerceAtMost(height - 1)
        val side = minOf(width, pixels(height, placement.width.coerceAtMost(80)), aimLimit)
        val aim = Region(pixels(width - side, placement.x, 0), pixels(aimLimit - side, placement.y, 0), side, side)
        val stripTop = aim.top + side
        return BottomLayout(aim, Region(0, stripTop, width, height - stripTop))
    }

    private fun pixels(size: Int, percent: Int, minimum: Int = 1) =
        (size.toDouble() * percent.coerceIn(0, 100) / 100).roundToInt().coerceAtLeast(minimum)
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
