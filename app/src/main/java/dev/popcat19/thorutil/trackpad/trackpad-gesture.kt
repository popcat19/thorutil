package dev.popcat19.thorutil.trackpad

import kotlin.math.abs

internal class TrackpadGesture(private val slop: Float, private val tapMs: Long = 220L) {
    data class Move(val x: Int, val y: Int)

    private var active = false
    private var moved = false
    private var downAt = 0L
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var remainderX = 0f
    private var remainderY = 0f

    fun down(x: Float, y: Float, time: Long) {
        active = true
        moved = false
        downAt = time
        startX = x
        startY = y
        lastX = x
        lastY = y
        remainderX = 0f
        remainderY = 0f
    }

    fun move(x: Float, y: Float): Move? {
        if (!active) return null
        val dx = x - lastX
        val dy = y - lastY
        lastX = x
        lastY = y
        if (!moved && abs(x - startX) <= slop && abs(y - startY) <= slop) return null
        moved = true
        remainderX += dx
        remainderY += dy
        val stepX = remainderX.toInt()
        val stepY = remainderY.toInt()
        remainderX -= stepX
        remainderY -= stepY
        return if (stepX == 0 && stepY == 0) null else Move(stepX.coerceIn(-2048, 2048), stepY.coerceIn(-2048, 2048))
    }

    fun up(x: Float, y: Float, time: Long): Boolean {
        val click = active && !moved && time - downAt in 0..tapMs &&
            abs(x - startX) <= slop && abs(y - startY) <= slop
        cancel()
        return click
    }

    fun cancel() {
        active = false
    }
}
