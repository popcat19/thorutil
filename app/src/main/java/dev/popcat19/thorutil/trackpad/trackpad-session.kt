package dev.popcat19.thorutil.trackpad

import android.app.KeyguardManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.popcat19.thorutil.Daemon
import dev.popcat19.thorutil.MouseTrackpadConflict
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Priv
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.pmd.PmdColor
import dev.popcat19.thorutil.pmd.PmdPalette
import dev.popcat19.thorutil.recents.RecentsOverlay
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// Purpose: Own Trackpad input, overlay, mirror, and pointer helper lifecycles.
internal object TrackpadSession {
    private const val TAG = "ThorUtil/Trackpad"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var cursorPosition: FlatCursorPosition.Snapshot? = null
    private var currentMirror: TrackpadMirror? = null
    private var gamepadInput: ((Int, Boolean) -> Boolean)? = null
    private var absoluteMode = false
    private var captureStart = 0L
    private var lastAimDown: Long? = null
    @Volatile private var capturedTouches: LongRange? = null
    @Volatile var routesToTop = false
        private set

    var active by mutableStateOf(false)
        private set
    var starting by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun ignoresBottomTouch(timestamp: Long): Boolean = capturedTouches?.contains(timestamp) == true

    fun toggleFromShortcut(context: Context, absolute: Boolean = false) {
        val ctx = context.applicationContext
        scope.launch {
            if (starting) return@launch
            if (active) {
                val switchMode = absolute && !absoluteMode
                val previous = job
                stop()
                if (!switchMode) return@launch
                previous?.join()
            }
            val palette = PmdColor.resolve(ctx)
            if (absolute && Prefs.trackpadAimMirror(ctx)) requestTrackpadMirror(ctx)
            else start(ctx, palette, flat = absolute || Feedback.a11y != null, absolute, fromShortcut = true)
        }
    }

    fun start(context: Context, palette: PmdPalette, flat: Boolean = Feedback.a11y != null) =
        start(context, palette, flat, absolute = false)

    fun startAbsolute(context: Context, palette: PmdPalette) {
        if (Prefs.trackpadAimMirror(context)) requestTrackpadMirror(context)
        else start(context, palette, flat = true, absolute = true)
    }

    fun startMirrored(context: Context, palette: PmdPalette, mirror: TrackpadMirror) =
        start(context, palette, flat = true, absolute = true, mirror = mirror, fromShortcut = true)

    fun mirrorStopped(mirror: TrackpadMirror) {
        if (currentMirror === mirror) stop()
    }

    fun reportError(context: Context, reason: String) {
        error = reason
        Feedback.message(context.applicationContext, reason, AynActions.TOP)
    }

    fun gamepadKey(code: Int, pressed: Boolean): Boolean = gamepadInput?.invoke(code, pressed) == true

    private fun start(
        context: Context,
        palette: PmdPalette,
        flat: Boolean,
        absolute: Boolean,
        mirror: TrackpadMirror? = null,
        fromShortcut: Boolean = false,
    ) {
        if (job != null) {
            mirror?.close()
            return
        }
        val ctx = context.applicationContext
        fun failStartup(reason: String) {
            if (fromShortcut) reportError(ctx, reason) else error = reason
        }
        error = null
        if (!Settings.canDrawOverlays(ctx)) {
            failStartup("Allow ThorUtil to display over other apps first.")
            mirror?.close()
            return
        }
        if (flat && Feedback.a11y == null) {
            failStartup("Enable ThorUtil accessibility to use the flat cursor.")
            mirror?.close()
            return
        }
        starting = true
        currentMirror = mirror
        absoluteMode = absolute
        job = scope.launch(start = CoroutineStart.LAZY) {
            var process: Process? = null
            var cursor: FlatTrackpadCursor? = null
            var monitor: Job? = null
            var writerJob: Job? = null
            val commands = Channel<String>(capacity = 64)
            val surface = TrackpadSurface(ctx, ::stop)
            try {
                val tapMode = Prefs.trackpadAimTapMode(ctx)
                val mouseOutput = !absolute || tapMode != AimTapMode.TOUCHSCREEN
                val sharedMouse = Prefs.mouseWithTrackpad(ctx) && mouseOutput
                val inheritButtons = mouseOutput && Prefs.trackpadMouseButtons(ctx)
                val status = withContext(Dispatchers.IO) { startupError(ctx, sharedMouse) }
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
                    FlatTrackpadCursor(top, cursorPosition).also { cursor = it }
                } else null
                val command = flatCursor?.processCommand(ctx.applicationInfo.sourceDir)
                    ?: "'${Daemon.binary(ctx)}' -P"
                val args = Daemon.trackpadProcessArgs(command, sharedMouse)
                val ready = withContext(Dispatchers.IO) {
                    val proc = ProcessBuilder(args).redirectErrorStream(true).start()
                    process = proc
                    withTimeoutOrNull(4000L) { awaitReady(proc, proc.inputStream) } == true
                }
                val conflict = withContext(Dispatchers.IO) { pointerConflict(ctx, sharedMouse) }
                if (!ready || conflict != null) {
                    failStartup(conflict ?: "Could not acquire the Trackpad pointer or start its input helper.")
                    return@launch
                }
                val proc = checkNotNull(process)
                val aimDisplay = if (absolute) checkNotNull(flatCursor).snapshot() else null
                val geometry = aimDisplay?.let { Prefs.trackpadAimGeometry(ctx) }
                val playfield = aimDisplay?.let { checkNotNull(geometry).playfield.square(it.width, it.height) }
                val keyHolds = AimKeyHolds { right, pressed ->
                    val command = checkNotNull(flatCursor).aimKey(right, pressed)
                    if (commands.trySend(command).isFailure) stop()
                }
                fun holdMouse(button: TrackpadButton, pressed: Boolean) {
                    val command = flatCursor?.hold(button, pressed) ?: button.holdCommand(pressed)
                    if (commands.trySend(command).isFailure) stop()
                }
                val mouseHolds = AimKeyHolds { right, pressed ->
                    holdMouse(if (right) TrackpadButton.SECONDARY else TrackpadButton.PRIMARY, pressed)
                }
                fun sendClick(button: TrackpadButton) {
                    if (button == TrackpadButton.EXIT) stop()
                    else if (commands.trySend(flatCursor?.click(button) ?: button.command).isFailure) stop()
                }
                fun sendScroll(horizontal: Float, vertical: Float) {
                    commands.trySend(flatCursor?.scroll(horizontal, vertical) ?: "scroll ${horizontal.toInt()} ${vertical.toInt()}")
                }
                val tapContacts = when {
                    aimDisplay == null || tapMode == AimTapMode.BUTTONS -> null
                    tapMode == AimTapMode.KEYBOARD -> AimTapContacts { slot, pressed, _, _ ->
                        keyHolds.update(slot == 1, AimKeyHolds.TAP, pressed)
                    }
                    else -> {
                        val target = checkNotNull(geometry).tapTarget.rectangle(aimDisplay.width, aimDisplay.height)
                        AimTapContacts { slot, pressed, x, y ->
                            val command = if (pressed) {
                                val point = target.point(x, y)
                                "touch-down $slot ${point.x} ${point.y}"
                            } else "touch-up $slot"
                            if (commands.trySend(command).isFailure) stop()
                        }
                    }
                }
                val gyroEnabled = absolute && Prefs.trackpadAimGyro(ctx)
                val shown = surface.show(palette, absolute) { wc ->
                    if (playfield != null) {
                        checkNotNull(flatCursor).aimSurface(
                            wc, palette.base04Argb, playfield, checkNotNull(geometry), mirror, tapMode, gyroEnabled,
                            ::stop, { lastAimDown = it }, tapContacts,
                        ) { command ->
                            if (commands.trySend(command).isFailure && !command.startsWith("touch-move ") && !command.startsWith("hover ")) stop()
                        }
                    } else TrackpadTouchView(wc, move = { dx, dy ->
                        commands.trySend(flatCursor?.move(dx, dy) ?: "move $dx $dy")
                    }, click = ::sendClick, wholeScrollSteps = flatCursor == null, scroll = ::sendScroll, hold = { pressed ->
                        mouseHolds.update(false, AimKeyHolds.TAP, pressed)
                    })
                }
                if (!shown) {
                    val locked = ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked
                    failStartup(if (locked) "Unlock the device to start Trackpad." else "The bottom display is unavailable.")
                    return@launch
                }
                flatCursor?.show()
                if (fromShortcut) RecentsOverlay.dismissOnDisplay(AynActions.BOTTOM)
                val shoulders = if (absolute) Prefs.trackpadAimKeys(ctx).forMode(tapMode) else AimKeys.PASSTHROUGH
                val triggers = if (absolute) Prefs.trackpadAimTriggers(ctx).forMode(tapMode) else AimKeys.PASSTHROUGH
                gamepadInput = input@{ code, pressed ->
                    val button = if (inheritButtons) TrackpadButton.fromGamepad(code) else null
                    if (button != null) {
                        when (button) {
                            TrackpadButton.PRIMARY -> mouseHolds.update(false, AimKeyHolds.GAMEPAD, pressed)
                            TrackpadButton.SECONDARY -> mouseHolds.update(true, AimKeyHolds.GAMEPAD, pressed)
                            else -> holdMouse(button, pressed)
                        }
                        return@input true
                    }
                    val mapping = when (code) {
                        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> shoulders
                        KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2 -> triggers
                        else -> return@input false
                    }
                    val trigger = code == KeyEvent.KEYCODE_BUTTON_L2 || code == KeyEvent.KEYCODE_BUTTON_R2
                    val right = code == KeyEvent.KEYCODE_BUTTON_R1 || code == KeyEvent.KEYCODE_BUTTON_R2
                    val source = if (trigger) AimKeyHolds.TRIGGER else AimKeyHolds.SHOULDER
                    when (mapping) {
                        AimKeys.KEYBOARD -> keyHolds.update(right, source, pressed)
                        AimKeys.MOUSE -> mouseHolds.update(right, source, pressed)
                        AimKeys.PASSTHROUGH -> return@input false
                    }
                    true
                }
                lastAimDown = null
                captureStart = SystemClock.uptimeMillis()
                routesToTop = true
                active = true
                starting = false
                monitor = launch {
                    while (proc.isAlive && (flatCursor == null || flatCursor.current())) delay(250L)
                    error = if (proc.isAlive) "Top display changed. Restart Trackpad." else "Trackpad disconnected."
                    stop()
                }
                writerJob = launch(Dispatchers.IO) {
                    try {
                        val writer = proc.outputStream.bufferedWriter()
                        for (command in commands) {
                            ensureActive()
                            writer.write(command)
                            writer.newLine()
                            writer.flush()
                        }
                    } catch (e: IOException) {
                        Log.w(TAG, "Trackpad input writer disconnected", e)
                        withContext(Dispatchers.Main) { error = "Trackpad disconnected." }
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
                    commands.cancel()
                    writerJob?.cancel()
                    gamepadInput = null
                    runCatching { surface.close() }.onFailure { Log.w(TAG, "Could not close touch overlay", it) }
                    if (routesToTop) {
                        capturedTouches = if (absolute) lastAimDown?.let { (it - 50L)..(it + 50L) }
                        else captureStart..SystemClock.uptimeMillis()
                    }
                    routesToTop = false
                    if (active) cursor?.let { cursorPosition = it.snapshot() }
                    runCatching { cursor?.close() }.onFailure { Log.w(TAG, "Could not close cursor overlay", it) }
                    currentMirror = null
                    mirror?.close()
                    withContext(NonCancellable + Dispatchers.IO) {
                        writerJob?.join()
                        process?.let { proc ->
                            runCatching { proc.outputStream.close() }
                            if (!proc.waitFor(750L, TimeUnit.MILLISECONDS)) proc.destroyForcibly()
                        }
                    }
                } finally {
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

    private fun startupError(ctx: Context, sharedMouse: Boolean): String? {
        if (!Priv.rootReady()) return "Trackpad requires root."
        Daemon.refreshIdleForTrackpad(ctx)
        return pointerConflict(ctx, sharedMouse)
    }

    private fun pointerConflict(ctx: Context, sharedMouse: Boolean): String? = when (Daemon.trackpadConflict(sharedMouse)) {
        MouseTrackpadConflict.LEGACY_DAEMON -> "Stop or restart the older Mouse Emu daemon before starting Trackpad."
        MouseTrackpadConflict.ACTIVE_OR_RESUMING -> "Turn off Mouse Emu before starting Trackpad."
        null -> if (Settings.Global.getInt(ctx.contentResolver, TrackpadSurface.DESKTOP_MODE, 0) != 0) {
            "Move the pointer to the top display and turn off external display desktop mode before starting Trackpad."
        } else null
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
}
