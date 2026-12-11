package dev.popcat19.thorutil.trackpad

import kotlin.math.abs

internal enum class TrackpadButton(val command: String) {
    PRIMARY("click"), SECONDARY("right"), TERTIARY("middle"), EXIT("exit"),
}

internal class TrackpadTap(private val slop: Float, private val tapMs: Long = 220L) {
    private val ids = IntArray(4)
    private val startX = FloatArray(ids.size)
    private val startY = FloatArray(ids.size)
    private var count = 0
    private var downAt = 0L
    private var eligible = false
    private var lifted = false

    fun start(id: Int, x: Float, y: Float, time: Long) {
        count = 0
        downAt = time
        eligible = true
        lifted = false
        add(id, x, y)
    }

    fun add(id: Int, x: Float, y: Float) {
        if (!eligible) return
        if (lifted || count == ids.size) {
            cancel()
            return
        }
        ids[count] = id
        startX[count] = x
        startY[count] = y
        count++
    }

    fun move(id: Int, x: Float, y: Float) {
        if (!eligible) return
        for (i in 0 until count) {
            if (ids[i] == id && (abs(x - startX[i]) > slop || abs(y - startY[i]) > slop)) {
                cancel()
                return
            }
        }
    }

    fun lift() {
        lifted = true
    }

    fun finish(time: Long): TrackpadButton? {
        val click = if (eligible && time - downAt in 0..tapMs) {
            when (count) {
                2 -> TrackpadButton.SECONDARY
                3 -> TrackpadButton.TERTIARY
                4 -> TrackpadButton.EXIT
                else -> null
            }
        } else null
        cancel()
        return click
    }

    fun cancel() {
        eligible = false
    }
}
