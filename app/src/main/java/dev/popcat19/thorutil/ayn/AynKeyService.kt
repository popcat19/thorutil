package dev.popcat19.thorutil.ayn

import android.accessibilityservice.AccessibilityService
import android.hardware.input.InputManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.SparseIntArray
import android.view.InputDevice
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.Daemon
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Rotation
import dev.popcat19.thorutil.audio.AppVolumeController
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.recents.RecentsOverlay
import dev.popcat19.thorutil.trackpad.TrackpadSession
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

// Holds AYN as a modifier. AYN never reaches PhoneWindowManager while this runs,
// so a lone tap is re-sent through the daemon's gpio-keys clone (vendor 0x2020),
// which this filter lets through. Pad Home supports Home+L1/R1 (and optional Home 2x
// for Recents). Pad Back supports legacy Back+L1/R1 or optional Back 2x (prev app)
// and Back hold (swap windows).
class AynKeyService : AccessibilityService() {
    private lateinit var thread: HandlerThread
    private lateinit var worker: Handler
    private var held = false
    private var combo = false
    private var homeHeld = false
    private var pendingScopeCode = 0
    private var pendingScopeDisplay = 0
    private var pendingBackScopeCode = 0
    private var pendingBackScopeDisplay = 0
    private var homeCombo = false
    private var homeTapPending = false
    private var backHeld = false
    private var backCombo = false
    private var backTapPending = false
    private val backPress = PadBackPress()
    private val backVolumePresses = HashSet<RecentsKeyPresses.Key>()
    private val swallowed = HashSet<Int>()
    private val recentsPresses = RecentsKeyPresses { key, seq -> RecentsOverlay.stopReplacedKeyRepeat(key, seq) }
    private val trackpadPresses = HashSet<RecentsKeyPresses.Key>()
    private val trackpadTapDevices = HashSet<Int>()
    private val trackpadSingles = HashMap<Int, Runnable>()
    private var heldAt = 0L
    private var homeAt = 0L
    private var backAt = 0L
    private val pendingBrightness = AtomicInteger(0)
    private val brightnessBusy = AtomicBoolean(false)
    private val appVolBusy = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private val deviceFlags = SparseIntArray()
    private val inputListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) = deviceFlags.delete(id)
        override fun onInputDeviceRemoved(id: Int) {
            deviceFlags.delete(id)
            clearTrackpadChord(id)
            trackpadPresses.filter { it.deviceId == id }.forEach {
                trackpadPresses.remove(it)
                if (trackpadPresses.none { other -> other.keyCode == it.keyCode }) TrackpadSession.gamepadKey(it.keyCode, false)
            }
            recentsPresses.removeDevice(id)
            backVolumePresses.removeAll { it.deviceId == id }
            backPress.removeDevice(id)
            if (backPress.key?.deviceId == id) clearBackPress()
            if (backVolRepeatKey?.deviceId == id) stopBackVolRepeat()
        }
        override fun onInputDeviceChanged(id: Int) = deviceFlags.delete(id)
    }
    private var repeatCode = 0
    private var repeatTask: Runnable? = null
    private var backVolRepeatKey: RecentsKeyPresses.Key? = null
    private var backVolRepeatTask: Runnable? = null

    private val brightnessDrain: Runnable = object : Runnable {
        override fun run() {
            try {
                while (true) {
                    val delta = pendingBrightness.getAndSet(0)
                    if (delta == 0) break
                    AynActions.stepBrightness(applicationContext, delta)
                }
            } finally {
                brightnessBusy.set(false)
                if (pendingBrightness.get() != 0 && brightnessBusy.compareAndSet(false, true)) {
                    worker.post(this)
                }
            }
        }
    }

    private fun queueBrightness(action: AynAction, fromRepeat: Boolean = false) {
        // Skip piling up repeat ticks while a step is in flight so release stops immediately.
        if (fromRepeat && (brightnessBusy.get() || pendingBrightness.get() != 0)) return
        pendingBrightness.addAndGet(if (action == AynAction.BRIGHTNESS_UP) 1 else -1)
        if (brightnessBusy.compareAndSet(false, true)) {
            worker.post(brightnessDrain)
        }
    }

    private val homeSingleRun = Runnable {
        homeTapPending = false
        worker.post { AynActions.home(applicationContext, null) }
    }

    private val backSingleRun = Runnable {
        backTapPending = false
        worker.post { AynActions.back(applicationContext) }
    }

    private val backHoldRun = Runnable {
        // Scoped shoulders or Back+Vol own Back holds, so Back hold stays unbound instead of firing Swap mid-chord.
        val ctx = applicationContext
        val backVolOwnsHold = Prefs.appVolumeEnabled(ctx) && Prefs.appVolumeBackVol(ctx)
        if (backHeld && !backCombo && !Prefs.aynScopedShoulders(ctx) && !backVolOwnsHold) {
            backCombo = true
            worker.post { AynActions.run(ctx, AynAction.SWAP_WINDOWS) }
        }
    }

    private val homeScopeSingleRun = Runnable {
        val d = pendingScopeDisplay
        val had = pendingScopeCode != 0
        pendingScopeCode = 0
        if (had) worker.post { AynActions.home(applicationContext, d) }
    }

    private val backScopeSingleRun = Runnable {
        val d = pendingBackScopeDisplay
        val had = pendingBackScopeCode != 0
        pendingBackScopeCode = 0
        if (had) worker.post { AynActions.back(applicationContext, d) }
    }

    private fun flushPendingHomeScope() {
        if (pendingScopeCode != 0) {
            main.removeCallbacks(homeScopeSingleRun)
            val d = pendingScopeDisplay
            pendingScopeCode = 0
            worker.post { AynActions.home(applicationContext, d) }
        }
    }

    private fun flushPendingBackScope() {
        if (pendingBackScopeCode != 0) {
            main.removeCallbacks(backScopeSingleRun)
            val d = pendingBackScopeDisplay
            pendingBackScopeCode = 0
            worker.post { AynActions.back(applicationContext, d) }
        }
    }

    // Accessibility filters see raw down/up only; repeats come later from the dispatcher.
    private fun startRepeat(code: Int, action: AynAction) {
        stopRepeat()
        repeatCode = code
        val task = object : Runnable {
            override fun run() {
                if (!held) return stopRepeat()
                queueBrightness(action, fromRepeat = true)
                main.postDelayed(this, REPEAT_MS)
            }
        }
        repeatTask = task
        main.postDelayed(task, REPEAT_DELAY_MS)
    }

    private fun stopRepeat() {
        repeatTask?.let { main.removeCallbacks(it) }
        repeatTask = null
        repeatCode = 0
    }

    private fun startBackVolRepeat(key: RecentsKeyPresses.Key, delta: Int) {
        stopBackVolRepeat()
        val ctx = applicationContext
        val session = RecentsOverlay.attachedSession()
        val repeatStep: () -> Boolean
        if (session != null) {
            repeatStep = RecentsOverlay.selectedVolumeStep(ctx, session, delta) ?: return
            if (!repeatStep()) return
        } else {
            val step = AppVolumeController.focusedVolumeStep(ctx, delta)
            worker.post { step() }
            repeatStep = {
                if (appVolBusy.compareAndSet(false, true)) {
                    worker.post {
                        try {
                            step()
                        } finally {
                            appVolBusy.set(false)
                        }
                    }
                }
                true
            }
        }
        backVolRepeatKey = key
        val task = object : Runnable {
            override fun run() {
                if (!backHeld || !repeatStep()) return stopBackVolRepeat()
                backAt = android.os.SystemClock.uptimeMillis()
                main.postDelayed(this, APP_VOL_REPEAT_MS)
            }
        }
        backVolRepeatTask = task
        main.postDelayed(task, REPEAT_DELAY_MS)
    }

    private fun stopBackVolRepeat() {
        backVolRepeatTask?.let { main.removeCallbacks(it) }
        backVolRepeatTask = null
        backVolRepeatKey = null
    }

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("ayn-actions").apply { start() }
        worker = Handler(thread.looper)
        getSystemService(InputManager::class.java)?.registerInputDeviceListener(inputListener, main)
    }

    override fun onServiceConnected() {
        Feedback.a11y = this
        val app = applicationContext
        if (Prefs.rotationLockscreenLandscape(app)) {
            KeeperService.sync(app)
        }
        if (Prefs.appVolumeEnabled(app) || Prefs.multiSound(app)) {
            Bg.post { AppVolumeController.sync(app) }
        }
    }

    override fun onDestroy() {
        getSystemService(InputManager::class.java)?.unregisterInputDeviceListener(inputListener)
        deviceFlags.clear()
        main.removeCallbacks(homeSingleRun)
        main.removeCallbacks(backSingleRun)
        main.removeCallbacks(backHoldRun)
        main.removeCallbacks(homeScopeSingleRun)
        main.removeCallbacks(backScopeSingleRun)
        clearTrackpadChord()
        trackpadPresses.map { it.keyCode }.distinct().forEach { TrackpadSession.gamepadKey(it, false) }
        trackpadPresses.clear()
        pendingScopeCode = 0
        pendingBackScopeCode = 0
        clearBackPress()
        stopRepeat()
        pendingBrightness.set(0)
        RecentsOverlay.dismiss()
        Rotation.removeA11y()
        if (AynActions.lockedDisplay() != null) {
            val app = applicationContext
            Bg.post { AynActions.unlock(app, notify = false) }
        }
        if (Feedback.a11y === this) Feedback.a11y = null
        thread.quitSafely()
        super.onDestroy()
    }

    // A modifier UP can be lost when the mouse daemon grabs the pad mid-hold, leaving AYN/Home/Back
    // stuck and hijacking Vol and shoulders. Expire modifiers idle past their window, while
    // allowing a late Back UP to cancel the Recents request it originally belonged to.
    private fun expireStale(now: Long) {
        if (held && now - heldAt > AYN_STALE_MS) {
            held = false
            combo = true
            stopRepeat()
        }
        if (homeHeld && now - homeAt > MOD_STALE_MS) {
            homeHeld = false
            homeCombo = true
        }
        if (backPress.expire(now - backAt > MOD_STALE_MS, RecentsOverlay::hasBackSession)) clearBackPress()
    }

    private fun backVolumeEnabled() = Prefs.appVolumeEnabled(applicationContext) && Prefs.appVolumeBackVol(applicationContext)

    private fun clearBackPress() {
        backPress.clear()
        backHeld = false
        backCombo = true
        main.removeCallbacks(backHoldRun)
        stopBackVolRepeat()
        RecentsOverlay.setBackModifierHeld(false)
    }

    private fun logVolKey(e: KeyEvent, route: String) {
        if (!DiagLog.isEnabled()) return
        val code = e.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return
        DiagLog.log(
            "ayn",
            DiagDomain.INPUT,
            "vol_key",
            mapOf(
                "key" to KeyEvent.keyCodeToString(code),
                "act" to if (e.action == KeyEvent.ACTION_DOWN) "DOWN" else "UP",
                "rep" to e.repeatCount,
                "dev" to e.deviceId,
                "route" to route,
                "ayn" to held,
                "home" to homeHeld,
                "back" to backHeld,
                "recents" to RecentsOverlay.isOpen(),
                "swallowed" to (code in swallowed),
            ),
        )
    }

    override fun onKeyEvent(e: KeyEvent): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        expireStale(now)
        if (isRealAyn(e)) {
            when (e.action) {
                KeyEvent.ACTION_DOWN -> if (e.repeatCount == 0) { held = true; heldAt = now; combo = false }
                KeyEvent.ACTION_UP -> {
                    held = false
                    stopRepeat()
                    if (e.isCanceled) clearTrackpadChord()
                    if (!combo) worker.post { AynActions.tap(applicationContext) }
                }
            }
            return true
        }
        if (isPadHome(e)) {
            val dbl = Prefs.aynHomeDoubleRecents(applicationContext)
            when (e.action) {
                KeyEvent.ACTION_DOWN -> if (e.repeatCount == 0) {
                    homeHeld = true
                    homeAt = now
                    if (dbl && homeTapPending) {
                        main.removeCallbacks(homeSingleRun)
                        homeTapPending = false
                        homeCombo = true
                        worker.post { AynActions.run(applicationContext, AynAction.RECENTS_TOGGLE) }
                    } else {
                        homeCombo = false
                    }
                }
                KeyEvent.ACTION_UP -> {
                    homeHeld = false
                    flushPendingHomeScope()
                    if (!homeCombo) {
                        if (dbl) {
                            homeTapPending = true
                            main.removeCallbacks(homeSingleRun)
                            main.postDelayed(homeSingleRun, DOUBLE_TAP_MS)
                        } else {
                            worker.post { AynActions.home(applicationContext, null) }
                        }
                    }
                }
            }
            return true
        }
        val recentsKey = RecentsKeyPresses.Key(e.deviceId, e.keyCode, e.scanCode)
        val freshDown = e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0
        val recentsOwner = recentsPresses.followUp(recentsKey, e.action, e.repeatCount)
        val recentsSession = RecentsOverlay.attachedSession()
        if (isPadBack(e)) {
            if (freshDown) {
                if (backPress.key == recentsKey) clearBackPress()
                val overlay = RecentsOverlay.backSession()
                if (!backPress.start(recentsKey, overlay)) return true
                backAt = now
                if (overlay != null) {
                    main.removeCallbacks(backSingleRun)
                    backTapPending = false
                }
                if (backPress.pendingRequest != null) return true
                backHeld = true
                backCombo = false
                if (overlay != null) {
                    if (!backVolumeEnabled()) {
                        backHeld = false
                        backCombo = true
                        RecentsOverlay.onBack(overlay.seq)
                    } else {
                        RecentsOverlay.setBackModifierHeld(true)
                    }
                } else if (Prefs.aynBackGestures(applicationContext)) {
                    if (backTapPending) {
                        main.removeCallbacks(backSingleRun)
                        backTapPending = false
                        backCombo = true
                        worker.post { AynActions.run(applicationContext, AynAction.PREV_APP) }
                    } else if (!backVolumeEnabled()) {
                        main.postDelayed(backHoldRun, HOLD_MS)
                    }
                }
            } else if (e.action == KeyEvent.ACTION_UP) {
                val expiredRequest = backPress.takeExpiredRequest(recentsKey)
                if (expiredRequest != null) {
                    if (!e.isCanceled) RecentsOverlay.cancelBackSession(expiredRequest)
                    return true
                }
                if (backPress.key != recentsKey) return true
                val overlay = backPress.overlay
                val pendingRequest = backPress.pendingRequest
                if (pendingRequest != null) {
                    clearBackPress()
                    if (!e.isCanceled) RecentsOverlay.cancelBackSession(pendingRequest)
                    return true
                }
                val usedInOverlay = overlay?.attached == true && overlay.seq == recentsSession &&
                    RecentsOverlay.consumeBackModifierUsed()
                val loneBack = !backCombo && !usedInOverlay && !e.isCanceled
                clearBackPress()
                if (overlay?.attached != true) flushPendingBackScope()
                if (loneBack) {
                    when {
                        overlay != null -> RecentsOverlay.onBack(overlay.seq)
                        Prefs.aynBackGestures(applicationContext) -> {
                            backTapPending = true
                            main.removeCallbacks(backSingleRun)
                            main.postDelayed(backSingleRun, DOUBLE_TAP_MS)
                        }
                        else -> worker.post { AynActions.back(applicationContext) }
                    }
                }
            }
            return true
        }

        val code = e.keyCode
        if (recentsKey in trackpadPresses) {
            if (e.action == KeyEvent.ACTION_UP || freshDown) {
                trackpadPresses.remove(recentsKey)
                if (trackpadPresses.none { it.keyCode == code }) TrackpadSession.gamepadKey(code, false)
            }
            if (!freshDown) return true
        }
        if (freshDown) {
            backVolumePresses.remove(recentsKey)
            if (backVolRepeatKey == recentsKey) stopBackVolRepeat()
        } else if (recentsKey in backVolumePresses) {
            if (e.action == KeyEvent.ACTION_UP) {
                backVolumePresses.remove(recentsKey)
                if (backVolRepeatKey == recentsKey) stopBackVolRepeat()
            }
            return true
        }
        if (backPress.consumeVolume(
                key = recentsKey,
                action = e.action,
                freshDown = freshDown,
                allowChord = !held && !homeHeld,
                backVolumeEnabled = ::backVolumeEnabled,
            )
        ) {
            if (freshDown) recentsPresses.stopReplacedRepeat(recentsKey, recentsSession)
            return true
        }
        if (recentsOwner != null) {
            RecentsOverlay.onKeyEvent(applicationContext, e, recentsKey, recentsOwner)
            logVolKey(e, "recents_vol")
            return true
        }
        if (freshDown && !held && !homeHeld && !backHeld && recentsSession != null &&
            RecentsOverlay.onKeyEvent(applicationContext, e, recentsKey, recentsSession)
        ) {
            recentsPresses.record(recentsKey, recentsSession)
            logVolKey(e, "recents_vol")
            return true
        }
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && homeHeld) {
            val scoped = Prefs.aynScopedShoulders(applicationContext)
            if (scoped && code == KeyEvent.KEYCODE_BUTTON_THUMBL) {
                main.removeCallbacks(homeSingleRun)
                main.removeCallbacks(homeScopeSingleRun)
                pendingScopeCode = 0
                homeTapPending = false
                homeCombo = true
                swallowed.add(code)
                worker.post { AynActions.run(applicationContext, AynAction.FOCUS_SWAP) }
                return true
            }
            val d = AynBinds.HOME[code] ?: return false
            main.removeCallbacks(homeSingleRun)
            homeTapPending = false
            homeCombo = true
            homeAt = now
            swallowed.add(code)
            if (!scoped) {
                worker.post { AynActions.home(applicationContext, d) }
            } else if (pendingScopeCode == code) {
                main.removeCallbacks(homeScopeSingleRun)
                pendingScopeCode = 0
                worker.post { AynActions.recentsOn(applicationContext, d) }
            } else {
                flushPendingHomeScope()
                pendingScopeCode = code
                pendingScopeDisplay = d
                main.postDelayed(homeScopeSingleRun, SCOPE_DOUBLE_MS)
            }
            return true
        }
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && backHeld) {
            val volDelta = when (code) {
                KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_DPAD_UP -> 1
                KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_DPAD_DOWN -> -1
                else -> 0
            }
            if (!held &&
                volDelta != 0 &&
                backVolumeEnabled()
            ) {
                main.removeCallbacks(backHoldRun)
                main.removeCallbacks(backSingleRun)
                main.removeCallbacks(backScopeSingleRun)
                pendingBackScopeCode = 0
                backTapPending = false
                backCombo = true
                backAt = now
                backVolumePresses.add(recentsKey)
                recentsPresses.stopReplacedRepeat(recentsKey, recentsSession)
                startBackVolRepeat(recentsKey, volDelta)
                logVolKey(e, "back_vol")
                return true
            }
            val scoped = Prefs.aynScopedShoulders(applicationContext)
            val scopeDisplay = if (scoped) AynBinds.HOME[code] else null
            if (scopeDisplay != null || (scoped && code == KeyEvent.KEYCODE_BUTTON_THUMBL)) {
                main.removeCallbacks(backHoldRun)
                main.removeCallbacks(backSingleRun)
                backTapPending = false
                backCombo = true
                backAt = now
                swallowed.add(code)
                if (scopeDisplay == null) {
                    main.removeCallbacks(backScopeSingleRun)
                    pendingBackScopeCode = 0
                    worker.post { AynActions.run(applicationContext, AynAction.SWAP_WINDOWS) }
                } else if (pendingBackScopeCode == code) {
                    main.removeCallbacks(backScopeSingleRun)
                    pendingBackScopeCode = 0
                    worker.post {
                        AynActions.run(
                            applicationContext,
                            if (scopeDisplay == AynActions.TOP) AynAction.PREV_APP_TOP else AynAction.PREV_APP_BOTTOM,
                        )
                    }
                } else {
                    flushPendingBackScope()
                    pendingBackScopeCode = code
                    pendingBackScopeDisplay = scopeDisplay
                    main.postDelayed(backScopeSingleRun, SCOPE_DOUBLE_MS)
                }
                return true
            }
            val action = AynBinds.backBinds(applicationContext)[code] ?: return false
            main.removeCallbacks(backHoldRun)
            main.removeCallbacks(backSingleRun)
            backTapPending = false
            backCombo = true
            swallowed.add(code)
            worker.post { AynActions.run(applicationContext, action) }
            return true
        }

        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && held) {
            val action = AynBinds.aynBinds(applicationContext)[code] ?: return false
            combo = true
            heldAt = now
            if (action == AynAction.MOUSE) {
                swallowed.add(code)
                if (!trackpadTapDevices.add(e.deviceId)) {
                    clearTrackpadChord(e.deviceId)
                    worker.post { TrackpadSession.toggleFromShortcut(applicationContext) }
                } else {
                    val single = Runnable {
                        if (trackpadTapDevices.remove(e.deviceId)) worker.post {
                            if (action == AynAction.MOUSE) Daemon.toggleMouseEmulation(applicationContext)
                            else TrackpadSession.toggleFromShortcut(applicationContext)
                        }
                        trackpadSingles.remove(e.deviceId)
                    }
                    trackpadSingles[e.deviceId] = single
                    main.postDelayed(single, DOUBLE_TAP_MS)
                }
                return true
            }
            if (action == AynAction.ABSOLUTE_AIM) {
                swallowed.add(code)
                worker.post { TrackpadSession.toggleFromShortcut(applicationContext, absolute = true) }
                return true
            }
            swallowed.add(code)
            if (action in REPEATING) {
                queueBrightness(action)
                startRepeat(code, action)
            } else {
                worker.post { AynActions.run(applicationContext, action) }
            }
            logVolKey(e, "ayn_combo")
            return true
        }
        if (freshDown && !held && !homeHeld && !backHeld && code !in swallowed &&
            TrackpadSession.active && routeTrackpadPress(e)
        ) {
            trackpadPresses.add(recentsKey)
            return true
        }
        if (code in swallowed) {
            // Fresh DOWN on a key whose UP was lost: release it instead of eating every later press.
            if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
                swallowed.remove(code)
                logVolKey(e, "swallowed_reset")
                return false
            }
            if (e.action == KeyEvent.ACTION_UP) {
                swallowed.remove(code)
                if (code == repeatCode) stopRepeat()
                logVolKey(e, "swallowed_up")
            } else {
                logVolKey(e, "swallowed_repeat")
            }
            return true
        }
        logVolKey(e, "pass")
        return false
    }

    private fun clearTrackpadChord(deviceId: Int? = null) {
        val devices = deviceId?.let(::listOf) ?: trackpadSingles.keys.toList()
        devices.forEach { id ->
            trackpadSingles.remove(id)?.let(main::removeCallbacks)
            trackpadTapDevices.remove(id)
        }
    }

    private fun routeTrackpadPress(event: KeyEvent): Boolean {
        val flags = flagsFor(event.deviceId)
        if (flags and (DEV_GAMEPAD or DEV_SHARED_KEYS) == 0) return false
        return TrackpadSession.gamepadKey(event.keyCode, true, sharedKeys = flags and DEV_SHARED_KEYS != 0)
    }

    private fun flagsFor(deviceId: Int): Int {
        val idx = deviceFlags.indexOfKey(deviceId)
        if (idx >= 0) return deviceFlags.valueAt(idx)
        val dev = InputDevice.getDevice(deviceId) ?: return 0
        var flags = 0
        if (dev.vendorId == GPIO_VENDOR) flags = flags or DEV_GPIO
        if (dev.supportsSource(InputDevice.SOURCE_GAMEPAD)) flags = flags or DEV_GAMEPAD
        // Only the mouse daemon's shared keys can feed HID. The HID output is product 0x7433.
        if (dev.vendorId == 0x2020 && dev.productId == 0x7432) flags = flags or DEV_SHARED_KEYS
        deviceFlags.put(deviceId, flags)
        return flags
    }

    private fun isRealAyn(e: KeyEvent): Boolean =
        e.scanCode == AYN_SCAN && (flagsFor(e.deviceId) and DEV_GPIO) != 0

    // gpio-keys (real or the re-send clone) also maps to HOME; only the pad counts.
    private fun isPadHome(e: KeyEvent): Boolean =
        e.keyCode == KeyEvent.KEYCODE_HOME && e.scanCode != AYN_SCAN && (flagsFor(e.deviceId) and DEV_GAMEPAD) != 0

    // B also maps to BACK; only recognize the pad's real Back key (scan 158), not B (305).
    private fun isPadBack(e: KeyEvent): Boolean =
        e.keyCode == KeyEvent.KEYCODE_BACK && e.scanCode == 158 && (flagsFor(e.deviceId) and DEV_GAMEPAD) != 0

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        private const val DEV_GPIO = 1
        private const val DEV_GAMEPAD = 2
        private const val DEV_SHARED_KEYS = 4
        const val AYN_SCAN = 194
        const val GPIO_VENDOR = 0x0001
        const val REPEAT_DELAY_MS = 280L
        const val REPEAT_MS = 65L
        const val APP_VOL_REPEAT_MS = 120L
        const val DOUBLE_TAP_MS = 260L
        const val HOLD_MS = 450L
        const val SCOPE_DOUBLE_MS = 280L
        const val AYN_STALE_MS = 8000L
        const val MOD_STALE_MS = 5000L
        val REPEATING = setOf(AynAction.BRIGHTNESS_UP, AynAction.BRIGHTNESS_DOWN)
    }
}

internal class RecentsKeyPresses(private val onReplaced: (Key, Long) -> Unit) {
    data class Key(val deviceId: Int, val keyCode: Int, val scanCode: Int)

    private val owners = mutableMapOf<Key, Long>()

    fun record(key: Key, session: Long) {
        owners[key] = session
    }

    fun removeDevice(deviceId: Int) {
        owners.keys.removeAll { it.deviceId == deviceId }
    }

    // A captured DOWN can replace a repeat started by another event receiver.
    fun stopReplacedRepeat(key: Key, session: Long?) {
        if (session != null) onReplaced(key, session)
    }

    fun followUp(key: Key, action: Int, repeatCount: Int): Long? = when (action) {
        KeyEvent.ACTION_UP -> owners.remove(key)
        KeyEvent.ACTION_DOWN -> if (repeatCount > 0) owners[key] else {
            stopReplacedRepeat(key, owners.remove(key))
            null
        }
        else -> null
    }
}

internal class PadBackPress {
    var key: RecentsKeyPresses.Key? = null
        private set
    var overlay: RecentsOverlay.BackSession? = null
        private set
    val pendingRequest get() = overlay?.takeUnless { it.attached }?.seq
    private val expiredRequests = mutableMapOf<RecentsKeyPresses.Key, RecentsOverlay.BackSession>()
    private val consumedVolumePresses = HashSet<RecentsKeyPresses.Key>()

    fun expire(modifierStale: Boolean, hasSession: (RecentsOverlay.BackSession) -> Boolean): Boolean {
        expiredRequests.values.removeAll { !hasSession(it) }
        val owner = key ?: return false
        val session = overlay
        if (session != null && !hasSession(session)) return true
        if (!modifierStale) return false
        if (session != null && !session.attached) expiredRequests[owner] = session
        return true
    }

    fun takeExpiredRequest(key: RecentsKeyPresses.Key): Long? = expiredRequests.remove(key)?.seq

    fun consumeVolume(
        key: RecentsKeyPresses.Key,
        action: Int,
        freshDown: Boolean,
        allowChord: Boolean,
        backVolumeEnabled: () -> Boolean,
    ): Boolean {
        if (freshDown) {
            consumedVolumePresses.remove(key)
            if (pendingRequest == null || !allowChord) return false
            val isVolume = when (key.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> true
                else -> false
            }
            if (!isVolume || !backVolumeEnabled()) return false
            return consumedVolumePresses.add(key)
        }
        // Chord follow-ups can carry the downTime of the last key pressed on the device.
        return when (action) {
            KeyEvent.ACTION_DOWN -> key in consumedVolumePresses
            KeyEvent.ACTION_UP -> consumedVolumePresses.remove(key)
            else -> false
        }
    }

    fun removeDevice(deviceId: Int) {
        consumedVolumePresses.removeAll { it.deviceId == deviceId }
        expiredRequests.keys.removeAll { it.deviceId == deviceId }
    }

    fun start(key: RecentsKeyPresses.Key, overlay: RecentsOverlay.BackSession?): Boolean {
        expiredRequests.remove(key)
        if (this.key != null) return false
        this.key = key
        this.overlay = overlay
        return true
    }

    fun clear() {
        key = null
        overlay = null
    }
}
