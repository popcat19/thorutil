package dev.popcat19.thorutil.trackpad

import kotlin.math.abs

// Purpose: Track relative movement and two-finger scrolling independently of tap tolerance.
internal fun trackpadVerticalScroll(delta: Float, natural: Boolean): Float =
    if (natural && delta != 0f) -delta else delta

internal class TrackpadGesture(
    private val tapSlop: Float,
    private val tapMs: Long = 220L,
    private val gain: () -> Float = { 1f },
) {
    data class Move(val x: Int, val y: Int)

    private var active = false
    private var exceededTapSlop = false
    private var downAt = 0L
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var remainderX = 0f
    private var remainderY = 0f

    fun down(x: Float, y: Float, time: Long) {
        active = true
        exceededTapSlop = false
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
        if (abs(x - startX) > tapSlop || abs(y - startY) > tapSlop) exceededTapSlop = true
        val dx = x - lastX
        val dy = y - lastY
        lastX = x
        lastY = y
        val sensitivity = gain()
        remainderX += dx * sensitivity
        remainderY += dy * sensitivity
        val stepX = remainderX.toInt()
        val stepY = remainderY.toInt()
        remainderX -= stepX
        remainderY -= stepY
        return if (stepX == 0 && stepY == 0) null else Move(stepX.coerceIn(-2048, 2048), stepY.coerceIn(-2048, 2048))
    }

    fun up(x: Float, y: Float, time: Long): Boolean {
        val click = active && !exceededTapSlop && time - downAt in 0..tapMs &&
            abs(x - startX) <= tapSlop && abs(y - startY) <= tapSlop
        cancel()
        return click
    }

    fun cancel() {
        active = false
    }
}

internal class TrackpadDrag(private val doubleTapMs: Long, private val slop: Float) {
    private var armedAt: Long? = null
    private var x = 0f
    private var y = 0f
    var active = false
        private set

    fun arm(x: Float, y: Float, time: Long) {
        this.x = x
        this.y = y
        armedAt = time
    }

    fun down(x: Float, y: Float, time: Long): Boolean {
        active = armedAt?.let { time - it in 0..doubleTapMs && abs(x - this.x) <= slop && abs(y - this.y) <= slop } == true
        armedAt = null
        return active
    }

    fun cancel(): Boolean {
        val wasActive = active
        active = false
        armedAt = null
        return wasActive
    }
}

internal class TrackpadScroll(
    private val pixelsPerStep: Float,
    private val wholeSteps: Boolean,
) {
    data class Wheel(val horizontal: Float, val vertical: Float)

    private var tracking = false
    private var lastX = 0f
    private var lastY = 0f
    private var remainderX = 0f
    private var remainderY = 0f

    fun start(x: Float, y: Float) {
        tracking = true
        lastX = x
        lastY = y
        remainderX = 0f
        remainderY = 0f
    }

    fun move(x: Float, y: Float): Wheel? {
        if (!tracking) return null
        // Android adds HSCROLL and subtracts VSCROLL from the content offset.
        val dx = lastX - x
        val dy = y - lastY
        lastX = x
        lastY = y
        val horizontal: Float
        val vertical: Float
        if (wholeSteps) {
            remainderX += dx
            remainderY += dy
            horizontal = (remainderX / pixelsPerStep).toInt().toFloat()
            vertical = (remainderY / pixelsPerStep).toInt().toFloat()
            remainderX -= horizontal * pixelsPerStep
            remainderY -= vertical * pixelsPerStep
        } else {
            horizontal = dx / pixelsPerStep
            vertical = dy / pixelsPerStep
        }
        if (horizontal == 0f && vertical == 0f) return null
        return Wheel(horizontal.coerceIn(-32f, 32f), vertical.coerceIn(-32f, 32f))
    }

    fun cancel() {
        tracking = false
    }
}
