package dev.popcat19.thorutil.trackpad

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.ViewConfiguration
import android.widget.FrameLayout
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.pmd.PmdPrompts

// Purpose: Render the playfield square and send aim positions from its primary finger.
@SuppressLint("ViewConstructor")
internal class AbsoluteAimView(
    ctx: Context,
    private val targetWidth: Int,
    private val targetHeight: Int,
    private val target: AbsoluteAimMap.Region,
    private val rotation: AimRotation,
    guideColor: Int,
    mirror: TrackpadMirror?,
    private val captureDensity: Int,
    private val exit: () -> Unit,
    private val onTouchDown: (Long) -> Unit,
    private val aim: (AimPhase, AbsoluteAimMap.Point) -> Unit,
) : FrameLayout(ctx) {
    private val contact = AbsoluteAimContact()
    private val taps = TrackpadTap(ViewConfiguration.get(ctx).scaledTouchSlop.toFloat())
    private val preview = mirror?.let { capture ->
        TextureView(ctx).apply {
            isOpaque = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                private var surface: Surface? = null

                override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                    texture.setDefaultBufferSize(targetWidth, targetHeight)
                    val output = Surface(texture)
                    surface = output
                    runCatching { capture.attach(output, targetWidth, targetHeight, captureDensity) }.onFailure {
                        TrackpadSession.reportError(ctx, "Could not display the Absolute aim mirror.")
                        exit()
                    }
                }

                override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
                    texture.setDefaultBufferSize(targetWidth, targetHeight)
                }

                override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                    capture.detach()
                    surface?.release()
                    surface = null
                    return true
                }

                override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
            }
        }
    }
    private var lastPoint: AbsoluteAimMap.Point? = null
    private var released = false
    private val dotRadius = PmdPrompts.dp(ctx, 3).toFloat()
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = guideColor }
    private val dotOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = guideColor
        style = Paint.Style.STROKE
        strokeWidth = PmdPrompts.dp(ctx, 1).coerceAtLeast(1).toFloat()
    }

    init {
        contentDescription = ctx.getString(R.string.trackpad_surface_absolute_hint)
        preview?.let { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        release()
        taps.cancel()
        if (w <= 0 || h <= 0) return
        preview?.setTransform(Matrix().apply {
            val topLeft = rotation.inverse.map(0f, 0f)
            val topRight = rotation.inverse.map(1f, 0f)
            val bottomLeft = rotation.inverse.map(0f, 1f)
            val left = target.left.toFloat() * w / targetWidth
            val top = target.top.toFloat() * h / targetHeight
            val right = (target.left + target.width).toFloat() * w / targetWidth
            val bottom = (target.top + target.height).toFloat() * h / targetHeight
            setPolyToPoly(
                floatArrayOf(left, top, right, top, left, bottom), 0,
                floatArrayOf(topLeft.x * w, topLeft.y * h, topRight.x * w, topRight.y * h, bottomLeft.x * w, bottomLeft.y * h), 0,
                3,
            )
        })
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val inset = guide.strokeWidth / 2f
        canvas.drawRect(inset, inset, width - inset, height - inset, guide)
        if (!released) return
        val point = lastPoint ?: return
        val source = rotation.inverse.map(
            (point.x - target.left).toFloat() / (target.width - 1).coerceAtLeast(1),
            (point.y - target.top).toFloat() / (target.height - 1).coerceAtLeast(1),
        )
        canvas.drawCircle(source.x * width, source.y * height, dotRadius + 1f, dotOutline)
        canvas.drawCircle(source.x * width, source.y * height, dotRadius, dot)
    }

    private fun aimAt(phase: AimPhase, x: Float, y: Float) {
        val rotated = rotation.map(x / width, y / height)
        val point = target.point(rotated.x, rotated.y)
        lastPoint = point
        aim(phase, point)
    }

    private fun release() {
        if (released) return
        lastPoint?.let { aim(AimPhase.UP, it) }
        contact.cancel()
        released = true
        invalidate()
    }

    private fun releaseAt(x: Float, y: Float) {
        aimAt(AimPhase.MOVE, x, y)
        release()
    }

    @SuppressLint("ClickableViewAccessibility") // Aim-only touch never performs a click.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return false
        taps.trackMotion(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestUnbufferedDispatch(event)
                val id = event.getPointerId(0)
                onTouchDown(event.eventTime)
                taps.start(id, event.x, event.y, event.eventTime)
                contact.start(id)
                released = false
                invalidate()
                aimAt(AimPhase.DOWN, event.x, event.y)
            }
            MotionEvent.ACTION_POINTER_DOWN -> taps.addPointer(event)
            MotionEvent.ACTION_MOVE -> for (i in 0 until event.pointerCount) {
                if (!contact.owns(event.getPointerId(i))) continue
                aimAt(AimPhase.MOVE, event.getX(i), event.getY(i))
                break
            }
            MotionEvent.ACTION_POINTER_UP -> {
                taps.lift()
                val i = event.actionIndex
                if (contact.owns(event.getPointerId(i))) releaseAt(event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_UP -> {
                if (contact.owns(event.getPointerId(0))) releaseAt(event.x, event.y)
                if (taps.finish(event.eventTime) == TrackpadButton.EXIT) exit()
            }
            MotionEvent.ACTION_CANCEL -> {
                release()
                taps.cancel()
            }
        }
        return true
    }
}
