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
import dev.popcat19.thorutil.MouseBinding
import dev.popcat19.thorutil.MouseTrackpadConflict
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Priv
import dev.popcat19.thorutil.R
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
    private val LIVE_AIM_PREFS = setOf(
        Prefs.TRACKPAD_AIM_GEOMETRY,
        Prefs.TRACKPAD_AIM_LEFT_HANDED, Prefs.TRACKPAD_AIM_KEYS,
        Prefs.TRACKPAD_AIM_TRIGGERS, Prefs.TRACKPAD_AIM_BUTTON_TAPS,
        Prefs.TRACKPAD_AIM_L1_ROLE, Prefs.TRACKPAD_AIM_R1_ROLE,
        Prefs.TRACKPAD_AIM_L2_ROLE, Prefs.TRACKPAD_AIM_R2_ROLE,
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var cursorPosition: FlatCursorPosition.Snapshot? = null
    private var currentMirror: TrackpadMirror? = null
    private var sessionDualAim = false
    private var sessionFullScreenAim = false
    private var currentAimView: AbsoluteAimView? = null
    private var hidKeys: HidKeys? = null
    private var gamepadInput: ((Int, Boolean) -> Boolean)? = null
    private var absoluteMode = false
    private var relativeFlat: Boolean? = null
    private var switchingMode = false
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
            if (starting || switchingMode) return@launch
            if (active) {
                val switchMode = absolute != absoluteMode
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

    fun gamepadKey(code: Int, pressed: Boolean, sharedKeys: Boolean = false): Boolean {
        if (hidKeys?.dpad(code, pressed) == true) return true
        return !sharedKeys && gamepadInput?.invoke(code, pressed) == true
    }

    private var aimCommandSend: ((String) -> Unit)? = null
    private var tapContactsFactory: ((AimGeometry, AimTapMode, Int, Int) -> AimTapContacts?)? = null
    private var currentTapContacts: AimTapContacts? = null
    private var activeTapTarget: AbsoluteAimMap.Region? = null
    private var liveConfigListener: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun refreshAimConfig(context: Context) {
        if (!absoluteMode || currentAimView == null) return
        val ctx = context.applicationContext
        val display = ctx.getSystemService(DisplayManager::class.java).getDisplay(AynActions.TOP) ?: return
        val bounds = ctx.createDisplayContext(display).getSystemService(android.view.WindowManager::class.java)
            .maximumWindowMetrics.bounds
        val leftHanded = Prefs.trackpadAimLeftHanded(ctx)
        val geometry = Prefs.trackpadAimGeometry(ctx).forHand(leftHanded)
        val tapMode = Prefs.trackpadAimTapMode(ctx)
        activeTapTarget = geometry.tapTarget.rectangle(bounds.width(), bounds.height())
        val tapContacts = currentTapContacts
        val target = geometry.playfield.rectangle(bounds.width(), bounds.height())
        val aspect = geometry.playfield.width.toFloat() * bounds.width() /
            (geometry.playfield.height * bounds.height()).coerceAtLeast(1)
        currentAimView?.refreshConfig(
            TrackpadAimConfig(
                target, geometry, tapMode, leftHanded, sessionDualAim,
                sessionFullScreenAim, aspect, tapContacts,
            ),
        )
    }

    private fun switchAimMode(ctx: Context) {
        if (!active || switchingMode) return
        val previous = job ?: return
        val nextAbsolute = !absoluteMode
        switchingMode = true
        scope.launch {
            try {
                previous.cancel()
                previous.join()
                val palette = PmdColor.resolve(ctx)
                if (nextAbsolute && Prefs.trackpadAimMirror(ctx)) requestTrackpadMirror(ctx)
                else start(ctx, palette, flat = nextAbsolute || (relativeFlat ?: (Feedback.a11y != null)),
                    absolute = nextAbsolute, fromShortcut = true)
            } finally {
                switchingMode = false
            }
        }
    }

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
        val hid = !absolute && Prefs.trackpadHid(ctx)
        val topPad = !absolute && Prefs.trackpadTopPad(ctx)
        if (flat && Feedback.a11y == null) {
            failStartup("Enable ThorUtil accessibility to use the flat cursor.")
            mirror?.close()
            return
        }
        starting = true
        currentMirror = mirror
        absoluteMode = absolute
        if (!absolute) relativeFlat = flat
        job = scope.launch(start = CoroutineStart.LAZY) {
            var process: Process? = null
            var stickProcess: Process? = null
            var stickReader: Job? = null
            var topTouchBlock: Job? = null
            var upper: TopTrackpad? = null
            var upperReader: Job? = null
            var cursor: FlatTrackpadCursor? = null
            var monitor: Job? = null
            var writerJob: Job? = null
            // A 4096-character IME commit can contain four key transitions per character.
            val commands = Channel<String>(capacity = if (hid) 32768 else 64)
            val surface = TrackpadSurface(ctx, ::stop)
            try {
                val tapMode = Prefs.trackpadAimTapMode(ctx)
                val startTopTouch = !topPad && Prefs.trackpadStartTopTouch(ctx)
                val mouseOutput = !absolute || tapMode != AimTapMode.TOUCHSCREEN
                val fullControls = mouseOutput && Prefs.trackpadMouseSticks(ctx)
                val sharedMouse = Prefs.mouseWithTrackpad(ctx) && !fullControls && (mouseOutput || absolute)
                val inheritButtons = mouseOutput && (fullControls || Prefs.trackpadMouseButtons(ctx))
                if (fullControls && Feedback.a11y == null) {
                    failStartup("Enable ThorUtil accessibility to use full Mouse Emu controls.")
                    return@launch
                }
                val status = withContext(Dispatchers.IO) { startupError(ctx, sharedMouse) }
                if (status != null) {
                    failStartup(status)
                    return@launch
                }
                val top = ctx.getSystemService(DisplayManager::class.java).getDisplay(AynActions.TOP)
                if (top?.state != Display.STATE_ON) {
                    failStartup("The top display is unavailable.")
                    return@launch
                }
                val idleMs = if (!absolute && Prefs.mouseIdleHide(ctx)) Prefs.mouseIdleHideSec(ctx) * 1000L else 0L
                val flatCursor = if (flat) FlatTrackpadCursor(top, cursorPosition, idleMs).also { cursor = it } else null
                val command = when {
                    flatCursor != null -> flatCursor.processCommand(ctx.applicationInfo.sourceDir, if (hid) Daemon.binary(ctx) else null)
                    hid -> "env CLASSPATH='${ctx.applicationInfo.sourceDir}' /system/bin/app_process /system/bin " +
                        "${KeyboardRoute::class.java.name} '${Daemon.binary(ctx)}'"
                    else -> "'${Daemon.binary(ctx)}' -P"
                }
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
                val stickRotation = top.rotation
                if (fullControls) {
                    val dpad = if (hid) " -q" else ""
                    val readySticks = withContext(Dispatchers.IO) {
                        val helper = ProcessBuilder(
                            "su", "-c", "exec '${Daemon.binary(ctx)}' -J $stickRotation$dpad " +
                                "-d ${Prefs.deadzone(ctx)} -p ${Prefs.pointerSpeed(ctx)} -s ${Prefs.scrollSpeed(ctx)}",
                        ).redirectErrorStream(true).start()
                        stickProcess = helper
                        withTimeoutOrNull(4000L) { awaitReady(helper, helper.inputStream) } == true
                    }
                    if (!readySticks) {
                        failStartup("Could not acquire the controller for full Mouse Emu controls.")
                        return@launch
                    }
                }
                val aimDisplay = if (absolute) checkNotNull(flatCursor).snapshot() else null
                val leftHanded = absolute && Prefs.trackpadAimLeftHanded(ctx)
                val dualAim = absolute && Prefs.trackpadAimDual(ctx)
                sessionDualAim = dualAim
                sessionFullScreenAim = absolute && Prefs.trackpadAimFullscreen(ctx)
                val geometry = aimDisplay?.let { Prefs.trackpadAimGeometry(ctx).forHand(leftHanded) }
                val playfield = aimDisplay?.let { checkNotNull(geometry).playfield.rectangle(it.width, it.height) }
                val keyHolds = AimKeyHolds { right, pressed ->
                    val command = checkNotNull(flatCursor).aimKey(right, pressed)
                    if (commands.trySend(command).isFailure) stop()
                }
                val tapKeyAlternator = AimTapKeyAlternator(keyHolds)
                fun holdMouse(button: TrackpadButton, pressed: Boolean) {
                    val command = flatCursor?.hold(button, pressed) ?: button.holdCommand(pressed)
                    if (commands.trySend(command).isFailure) stop()
                    else if (!pressed) surface.pointerReleased()
                }
                val mouseHolds = AimKeyHolds { right, pressed ->
                    holdMouse(if (right) TrackpadButton.SECONDARY else TrackpadButton.PRIMARY, pressed)
                }
                fun sendClick(button: TrackpadButton) {
                    if (button == TrackpadButton.EXIT) stop()
                    else if (commands.trySend(flatCursor?.click(button) ?: button.command).isFailure) stop()
                    else surface.pointerReleased()
                }
                fun sendMove(dx: Int, dy: Int) {
                    commands.trySend(flatCursor?.move(dx, dy) ?: "move $dx $dy")
                }
                fun sendScroll(horizontal: Float, vertical: Float) {
                    commands.trySend(flatCursor?.scroll(horizontal, vertical) ?: "scroll ${horizontal.toInt()} ${vertical.toInt()}")
                }
                aimCommandSend = { command ->
                    if (commands.trySend(command).isFailure) stop()
                }
                tapContactsFactory = { currentGeometry, currentMode, width, height ->
                    when (currentMode) {
                        AimTapMode.BUTTONS -> null
                        AimTapMode.KEYBOARD -> AimTapContacts { slot, pressed, _, _ ->
                            tapKeyAlternator.update(slot, pressed)
                        }
                        AimTapMode.TOUCHSCREEN -> AimTapContacts { slot, pressed, x, y ->
                                val command = if (pressed) {
                                    val point = checkNotNull(activeTapTarget).point(x, y)
                                    "touch-down $slot ${point.x} ${point.y}"
                                } else "touch-up $slot"
                                aimCommandSend?.invoke(command)
                            }
                    }
                }
                currentTapContacts = aimDisplay?.let {
                    tapContactsFactory?.invoke(checkNotNull(geometry), tapMode, it.width, it.height)
                }
                val tapContacts = currentTapContacts
                if (aimDisplay != null) {
                    liveConfigListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                        if (key in LIVE_AIM_PREFS) refreshAimConfig(ctx)
                    }.also { Prefs.prefs(ctx).registerOnSharedPreferenceChangeListener(it) }
                    refreshAimConfig(ctx)
                }
                val gyroEnabled = absolute && Prefs.trackpadAimGyro(ctx)
                val heldTapSlots = mutableMapOf<Int, Int>()
                val heldAimMappings = mutableMapOf<Int, Int>()
                val roleKeyHolds = intArrayOf(0, 0)
                fun holdRoleKey(keyCode: Int, pressed: Boolean) {
                    val index = if (keyCode == KeyEvent.KEYCODE_Z) 0 else 1
                    val before = roleKeyHolds[index]
                    roleKeyHolds[index] = if (pressed) before + 1 else (before - 1).coerceAtLeast(0)
                    if ((before == 0) != (roleKeyHolds[index] == 0)) {
                        val action = if (pressed) "down" else "up"
                        if (commands.trySend("key-$action $keyCode").isFailure) stop()
                    }
                }
                val heldDpadHelper = mutableMapOf<Int, Boolean>()
                var aimView: AbsoluteAimView? = null
                fun relative(wc: Context, source: Int) = TrackpadTouchView(
                    wc, move = ::sendMove, click = ::sendClick,
                    wholeScrollSteps = flatCursor == null,
                    scroll = { horizontal, vertical ->
                        sendScroll(horizontal, trackpadVerticalScroll(vertical, Prefs.trackpadNaturalScroll(wc)))
                    },
                    hold = { pressed -> mouseHolds.update(false, source, pressed) },
                    hint = wc.getString(R.string.trackpad_surface_hint),
                    sensitivity = { Prefs.trackpadSensitivity(wc) },
                ).apply {
                    if (flatCursor != null) onContact = { down -> flatCursor.contact(source, down) }
                }
                val shown = surface.show(palette, absolute, hid) { wc ->
                    if (playfield != null) {
                        val outsideTrackpad = if (tapMode == AimTapMode.BUTTONS) relative(wc, AimKeyHolds.TAP) else null
                        checkNotNull(flatCursor).aimSurface(
                            wc, palette.base04Argb, playfield, checkNotNull(geometry), mirror, tapMode, gyroEnabled,
                            dualAim, sessionFullScreenAim, leftHanded,
                            ::stop, { lastAimDown = it }, tapContacts, outsideTrackpad,
                        ) { command ->
                            if (commands.trySend(command).isFailure && !command.startsWith("touch-move ") && !command.startsWith("hover ")) stop()
                        }.also { aimView = it; currentAimView = it; refreshAimConfig(ctx) }
                    } else {
                        val pad = relative(wc, AimKeyHolds.TAP)
                        if (!hid) pad else HidDeck(wc, palette, pad,
                            keys = HidKeys { if (commands.trySend(it).isFailure) stop() }.also { hidKeys = it },
                            mouse = { right, down -> mouseHolds.update(right, AimKeyHolds.TOOLBAR, down) },
                            exit = ::stop,
                        )
                    }
                }
                if (!shown) {
                    val locked = ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked
                    failStartup(if (locked) "Unlock the device to start Trackpad." else "The bottom display is unavailable.")
                    return@launch
                }
                if (topPad) {
                    val pad = TopTrackpad(ctx, top, relative(ctx.createDisplayContext(top), AimKeyHolds.UPPER))
                    upper = pad
                    val helper = pad.start(ctx)
                    val attached = withContext(Dispatchers.IO) {
                        withTimeoutOrNull(2000L) { awaitReady(helper, helper.inputStream) } == true
                    }
                    if (!attached) {
                        failStartup("Lift all fingers from the top screen and restart Trackpad.")
                        return@launch
                    }
                    upperReader = launch {
                        try {
                            pad.read(helper)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Top trackpad disconnected", e)
                        }
                        ensureActive()
                        error = "Top trackpad disconnected."
                        stop()
                    }
                }
                flatCursor?.show()
                if (fromShortcut) RecentsOverlay.dismissOnDisplay(AynActions.BOTTOM)
                gamepadInput = input@{ code, pressed ->
                    if (absolute && code == KeyEvent.KEYCODE_BUTTON_SELECT) {
                        if (pressed) stop()
                        return@input true
                    }
                    if (startTopTouch && code == KeyEvent.KEYCODE_BUTTON_START) {
                        if (pressed) {
                            val block = topTouchBlock
                            if (block == null || block.isCompleted) {
                                topTouchBlock = launch { blockTopTouch(ctx) }
                            } else if (block.isActive) {
                                block.cancel()
                                launch {
                                    block.join()
                                    Feedback.message(ctx, "Top touch enabled", AynActions.BOTTOM)
                                }
                            }
                        }
                        return@input true
                    }
                    val dpadKey = when (code) {
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> code
                        else -> null
                    }
                    if (absolute && Prefs.mouseDpadArrows(ctx) && dpadKey != null) {
                        if (pressed) {
                            if (heldDpadHelper.containsKey(code)) return@input true
                            val useHelper = !Daemon.state().active
                            heldDpadHelper[code] = useHelper
                            if (useHelper && commands.trySend("key-down $code").isFailure) stop()
                        } else {
                            val useHelper = heldDpadHelper.remove(code) ?: return@input true
                            if (useHelper && commands.trySend("key-up $code").isFailure) stop()
                        }
                        return@input true
                    }
                    val binding = MouseBinding.fromKey(code)
                    if (binding == MouseBinding.SWITCH) {
                        if (pressed) switchAimMode(ctx)
                        return@input true
                    }
                    if (!absolute && Prefs.mousePassFaceButtons(ctx) && binding != null && binding != MouseBinding.MIDDLE) {
                        return@input false
                    }
                    if (absolute && fullControls && binding == MouseBinding.MIDDLE) {
                        if (flatCursor != null) {
                            val phase = if (pressed) "down" else "up"
                            if (commands.trySend("key-$phase ${KeyEvent.KEYCODE_ENTER}").isFailure) stop()
                        } else if (pressed) {
                            launch(Dispatchers.IO) { Priv.shRoot("input -d ${AynActions.TOP} keyevent KEYCODE_ENTER") }
                        }
                        return@input true
                    }
                    val button = binding?.takeIf { inheritButtons }?.let(TrackpadButton::fromBinding)
                    if (button != null) {
                        when (button) {
                            TrackpadButton.PRIMARY -> mouseHolds.update(false, AimKeyHolds.GAMEPAD, pressed)
                            TrackpadButton.SECONDARY -> mouseHolds.update(true, AimKeyHolds.GAMEPAD, pressed)
                            else -> holdMouse(button, pressed)
                        }
                        return@input true
                    }
                    if (!absolute) return@input false
                    val aimButton = when (code) {
                        KeyEvent.KEYCODE_BUTTON_L1 -> AimButton(physicalRight = false, trigger = false)
                        KeyEvent.KEYCODE_BUTTON_R1 -> AimButton(physicalRight = true, trigger = false)
                        KeyEvent.KEYCODE_BUTTON_L2 -> AimButton(physicalRight = false, trigger = true)
                        KeyEvent.KEYCODE_BUTTON_R2 -> AimButton(physicalRight = true, trigger = true)
                        else -> return@input false
                    }
                    if (pressed) {
                        if (code in heldTapSlots || code in heldAimMappings) return@input true
                        val left = Prefs.trackpadAimLeftHanded(ctx)
                        val right = aimButton.right(left)
                        val roleKey = when (code) {
                            KeyEvent.KEYCODE_BUTTON_L1 -> Prefs.TRACKPAD_AIM_L1_ROLE
                            KeyEvent.KEYCODE_BUTTON_R1 -> Prefs.TRACKPAD_AIM_R1_ROLE
                            KeyEvent.KEYCODE_BUTTON_L2 -> Prefs.TRACKPAD_AIM_L2_ROLE
                            else -> Prefs.TRACKPAD_AIM_R2_ROLE
                        }
                        val defaultRole = when {
                            aimButton.trigger && aimButton.physicalRight == left -> AimInputRole.TAP
                            !aimButton.trigger && aimButton.physicalRight == left -> AimInputRole.AIM
                            else -> AimInputRole.DISABLED
                        }
                        when (Prefs.trackpadAimRole(ctx, roleKey, defaultRole)) {
                            AimInputRole.DISABLED -> return@input true
                            AimInputRole.TAP -> {
                                if (tapMode == AimTapMode.BUTTONS) return@input false
                                val slot = if (aimButton.physicalRight xor left) 1 else 0
                                heldTapSlots[code] = slot
                                if (tapMode == AimTapMode.KEYBOARD) tapKeyAlternator.update(slot, true)
                                else currentTapContacts?.button(slot, true, if (slot == 0) 0.25f else 0.75f)
                                return@input true
                            }
                            AimInputRole.AIM -> {
                                heldAimMappings[code] = KeyEvent.KEYCODE_X
                                holdRoleKey(KeyEvent.KEYCODE_X, true)
                                return@input true
                            }
                        }
                    }
                    heldTapSlots.remove(code)?.let { slot ->
                        if (tapMode == AimTapMode.KEYBOARD) tapKeyAlternator.update(slot, false)
                        else currentTapContacts?.button(slot, false, if (slot == 0) 0.25f else 0.75f)
                        return@input true
                    }
                    heldAimMappings.remove(code)?.let { key ->
                        holdRoleKey(key, false)
                        return@input true
                    }
                    false
                }
                lastAimDown = null
                captureStart = SystemClock.uptimeMillis()
                routesToTop = true
                active = true
                starting = false
                monitor = launch {
                    while (proc.isAlive && (flatCursor == null || flatCursor.current()) &&
                        (!fullControls || Feedback.a11y != null) &&
                        (!(fullControls || hid || topPad) || top.isValid && top.state == Display.STATE_ON && top.rotation == stickRotation)
                    ) delay(250L)
                    error = when {
                        !proc.isAlive -> "Trackpad disconnected."
                        fullControls && Feedback.a11y == null -> "Accessibility disconnected. Restart Trackpad."
                        else -> "Top display changed. Restart Trackpad."
                    }
                    stop()
                }
                stickProcess?.let { helper ->
                    stickReader = launch(Dispatchers.IO) {
                        try {
                            helper.inputStream.bufferedReader().useLines { lines ->
                                for (line in lines) {
                                    val motion = line.split(' ').mapNotNull(String::toIntOrNull)
                                    if (motion.size != 4) continue
                                    val (dx, dy, horizontal, vertical) = motion
                                    withContext(Dispatchers.Main) {
                                        if ((dx != 0 || dy != 0) && aimView?.moveWithStick(dx, dy) != true) {
                                            sendMove(dx, dy)
                                            if (aimView != null) aimView?.syncCursor(checkNotNull(flatCursor).snapshot().point)
                                        }
                                        if (horizontal != 0 || vertical != 0) sendScroll(horizontal.toFloat(), vertical.toFloat())
                                    }
                                }
                            }
                        } catch (e: IOException) {
                            Log.w(TAG, "Trackpad controller input disconnected", e)
                        }
                        withContext(Dispatchers.Main) {
                            error = "Trackpad controller input disconnected."
                            stop()
                        }
                    }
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
                    stickReader?.cancel()
                    topTouchBlock?.cancel()
                    upperReader?.cancel()
                    commands.cancel()
                    writerJob?.cancel()
                    gamepadInput = null
                    hidKeys = null
                    currentAimView = null
                    sessionDualAim = false
                    sessionFullScreenAim = false
                    liveConfigListener?.let(Prefs.prefs(ctx)::unregisterOnSharedPreferenceChangeListener)
                    liveConfigListener = null
                    aimCommandSend = null
                    tapContactsFactory = null
                    currentTapContacts = null
                    activeTapTarget = null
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
                        upper?.close()
                        upperReader?.join()
                        topTouchBlock?.join()
                        stickProcess?.let { helper ->
                            runCatching { helper.outputStream.close() }
                            if (!helper.waitFor(750L, TimeUnit.MILLISECONDS)) helper.destroyForcibly()
                        }
                        stickReader?.join()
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

    private suspend fun blockTopTouch(ctx: Context) {
        var helper: Process? = null
        try {
            val ready = withContext(Dispatchers.IO) {
                val proc = ProcessBuilder("su", "-c", "exec '${Daemon.binary(ctx)}' -T")
                    .redirectErrorStream(true).start()
                helper = proc
                withTimeoutOrNull(2000L) { awaitReady(proc, proc.inputStream) } == true
            }
            if (ready) {
                val proc = checkNotNull(helper)
                Feedback.message(ctx, "Top touch blocked", AynActions.BOTTOM)
                while (proc.isAlive) delay(250L)
                Feedback.message(ctx, "Top touch enabled", AynActions.BOTTOM)
            } else {
                Feedback.message(ctx, "Could not block top touch", AynActions.BOTTOM)
            }
        } catch (e: IOException) {
            Log.w(TAG, "Could not block top touch", e)
            Feedback.message(ctx, "Could not block top touch", AynActions.BOTTOM)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                helper?.let { proc ->
                    runCatching { proc.outputStream.close() }
                    if (!proc.waitFor(750L, TimeUnit.MILLISECONDS)) proc.destroyForcibly()
                }
            }
        }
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
