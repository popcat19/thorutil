package dev.popcat19.thorutil.trackpad

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.view.Display
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import dev.popcat19.thorutil.feedback.Feedback

internal class FlatTrackpadCursor(private val display: Display, remembered: FlatCursorPosition.Snapshot?) {
    private val service = checkNotNull(Feedback.a11y)
    private val type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
    private val context = service.createDisplayContext(display).createWindowContext(type, null)
    private val windows = context.getSystemService(WindowManager::class.java)
    private val bounds = windows.maximumWindowMetrics.bounds
    private val rotation = display.rotation
    private val position = FlatCursorPosition(bounds.width(), bounds.height()).apply {
        if (remembered != null && remembered.width == width && remembered.height == height && remembered.rotation == rotation) {
            place(remembered.point)
        }
    }
    private val view = CursorView(context, position)
    private var shown = false

    fun processCommand(apk: String): String =
        "env CLASSPATH='${apk.replace("'", "'\\''")}' /system/bin/app_process /system/bin " +
            "${FlatMouseProcess::class.java.name} ${position.width} ${position.height}"

    fun show() {
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        val size = WindowManager.LayoutParams.MATCH_PARENT
        val params = WindowManager.LayoutParams(size, size, type, flags, PixelFormat.TRANSLUCENT).apply {
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "ThorUtil flat cursor"
        }
        windows.addView(view, params)
        shown = true
    }

    fun current(): Boolean = Feedback.a11y === service && display.isValid && display.state == Display.STATE_ON &&
        display.rotation == rotation && windows.maximumWindowMetrics.bounds == bounds

    fun move(dx: Int, dy: Int): String {
        position.move(dx, dy)
        return redraw()
    }

    fun aimSurface(
        ctx: Context,
        guideColor: Int,
        target: AbsoluteAimMap.Region,
        geometry: AimGeometry,
        mirror: TrackpadMirror?,
        tapMode: AimTapMode,
        gyroEnabled: Boolean,
        exit: () -> Unit,
        onTouchDown: (Long) -> Unit,
        tapContacts: AimTapContacts?,
        send: (String) -> Unit,
    ): AbsoluteAimView = AbsoluteAimView(
        ctx, position.width, position.height, target, geometry.bottom(tapMode), geometry.rotation, tapMode,
        gyroEnabled, rotation, guideColor, mirror,
        context.resources.displayMetrics.densityDpi, exit, onTouchDown, tapContacts,
    ) { phase, point ->
        position.place(point)
        view.invalidate()
        if (tapMode == AimTapMode.TOUCHSCREEN) {
            val slot = FlatMouseProcess.AIM_TOUCH_SLOT
            send(when (phase) {
                AimPhase.DOWN -> "touch-down $slot ${point.x} ${point.y}"
                AimPhase.MOVE -> "touch-move $slot ${point.x} ${point.y}"
                AimPhase.UP -> "touch-up $slot"
                AimPhase.HOVER -> return@AbsoluteAimView
            })
        } else if (phase != AimPhase.UP) {
            send("hover ${point.x} ${point.y}")
        }
    }

    fun snapshot() = FlatCursorPosition.Snapshot(AbsoluteAimMap.Point(position.x, position.y), position.width, position.height, rotation)

    fun aimKey(mapping: AimKeys, right: Boolean, pressed: Boolean): String {
        val state = if (pressed) "down" else "up"
        return when (mapping) {
            AimKeys.KEYBOARD -> "key-$state ${if (right) KeyEvent.KEYCODE_X else KeyEvent.KEYCODE_Z}"
            AimKeys.MOUSE -> hold(if (right) TrackpadButton.SECONDARY else TrackpadButton.PRIMARY, pressed)
            AimKeys.PASSTHROUGH -> error("Unmapped aim key")
        }
    }

    private fun redraw(): String {
        view.invalidate()
        return "hover ${position.x} ${position.y}"
    }

    fun hold(button: TrackpadButton, pressed: Boolean): String {
        val name = if (button == TrackpadButton.SECONDARY) "right" else "left"
        return "$name-${if (pressed) "down" else "up"} ${position.x} ${position.y}"
    }

    fun click(button: TrackpadButton): String = "${button.command} ${position.x} ${position.y}"

    fun scroll(horizontal: Float, vertical: Float): String = "scroll ${position.x} ${position.y} $horizontal $vertical"

    fun close() {
        if (shown) windows.removeViewImmediate(view)
        shown = false
    }
}

@SuppressLint("ViewConstructor") // Created with the session's cursor state, never inflated.
private class CursorView(ctx: Context, private val position: FlatCursorPosition) : View(ctx) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
    private val arrow = Path().apply {
        moveTo(0f, 0f)
        lineTo(0f, 17f)
        lineTo(4.7f, 12.8f)
        lineTo(8f, 19f)
        lineTo(10.5f, 17.7f)
        lineTo(7.5f, 11.9f)
        lineTo(14.3f, 11.9f)
        close()
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.translate(position.x.toFloat(), position.y.toFloat())
        canvas.scale(density, density)
        paint.color = Color.BLACK
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        canvas.drawPath(arrow, paint)
        paint.color = Color.WHITE
        paint.style = Paint.Style.FILL
        canvas.drawPath(arrow, paint)
        canvas.restore()
    }
}
