package dev.popcat19.thorutil.trackpad

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.pmd.PmdPrompts

@SuppressLint("ViewConstructor") // Created with the session's display geometry, never inflated.
internal class AbsoluteAimView(
    ctx: Context,
    private val targetWidth: Int,
    private val targetHeight: Int,
    guideColor: Int,
    private val aim: (AbsoluteAimMap.Point) -> Unit,
) : View(ctx) {
    private val contact = AbsoluteAimContact()
    private var map: AbsoluteAimMap? = null
    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = guideColor
        style = Paint.Style.STROKE
        strokeWidth = PmdPrompts.dp(ctx, 1).coerceAtLeast(1).toFloat()
    }

    init {
        contentDescription = ctx.getString(R.string.trackpad_surface_absolute_hint)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        contact.cancel()
        map = if (w > 0 && h > 0) AbsoluteAimMap(w, h, targetWidth, targetHeight) else null
    }

    override fun onDraw(canvas: Canvas) {
        val area = map ?: return
        val inset = guide.strokeWidth / 2f
        canvas.drawRect(area.left + inset, area.top + inset, area.right - inset, area.bottom - inset, guide)
    }

    @SuppressLint("ClickableViewAccessibility") // Aim-only touch never performs a click.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return false
        val area = map ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                contact.start(event.getPointerId(0))
                aim(area.point(event.x, event.y))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until event.pointerCount) {
                if (!contact.owns(event.getPointerId(i))) continue
                aim(area.point(event.getX(i), event.getY(i)))
                break
            }
            MotionEvent.ACTION_POINTER_UP -> contact.lift(event.getPointerId(event.actionIndex))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> contact.cancel()
        }
        return true
    }

    fun setGuideAlpha(alpha: Int) {
        guide.alpha = alpha
        invalidate()
    }

    fun cancelGesture() = contact.cancel()
}
