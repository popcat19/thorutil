package dev.popcat19.thorutil.trackpad

import android.content.Context
import android.os.SystemClock
import android.view.Display
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowManager
import dev.popcat19.thorutil.Daemon
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// Purpose: Route upper-panel contacts through the shared gesture view without covering the app.
internal class TopTrackpad(ctx: Context, display: Display, private val view: TrackpadTouchView) {
    private val rotation = display.rotation
    private val bounds = ctx.createDisplayContext(display).getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
    private val contacts = linkedMapOf<Int, Pair<Float, Float>>()
    private var downTime = 0L
    private var helper: Process? = null

    init {
        view.layout(0, 0, bounds.width(), bounds.height())
    }

    suspend fun start(ctx: Context): Process = withContext(Dispatchers.IO) {
        ProcessBuilder("su", "-c", "exec '${Daemon.binary(ctx)}' -G").redirectErrorStream(true).start().also { helper = it }
    }

    suspend fun read(process: Process) = withContext(Dispatchers.IO) {
        process.inputStream.bufferedReader().use { input ->
            val size = input.readLine()?.split(' ')?.map(String::toInt) ?: return@use
            require(size.size == 2 && size.all { it > 0 })
            while (true) {
                currentCoroutineContext().ensureActive()
                val line = input.readLine() ?: break
                val frame = linkedMapOf<Int, Pair<Float, Float>>()
                if (line.isNotBlank()) {
                    val values = line.trim().split(' ').map(String::toInt)
                    require(values.size % 3 == 0)
                    for (i in values.indices step 3) {
                        val slot = values[i]
                        require(slot in 0..31)
                        val (x, y) = topPadPoint(values[i + 1].toFloat() / size[0], values[i + 2].toFloat() / size[1], rotation)
                        frame[slot] = x * bounds.width() to y * bounds.height()
                    }
                }
                withContext(Dispatchers.Main.immediate) { update(frame) }
            }
        }
    }

    suspend fun close() = withContext(NonCancellable + Dispatchers.IO) {
        helper?.let {
            runCatching { it.outputStream.close() }
            if (!it.waitFor(750L, TimeUnit.MILLISECONDS)) it.destroyForcibly()
        }
    }

    private fun update(frame: Map<Int, Pair<Float, Float>>) {
        val now = SystemClock.uptimeMillis()
        for (id in contacts.keys.toList()) {
            val next = frame[id]
            if (next != null) contacts[id] = next else {
                val index = contacts.keys.indexOf(id)
                dispatch(if (contacts.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, index, now)
                contacts.remove(id)
            }
        }
        for ((id, point) in frame) {
            if (id in contacts) continue
            if (contacts.isEmpty()) downTime = now
            contacts[id] = point
            dispatch(if (contacts.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, contacts.size - 1, now)
        }
        if (contacts.isNotEmpty()) dispatch(MotionEvent.ACTION_MOVE, 0, now)
    }

    private fun dispatch(action: Int, index: Int, now: Long) {
        val props = contacts.keys.map { slot -> MotionEvent.PointerProperties().apply {
            id = slot
            toolType = MotionEvent.TOOL_TYPE_FINGER
        } }.toTypedArray()
        val points = contacts.values.map { point -> MotionEvent.PointerCoords().apply {
            x = point.first
            y = point.second
            pressure = 1f
        } }.toTypedArray()
        val event = MotionEvent.obtain(downTime, now, action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            contacts.size, props, points, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try {
            view.dispatchTouchEvent(event)
        } finally {
            event.recycle()
        }
    }
}

internal fun topPadPoint(x: Float, y: Float, rotation: Int): Pair<Float, Float> = when (rotation) {
    1 -> y to 1f - x
    2 -> 1f - x to 1f - y
    3 -> 1f - y to x
    else -> x to y
}
