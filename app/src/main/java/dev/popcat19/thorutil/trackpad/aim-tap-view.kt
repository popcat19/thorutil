package dev.popcat19.thorutil.trackpad

import android.annotation.SuppressLint
import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View

// Purpose: Capture independent taps below the aim square and keep their output separate from aiming.
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class AimTapView(
    ctx: Context,
    label: String,
    private val onTouchDown: (Long) -> Unit,
    private val send: (slot: Int, pressed: Boolean, x: Float, y: Float) -> Unit,
) : View(ctx) {
    private val fingers = IntArray(2) { -1 }

    init {
        contentDescription = label
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return false
        val index = event.actionIndex
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                onTouchDown(event.eventTime)
                val slot = fingers.indexOf(-1)
                if (slot >= 0) {
                    fingers[slot] = event.getPointerId(index)
                    send(slot, true, event.getX(index) / width, event.getY(index) / height)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val slot = fingers.indexOf(event.getPointerId(index))
                if (slot >= 0) release(slot)
            }
            MotionEvent.ACTION_CANCEL -> releaseAll()
        }
        return true
    }

    override fun onDetachedFromWindow() {
        releaseAll()
        super.onDetachedFromWindow()
    }

    private fun releaseAll() {
        for (slot in fingers.indices) {
            if (fingers[slot] >= 0) release(slot)
        }
    }

    private fun release(slot: Int) {
        fingers[slot] = -1
        send(slot, false, 0f, 0f)
    }
}
