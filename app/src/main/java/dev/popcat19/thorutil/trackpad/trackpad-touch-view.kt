package dev.popcat19.thorutil.trackpad

import android.annotation.SuppressLint
import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.pmd.PmdPrompts

// Purpose: Turn bottom-screen touch into relative movement, scrolling, and clicks.
@SuppressLint("ViewConstructor")
internal class TrackpadTouchView(
    ctx: Context,
    private val move: (Int, Int) -> Unit,
    private val click: (TrackpadButton) -> Unit,
    wholeScrollSteps: Boolean,
    private val scroll: (Float, Float) -> Unit,
    private val hold: (Boolean) -> Unit,
) : View(ctx) {
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private var gain = 1f
    private val gesture = TrackpadGesture(trackpadPointerSlop(slop)) { gain }
    private val taps = TrackpadTap(slop)
    private val wheel = TrackpadScroll(PmdPrompts.dp(ctx, 48).coerceAtLeast(1).toFloat(), wholeScrollSteps, slop)
    private val corner = PmdPrompts.dp(ctx, 64)
    private var cornerDown = false
    private val drag = TrackpadDrag(ViewConfiguration.getDoubleTapTimeout().toLong(), slop)

    init {
        contentDescription = ctx.getString(R.string.trackpad_surface_hint)
        isClickable = true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return false
        taps.trackMotion(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gain = Prefs.trackpadSensitivity(context) / 100f
                cornerDown = inCorner(event.x, event.y)
                if (drag.down(event.x, event.y, event.eventTime)) hold(true)
                wheel.cancel()
                taps.start(event.getPointerId(0), event.x, event.y, event.eventTime)
                gesture.down(event.x, event.y, event.eventTime)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                releaseDrag()
                gesture.cancel()
                taps.addPointer(event)
                wheel.cancel()
                if (event.pointerCount == 2) wheel.start(centerX(event), centerY(event))
            }
            MotionEvent.ACTION_MOVE -> when (event.pointerCount) {
                1 -> moveTo(event)
                2 -> scrollToCenter(event)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount == 2) scrollToCenter(event)
                taps.lift()
                wheel.cancel()
            }
            MotionEvent.ACTION_UP -> {
                wheel.cancel()
                moveTo(event)
                val tapped = gesture.up(event.x, event.y, event.eventTime)
                if (drag.active) releaseDrag()
                else if (tapped) {
                    if (cornerDown && inCorner(event.x, event.y)) click(TrackpadButton.SECONDARY)
                    else {
                        if (!cornerDown) drag.arm(event.x, event.y, event.eventTime)
                        performClick()
                    }
                }
                taps.finish(event.eventTime)?.let(click)
            }
            MotionEvent.ACTION_CANCEL -> {
                releaseDrag()
                wheel.cancel()
                gesture.cancel()
                taps.cancel()
            }
        }
        return true
    }

    private fun releaseDrag() {
        if (drag.cancel()) hold(false)
    }

    private fun moveTo(event: MotionEvent) {
        gesture.move(event.x, event.y)?.let { move(it.x, it.y) }
    }

    private fun inCorner(x: Float, y: Float) = x >= width - corner && y >= height - corner

    private fun centerX(event: MotionEvent) = (event.getX(0) + event.getX(1)) / 2f

    private fun centerY(event: MotionEvent) = (event.getY(0) + event.getY(1)) / 2f

    private fun scrollToCenter(event: MotionEvent) {
        wheel.move(centerX(event), centerY(event))?.let {
            taps.cancel()
            scroll(it.horizontal, it.vertical)
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        click(TrackpadButton.PRIMARY)
        return true
    }
}

internal fun TrackpadTap.trackMotion(event: MotionEvent) {
    for (i in 0 until event.pointerCount) {
        val id = event.getPointerId(i)
        for (h in 0 until event.historySize) move(id, event.getHistoricalX(i, h), event.getHistoricalY(i, h))
        move(id, event.getX(i), event.getY(i))
    }
}

internal fun TrackpadTap.addPointer(event: MotionEvent) {
    val i = event.actionIndex
    add(event.getPointerId(i), event.getX(i), event.getY(i))
}
