package dev.popcat19.thorutil.trackpad

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.ViewConfiguration
import android.widget.FrameLayout
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.pmd.PmdPrompts

// Purpose: Draw the rotated aim foreground and route touches against it.
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class AbsoluteAimView(
    ctx: Context,
    private val targetWidth: Int,
    private val targetHeight: Int,
    private val target: AbsoluteAimMap.Region,
    private val geometry: AimGeometry,
    private val tapMode: AimTapMode,
    private val leftHanded: Boolean,
    gyroEnabled: Boolean,
    private val dualAim: Boolean,
    gyroRotation: Int,
    guideColor: Int,
    mirror: TrackpadMirror?,
    private val captureDensity: Int,
    private val exit: () -> Unit,
    private val onTouchDown: (Long) -> Unit,
    private val tapContacts: AimTapContacts?,
    private val aim: (AimPhase, AbsoluteAimMap.Point) -> Unit,
) : FrameLayout(ctx) {
    private val contact = AbsoluteAimContact(if (dualAim) 2 else 1)
    private val exitGesture = TrackpadTap(ViewConfiguration.get(ctx).scaledTouchSlop.toFloat())
    private val foreground = FrameLayout(ctx)
    private val aimPosition = AimPosition()
    private var areas = geometry.bottomAreas(2, 2, tapMode, dualAim, leftHanded, target.width.toFloat() / target.height)
    private var aiming = false
    private var dotPosition: AbsoluteAimMap.Fraction? = null
    private var lastPoint: AbsoluteAimMap.Point? = null
    private val gyro = if (gyroEnabled) AimGyro(ctx, gyroRotation, ::onGyro) else null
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
    private val previewMatrix = Matrix()
    private val previewSource = RectF()
    private val previewDestination = RectF()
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
        addView(foreground, LayoutParams(1, 1))
        preview?.let { foreground.addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        gyro?.start()
    }

    override fun onDetachedFromWindow() {
        gyro?.stop()
        cancelTouches()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        if (width >= 2 && height > 0) {
            areas = geometry.bottomAreas(width, height, tapMode, dualAim, leftHanded, target.width.toFloat() / target.height)
            val region = areas.first().region
            // At some angles the unrotated rectangle can extend beyond its parent's bounds.
            foreground.measure(
                MeasureSpec.makeMeasureSpec(region.width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(region.height, MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val primary = areas.first()
        val region = primary.region
        foreground.rotation = primary.rotation.foregroundDegrees
        foreground.layout(region.left, region.top, region.left + region.width, region.top + region.height)
        if (preview != null) {
            val w = region.width.toFloat()
            val h = region.height.toFloat()
            previewSource.set(
                target.left * w / targetWidth,
                target.top * h / targetHeight,
                (target.left + target.width) * w / targetWidth,
                (target.top + target.height) * h / targetHeight,
            )
            previewDestination.set(0f, 0f, w, h)
            previewMatrix.setRectToRect(previewSource, previewDestination, Matrix.ScaleToFit.FILL)
            preview.setTransform(previewMatrix)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        for (area in areas) {
            val box = area.region
            val checkpoint = canvas.save()
            canvas.translate(box.left.toFloat(), box.top.toFloat())
            canvas.rotate(area.rotation.foregroundDegrees, box.width / 2f, box.height / 2f)
            val inset = guide.strokeWidth / 2f
            canvas.drawRect(inset, inset, box.width - inset, box.height - inset, guide)
            if (!aiming) dotPosition?.let { point ->
                val x = point.x * box.width
                val y = point.y * box.height
                canvas.drawCircle(x, y, dotRadius + 1f, dotOutline)
                canvas.drawCircle(x, y, dotRadius, dot)
            }
            canvas.restoreToCount(checkpoint)
        }
    }

    private fun updateAim(phase: AimPhase, position: AbsoluteAimMap.Fraction) {
        val point = target.point(position.x, position.y)
        val changed = point != lastPoint
        lastPoint = point
        dotPosition = position
        if (!aiming) invalidate()
        if (changed || phase == AimPhase.DOWN) aim(phase, point)
    }

    private fun onGyro(dx: Float, dy: Float) {
        if (lastPoint == null) return
        updateAim(if (aiming) AimPhase.MOVE else AimPhase.HOVER, aimPosition.nudge(dx * 0.7f, dy * 0.7f))
    }

    fun moveWithStick(dx: Int, dy: Int): Boolean {
        if (!aiming) return false
        updateAim(AimPhase.MOVE, aimPosition.nudge(dx.toFloat() / target.width, dy.toFloat() / target.height))
        return true
    }

    fun syncCursor(point: AbsoluteAimMap.Point) {
        val local = AbsoluteAimMap.Fraction(
            (point.x - target.left).toFloat() / (target.width - 1).coerceAtLeast(1),
            (point.y - target.top).toFloat() / (target.height - 1).coerceAtLeast(1),
        )
        if (local.x in 0f..1f && local.y in 0f..1f) {
            lastPoint = point
            dotPosition = aimPosition.anchor(local)
        } else {
            lastPoint = null
            dotPosition = null
        }
        invalidate()
    }

    private fun press(event: MotionEvent) {
        val index = event.actionIndex
        val id = event.getPointerId(index)
        val x = event.getX(index)
        val y = event.getY(index)
        onTouchDown(event.eventTime)
        val area = areaAt(x, y)
        if (area >= 0) {
            follow(event)
            joinAim(event, id, area)
        } else {
            contact.canEnter(id, area)
            tapContacts?.press(id, x / width, y / height)
        }
    }

    private fun areaAt(x: Float, y: Float) = areas.indexOfFirst { it.contains(it.local(x, y)) }

    private fun center(event: MotionEvent) = contact.center { id, area ->
        val index = event.findPointerIndex(id)
        if (index < 0) null else areas[area].local(event.getX(index), event.getY(index))
    }

    private fun joinAim(event: MotionEvent, id: Int, area: Int): Boolean {
        if (!contact.start(id, area)) return false
        tapContacts?.lift(id)
        val point = checkNotNull(center(event))
        if (aiming) {
            aimPosition.rebase(point)
        } else {
            aiming = true
            gyro?.reanchor()
            updateAim(AimPhase.DOWN, aimPosition.anchor(point))
            invalidate()
        }
        return true
    }

    private fun follow(event: MotionEvent) {
        center(event)?.let { updateAim(AimPhase.MOVE, aimPosition.follow(it)) }
    }

    private fun move(event: MotionEvent) {
        follow(event)
        for (i in 0 until event.pointerCount) {
            val id = event.getPointerId(i)
            if (contact.owns(id)) continue
            val area = areaAt(event.getX(i), event.getY(i))
            if (contact.canEnter(id, area) && joinAim(event, id, area)) exitGesture.cancel()
        }
    }

    private fun lift(event: MotionEvent) {
        val id = event.getPointerId(event.actionIndex)
        if (contact.owns(id)) {
            follow(event)
            contact.lift(id)
            if (contact.empty) releaseAim()
            else center(event)?.let(aimPosition::rebase)
        } else contact.lift(id)
        tapContacts?.lift(id)
    }

    private fun releaseAim() {
        if (!aiming) return
        aiming = false
        lastPoint?.let { aim(AimPhase.UP, it) }
        invalidate()
    }

    private fun cancelTouches() {
        releaseAim()
        contact.cancel()
        tapContacts?.cancel()
        exitGesture.cancel()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return false
        exitGesture.trackMotion(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestUnbufferedDispatch(event)
                exitGesture.start(event.getPointerId(0), event.x, event.y, event.eventTime)
                press(event)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                exitGesture.addPointer(event)
                press(event)
            }
            MotionEvent.ACTION_MOVE -> move(event)
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                exitGesture.lift()
                lift(event)
                if (event.actionMasked == MotionEvent.ACTION_UP && exitGesture.finish(event.eventTime) == TrackpadButton.EXIT) exit()
            }
            MotionEvent.ACTION_CANCEL -> cancelTouches()
        }
        return true
    }
}
