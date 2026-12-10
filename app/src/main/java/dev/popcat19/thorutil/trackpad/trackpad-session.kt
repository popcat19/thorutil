package dev.popcat19.thorutil.trackpad

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import dev.popcat19.thorutil.Daemon
import dev.popcat19.thorutil.MouseTrackpadConflict
import dev.popcat19.thorutil.PinMode
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Priv
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdColor
import dev.popcat19.thorutil.pmd.PmdFonts
import dev.popcat19.thorutil.pmd.PmdPalette
import dev.popcat19.thorutil.pmd.PmdPrompts
import dev.popcat19.thorutil.pmd.PmdPrompts.noFocus
import dev.popcat19.thorutil.recents.RecentsOverlay
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "ThorUtil/Trackpad"
private const val DESKTOP_MODE = "force_desktop_mode_on_external_displays"

internal object TrackpadSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    var active by mutableStateOf(false)
        private set
    var starting by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun toggleFromShortcut(context: Context) {
        val ctx = context.applicationContext
        scope.launch {
            when {
                active -> stop()
                starting -> Feedback.message(ctx, "Trackpad is starting.", AynActions.TOP)
                else -> start(
                    ctx, PmdColor.resolve(ctx), flat = Feedback.a11y != null, absolute = false,
                    fromShortcut = true,
                    onStartupError = { reason -> Feedback.message(ctx, reason, AynActions.TOP) },
                )
            }
        }
    }

    fun start(
        context: Context,
        palette: PmdPalette,
        flat: Boolean = Feedback.a11y != null,
    ) = start(context, palette, flat, absolute = false)

    fun startAbsolute(context: Context, palette: PmdPalette) = start(context, palette, flat = true, absolute = true)

    private fun start(
        context: Context,
        palette: PmdPalette,
        flat: Boolean,
        absolute: Boolean,
        fromShortcut: Boolean = false,
        onStartupError: ((String) -> Unit)? = null,
    ) {
        if (job != null) return
        val ctx = context.applicationContext
        fun failStartup(reason: String) {
            error = reason
            onStartupError?.invoke(reason)
        }
        error = null
        if (!Settings.canDrawOverlays(ctx)) {
            failStartup("Allow ThorUtil to display over other apps first.")
            return
        }
        if (flat && Feedback.a11y == null) {
            failStartup("Enable ThorUtil accessibility to use the flat cursor.")
            return
        }
        starting = true
        job = scope.launch(start = CoroutineStart.LAZY) {
            var process: Process? = null
            var surface: TrackpadSurface? = null
            var cursor: FlatTrackpadCursor? = null
            var monitor: Job? = null
            val commands = Channel<String>(capacity = if (absolute) Channel.CONFLATED else 32)
            val navigation = if (flat) null else Channel<Int>(capacity = 8)
            var navigationJob: Job? = null
            var writerJob: Job? = null
            var helperReady = false
            try {
                val status = withContext(Dispatchers.IO) {
                    if (!Priv.rootReady()) return@withContext "Trackpad requires root."
                    when (Daemon.trackpadConflict()) {
                        MouseTrackpadConflict.LEGACY_DAEMON -> return@withContext "Stop or restart the older Mouse Emu daemon before starting Trackpad."
                        MouseTrackpadConflict.ACTIVE_OR_RESUMING -> return@withContext "Turn off Mouse Emu before starting Trackpad."
                        null -> Unit
                    }
                    when {
                        Settings.Global.getInt(ctx.contentResolver, DESKTOP_MODE, 0) != 0 ->
                            "Turn off external display desktop mode before starting Trackpad."
                        else -> null
                    }
                }
                if (status != null) {
                    failStartup(status)
                    return@launch
                }
                val flatCursor = if (flat) {
                    val top = ctx.getSystemService(DisplayManager::class.java).getDisplay(AynActions.TOP)
                    if (top?.state != Display.STATE_ON) {
                        failStartup("The top display is unavailable.")
                        return@launch
                    }
                    FlatTrackpadCursor(top).also { cursor = it }
                } else null
                val args = flatCursor?.processArgs(ctx.applicationInfo.sourceDir)
                    ?: listOf("su", "-c", "exec '${Daemon.binary(ctx)}' -P")
                val ready = withContext(Dispatchers.IO) {
                    val proc = ProcessBuilder(args).redirectErrorStream(true).start()
                    process = proc
                    withTimeoutOrNull(4000L) { awaitReady(proc, proc.inputStream) } == true
                }
                helperReady = ready
                if (!ready) {
                    failStartup(
                        if (flat) "Could not start the flat cursor. Try Start standard pointer in Trackpad settings."
                        else "Could not start the virtual mouse.",
                    )
                    return@launch
                }
                val proc = checkNotNull(process)
                val aimSurface: ((Context) -> AbsoluteAimView)? = if (absolute) {
                    val target = checkNotNull(flatCursor)
                    val create: (Context) -> AbsoluteAimView = { wc ->
                        target.aimSurface(wc, palette.base04Argb) { commands.trySend(it) }
                    }
                    create
                } else null
                val pad = TrackpadSurface(ctx, palette, aimSurface, onExit = ::stop, move = { dx, dy ->
                    commands.trySend(flatCursor?.move(dx, dy) ?: "move $dx $dy")
                }, click = { button ->
                    val navigationKey = when (button) {
                        TrackpadButton.BACK -> KeyEvent.KEYCODE_BACK
                        TrackpadButton.FORWARD -> KeyEvent.KEYCODE_FORWARD
                        else -> null
                    }
                    if (navigation != null && navigationKey != null) navigation.trySend(navigationKey)
                    else commands.trySend(flatCursor?.click(button) ?: button.command)
                }, wholeScrollSteps = flatCursor == null, scroll = { horizontal, vertical ->
                    commands.trySend(flatCursor?.scroll(horizontal, vertical) ?: "scroll ${horizontal.toInt()} ${vertical.toInt()}")
                })
                surface = pad
                if (!pad.show()) {
                    val locked = ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked
                    failStartup(if (locked) "Unlock the device to start Trackpad." else "The bottom display is unavailable.")
                    return@launch
                }
                flatCursor?.show()
                if (fromShortcut) RecentsOverlay.dismissOnDisplay(AynActions.BOTTOM)
                active = true
                starting = false
                monitor = launch {
                    while (proc.isAlive && (flatCursor == null || flatCursor.current())) delay(250L)
                    error = if (proc.isAlive) "Top display changed. Restart Trackpad." else "Trackpad disconnected."
                    stop()
                }
                if (navigation != null) {
                    navigationJob = launch(Dispatchers.IO) {
                        for (keyCode in navigation) {
                            ensureActive()
                            sendNavigationKey(keyCode)
                        }
                    }
                }
                writerJob = launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val writer = proc.outputStream.bufferedWriter()
                            for (command in commands) {
                                ensureActive()
                                writer.write(command)
                                writer.newLine()
                                writer.flush()
                            }
                        }
                    } catch (e: IOException) {
                        Log.w(TAG, "Trackpad input writer disconnected", e)
                        error = "Trackpad disconnected."
                    }
                }
                writerJob.join()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Trackpad session failed (flat=$flat)", e)
                if (active) error = "Trackpad disconnected." else failStartup("Could not start Trackpad.")
            } finally {
                try {
                    monitor?.cancel()
                    navigation?.cancel()
                    navigationJob?.cancel()
                    commands.cancel()
                    writerJob?.cancel()
                    runCatching { surface?.close() }.onFailure { Log.w(TAG, "Could not close touch overlay", it) }
                    runCatching { cursor?.close() }.onFailure { Log.w(TAG, "Could not close cursor overlay", it) }
                    withContext(NonCancellable + Dispatchers.IO) {
                        navigationJob?.join()
                        writerJob?.join()
                        process?.let { proc ->
                            runCatching { proc.outputStream.close() }
                            if (!helperReady) {
                                stopUnreadyProcess(proc)
                            } else if (flat) {
                                // EOF lets the helper finish the commands already sent and exit through su.
                                proc.waitFor()
                            } else {
                                proc.destroy()
                            }
                        }
                    }
                } finally {
                    // Returning from the IO dispatcher can throw on cancellation even after cleanup ran.
                    job = null
                    active = false
                    starting = false
                }
            }
        }
        job?.start()
    }

    fun stop() {
        job?.cancel()
    }

    private suspend fun awaitReady(process: Process, reply: InputStream): Boolean {
        for (character in "ready\n") {
            while (reply.available() == 0) {
                if (!process.isAlive) return false
                delay(20L)
            }
            if (reply.read() != character.code) return false
        }
        return true
    }

    private fun stopUnreadyProcess(process: Process) {
        if (process.waitFor(250L, TimeUnit.MILLISECONDS)) return
        process.destroyForcibly()
        if (!process.waitFor(1000L, TimeUnit.MILLISECONDS)) {
            Log.w(TAG, "Trackpad launch process did not exit after forced termination")
        }
    }

    private suspend fun sendNavigationKey(keyCode: Int) {
        val command = """
            printf 'ready\n' || exit 1
            IFS= read -r request && [ "${'$'}request" = go ] || exit 1
            exec /system/bin/cmd input mouse -d ${AynActions.TOP} keyevent $keyCode >/dev/null
        """.trimIndent()
        try {
            val process = ProcessBuilder("su", "-c", command)
                .redirectError(File("/dev/null"))
                .start()
            var authorized = false
            try {
                if (withTimeoutOrNull(4000L) { awaitReady(process, process.inputStream) } != true) {
                    Log.w(TAG, "Trackpad navigation launch did not become ready (key=$keyCode)")
                    return
                }
                currentCoroutineContext().ensureActive()
                // A write failure can follow delivery of the full token. Wait for cmd in that case too.
                authorized = true
                process.outputStream.write("go\n".toByteArray())
                process.outputStream.flush()
            } finally {
                runCatching { process.outputStream.close() }
                if (authorized) {
                    val exitCode = process.waitFor()
                    if (exitCode != 0) Log.w(TAG, "Trackpad navigation failed (key=$keyCode, exit=$exitCode)")
                } else {
                    stopUnreadyProcess(process)
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Could not send trackpad navigation key $keyCode", e)
        }
    }
}

private class TrackpadSurface(
    private val ctx: Context,
    private val palette: PmdPalette,
    private val aimSurface: ((Context) -> AbsoluteAimView)?,
    private val onExit: () -> Unit,
    private val move: (Int, Int) -> Unit,
    private val click: (TrackpadButton) -> Unit,
    private val wholeScrollSteps: Boolean,
    private val scroll: (Float, Float) -> Unit,
) {
    private val displays = ctx.getSystemService(DisplayManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var layout: View? = null
    private var registered = false
    private val pointerRouting = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            if (Settings.Global.getInt(ctx.contentResolver, DESKTOP_MODE, 0) != 0) onExit()
        }
    }
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onExit()
    }
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == AynActions.BOTTOM && displays.getDisplay(displayId)?.state != Display.STATE_ON) onExit()
        }
        override fun onDisplayRemoved(displayId: Int) {
            if (displayId == AynActions.BOTTOM) onExit()
        }
    }

    fun show(): Boolean {
        val display = displays.getDisplay(AynActions.BOTTOM) ?: return false
        if (display.state != Display.STATE_ON || ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return false
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val wc = ctx.createDisplayContext(display).createWindowContext(type, null)
        val wm = wc.getSystemService(WindowManager::class.java)
        val full = WindowManager.LayoutParams.MATCH_PARENT
        val params = WindowManager.LayoutParams(
            full, full, type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
        ).apply {
            title = "ThorUtil Trackpad"
            gravity = Gravity.TOP
        }
        val aim = aimSurface?.invoke(wc)
        val relative = if (aim == null) TrackpadTouchView(wc, move, click, wholeScrollSteps, scroll) else null
        val touch = aim ?: checkNotNull(relative)
        val title = if (aim == null) R.string.trackpad_surface_title else R.string.trackpad_surface_absolute_title
        val resume = if (aim == null) R.string.trackpad_surface_resume else R.string.trackpad_surface_absolute_resume
        val pad = PmdPrompts.dp(wc, 12)
        val vertical = PmdPrompts.dp(wc, 4)
        val navigation = if (relative != null) LinearLayout(wc).apply {
            setBackgroundColor(palette.base01Argb)
            setPaddingRelative(pad, 0, pad, vertical)
            addView(overlayButton(wc, PmdButtonStyle.STANDARD).apply {
                setText(R.string.trackpad_surface_back)
                setOnClickListener { click(TrackpadButton.BACK) }
            })
            addAction(overlayButton(wc, PmdButtonStyle.STANDARD).apply {
                setText(R.string.trackpad_surface_forward)
                setOnClickListener { click(TrackpadButton.FORWARD) }
            })
        } else null
        val content = LinearLayout(wc).apply content@{
            orientation = LinearLayout.VERTICAL
            val header = LinearLayout(wc).apply {
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(palette.base01Argb)
                val label = TextView(wc).apply {
                    setText(title)
                    setTextColor(palette.base06Argb)
                    typeface = PmdFonts.fredokaTypeface(wc, 600)
                    textSize = 16f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val opacity = overlayButton(wc, PmdButtonStyle.STANDARD).apply {
                    var alternate = true
                    fun updateOpacity() {
                        val saved = Prefs.trackpadAltOpacity(ctx)
                        val percent = if (alternate) saved else 100
                        val alpha = (percent * 255 + 50) / 100
                        touch.setBackgroundColor(ColorUtils.setAlphaComponent(palette.base00Argb, alpha))
                        val next = if (alternate) 100 else saved
                        text = wc.getString(R.string.trackpad_surface_opacity, next)
                        contentDescription = wc.getString(R.string.trackpad_surface_opacity_description, next)
                    }
                    updateOpacity()
                    setOnClickListener {
                        alternate = !alternate
                        updateOpacity()
                    }
                }
                addAction(opacity)
                addAction(overlayButton(wc, PmdButtonStyle.STANDARD).apply {
                    var keyboard = false
                    setText(R.string.trackpad_surface_keyboard)
                    contentDescription = wc.getString(R.string.trackpad_surface_show_keyboard)
                    setOnClickListener {
                        val next = !keyboard
                        if (next && PinMode.current(ctx) != PinMode.BOTTOM) {
                            label.setText(R.string.trackpad_surface_pin_hint)
                            return@setOnClickListener
                        }
                        // Shrink the window itself so touches reach the IME without giving this overlay focus.
                        val previousHeight = params.height
                        params.height = if (next) WindowManager.LayoutParams.WRAP_CONTENT else full
                        try {
                            wm.updateViewLayout(this@content, params)
                        } catch (e: IllegalArgumentException) {
                            params.height = previousHeight
                            Log.w(TAG, "Could not switch trackpad keyboard view", e)
                            return@setOnClickListener
                        }
                        keyboard = next
                        aim?.cancelGesture()
                        relative?.cancelGesture()
                        touch.visibility = if (keyboard) View.GONE else View.VISIBLE
                        opacity.visibility = if (keyboard) View.GONE else View.VISIBLE
                        navigation?.visibility = if (keyboard) View.GONE else View.VISIBLE
                        label.setText(if (keyboard) R.string.trackpad_surface_keyboard_hint else title)
                        setText(if (keyboard) resume else R.string.trackpad_surface_keyboard)
                        contentDescription = wc.getString(if (keyboard) resume else R.string.trackpad_surface_show_keyboard)
                        if (DiagLog.isEnabled()) {
                            DiagLog.log("trackpad", DiagDomain.IME, "keyboard_access", mapOf("enabled" to keyboard))
                        }
                    }
                })
                addAction(overlayButton(wc, PmdButtonStyle.DANGER).apply {
                    setText(R.string.trackpad_surface_exit)
                    contentDescription = wc.getString(R.string.trackpad_surface_exit_description)
                    setOnClickListener { onExit() }
                })
                setPaddingRelative(pad, vertical, pad, vertical)
            }
            addView(header)
            navigation?.let { addView(it) }
            addView(touch, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        wm.addView(content, params)
        layout = content
        ContextCompat.registerReceiver(ctx, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
        displays.registerDisplayListener(displayListener, main)
        ctx.contentResolver.registerContentObserver(Settings.Global.getUriFor(DESKTOP_MODE), false, pointerRouting)
        return true
    }

    private fun LinearLayout.addAction(button: Button) {
        val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        params.marginStart = PmdPrompts.dp(context, 8)
        addView(button, params)
    }

    private fun overlayButton(wc: Context, style: PmdButtonStyle) = Button(wc).apply {
        val radius = PmdPrompts.radiiAll(PmdPrompts.dp(wc, 999).toFloat())
        backgroundTintList = null
        background = PmdPrompts.buttonBackground(palette, style, radius, PmdPrompts.dp(wc, 2))
        setTextColor(PmdPrompts.buttonTextColor(palette, style))
        typeface = PmdFonts.fredokaTypeface(wc, 500)
        textSize = 12f
        isAllCaps = false
        minHeight = PmdPrompts.dp(wc, 48)
        minWidth = PmdPrompts.dp(wc, 48)
        val pad = PmdPrompts.dp(wc, 12)
        setPaddingRelative(pad, 0, pad, 0)
        noFocus()
    }

    fun close() {
        if (registered) {
            ctx.unregisterReceiver(screenOff)
            displays.unregisterDisplayListener(displayListener)
            ctx.contentResolver.unregisterContentObserver(pointerRouting)
            registered = false
        }
        layout?.let { view ->
            runCatching { view.context.getSystemService(WindowManager::class.java).removeViewImmediate(view) }
        }
        layout = null
    }
}

@SuppressLint("ViewConstructor") // Created with session callbacks, never inflated.
private class TrackpadTouchView(
    ctx: Context,
    private val move: (Int, Int) -> Unit,
    private val click: (TrackpadButton) -> Unit,
    wholeScrollSteps: Boolean,
    private val scroll: (Float, Float) -> Unit,
) : View(ctx) {
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private val gesture = TrackpadGesture(trackpadPointerSlop(slop))
    private val taps = TrackpadTap(slop)
    private val wheel = TrackpadScroll(PmdPrompts.dp(ctx, 48).coerceAtLeast(1).toFloat(), wholeScrollSteps, slop)

    init {
        contentDescription = ctx.getString(R.string.trackpad_surface_hint)
        isClickable = true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return false
        for (i in 0 until event.pointerCount) {
            val id = event.getPointerId(i)
            for (h in 0 until event.historySize) {
                taps.move(id, event.getHistoricalX(i, h), event.getHistoricalY(i, h))
            }
            taps.move(id, event.getX(i), event.getY(i))
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                wheel.cancel()
                taps.start(event.getPointerId(0), event.x, event.y, event.eventTime)
                gesture.down(event.x, event.y, event.eventTime)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                gesture.cancel()
                val i = event.actionIndex
                taps.add(event.getPointerId(i), event.getX(i), event.getY(i))
                wheel.cancel()
                if (event.pointerCount == 2) wheel.start(centerX(event), centerY(event))
            }
            MotionEvent.ACTION_MOVE -> when (event.pointerCount) {
                1 -> gesture.move(event.x, event.y)?.let { move(it.x, it.y) }
                2 -> scrollToCenter(event)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount == 2) scrollToCenter(event)
                taps.lift()
                wheel.cancel()
            }
            MotionEvent.ACTION_UP -> {
                wheel.cancel()
                gesture.move(event.x, event.y)?.let { move(it.x, it.y) }
                if (gesture.up(event.x, event.y, event.eventTime)) performClick()
                taps.finish(event.eventTime)?.let(click)
            }
            MotionEvent.ACTION_CANCEL -> cancelGesture()
        }
        return true
    }

    fun cancelGesture() {
        wheel.cancel()
        gesture.cancel()
        taps.cancel()
    }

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
