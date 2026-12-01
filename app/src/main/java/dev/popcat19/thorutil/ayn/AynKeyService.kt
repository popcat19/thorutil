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
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Rotation
import dev.popcat19.thorutil.audio.AppVolumeController
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.recents.RecentsOverlay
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
    private var backSwallowedByRecents = false
    private var backRecentsDeferredClose = false
    private val swallowed = HashSet<Int>()
    private var heldAt = 0L
    private var homeAt = 0L
    private var backAt = 0L
    private val pendingBrightness = AtomicInteger(0)
    private val brightnessBusy = AtomicBoolean(false)
    private val pendingAppVol = AtomicInteger(0)
    private val appVolBusy = AtomicBoolean(false)
    private val appVolRepeatFlag = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private val deviceFlags = SparseIntArray()
    private val inputListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) = deviceFlags.delete(id)
        override fun onInputDeviceRemoved(id: Int) = deviceFlags.delete(id)
        override fun onInputDeviceChanged(id: Int) = deviceFlags.delete(id)
    }
    private var repeatCode = 0
    private var repeatTask: Runnable? = null
    private var backVolRepeatCode = 0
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

    private val appVolDrain: Runnable = object : Runnable {
        override fun run() {
            try {
                while (true) {
                    val delta = pendingAppVol.getAndSet(0)
                    if (delta == 0) break
                    val rep = appVolRepeatFlag.getAndSet(false)
                    AppVolumeController.stepFocusedApp(applicationContext, delta, fromRepeat = rep)
                }
            } finally {
                appVolBusy.set(false)
                if (pendingAppVol.get() != 0 && appVolBusy.compareAndSet(false, true)) {
                    worker.post(this)
                }
            }
        }
    }

    private fun queueAppVol(delta: Int, fromRepeat: Boolean = false) {
        if (fromRepeat && (appVolBusy.get() || pendingAppVol.get() != 0)) return
        if (fromRepeat) appVolRepeatFlag.set(true)
        pendingAppVol.addAndGet(delta)
        if (appVolBusy.compareAndSet(false, true)) {
            worker.post(appVolDrain)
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

    private fun dispatchAppVol(delta: Int, fromRepeat: Boolean) {
        if (RecentsOverlay.isOpen()) {
            RecentsOverlay.stepSelectedVolume(applicationContext, delta)
        } else {
            queueAppVol(delta, fromRepeat = fromRepeat)
        }
    }

    private fun startBackVolRepeat(code: Int, delta: Int) {
        stopBackVolRepeat()
        backVolRepeatCode = code
        val task = object : Runnable {
            override fun run() {
                if (!backHeld) return stopBackVolRepeat()
                backAt = android.os.SystemClock.uptimeMillis()
                dispatchAppVol(delta, fromRepeat = true)
                main.postDelayed(this, APP_VOL_REPEAT_MS)
            }
        }
        backVolRepeatTask = task
        main.postDelayed(task, REPEAT_DELAY_MS)
    }

    private fun stopBackVolRepeat() {
        backVolRepeatTask?.let { main.removeCallbacks(it) }
        backVolRepeatTask = null
        backVolRepeatCode = 0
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
        pendingScopeCode = 0
        pendingBackScopeCode = 0
        backSwallowedByRecents = false
        backRecentsDeferredClose = false
        RecentsOverlay.setBackModifierHeld(false)
        stopRepeat()
        stopBackVolRepeat()
        pendingBrightness.set(0)
        pendingAppVol.set(0)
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
    // stuck and hijacking Vol and shoulders. Expire modifiers idle past their window; a late UP
    // is then treated as a combo release so it fires nothing.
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
        if (backHeld && now - backAt > MOD_STALE_MS) {
            backHeld = false
            backCombo = true
            backSwallowedByRecents = false
            backRecentsDeferredClose = false
            RecentsOverlay.setBackModifierHeld(false)
            main.removeCallbacks(backHoldRun)
            stopBackVolRepeat()
        } else if (backSwallowedByRecents && !RecentsOverlay.isOpen() && now - backAt > MOD_STALE_MS) {
            backSwallowedByRecents = false
            backRecentsDeferredClose = false
            RecentsOverlay.setBackModifierHeld(false)
        }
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
        if (isPadBack(e)) {
            val backVolOn = Prefs.appVolumeEnabled(applicationContext) && Prefs.appVolumeBackVol(applicationContext)
            if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && RecentsOverlay.isOpen()) {
                stopBackVolRepeat()
                main.removeCallbacks(backSingleRun)
                main.removeCallbacks(backHoldRun)
                backTapPending = false
                backSwallowedByRecents = true
                if (backVolOn) {
                    // Defer Recents close until Back UP so Back + Vol / Back + D-pad/stick Up/Down
                    // can adjust the highlighted app's volume without dismissing Recents.
                    backHeld = true
                    backAt = now
                    backCombo = false
                    backRecentsDeferredClose = true
                    RecentsOverlay.setBackModifierHeld(true)
                } else {
                    backHeld = false
                    backCombo = true
                    backRecentsDeferredClose = false
                    RecentsOverlay.setBackModifierHeld(false)
                    RecentsOverlay.onBack(applicationContext)
                }
                return true
            }
            if (backSwallowedByRecents) {
                if (e.action == KeyEvent.ACTION_UP) {
                    val usedInOverlay = RecentsOverlay.consumeBackModifierUsed()
                    val shouldClose = backRecentsDeferredClose && !backCombo && !usedInOverlay && RecentsOverlay.isOpen()
                    backSwallowedByRecents = false
                    backRecentsDeferredClose = false
                    backHeld = false
                    stopBackVolRepeat()
                    if (shouldClose) RecentsOverlay.onBack(applicationContext)
                    return true
                }
                if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && !RecentsOverlay.isOpen()) {
                    // Self-heal if Back UP was lost while Recents closed externally.
                    backSwallowedByRecents = false
                    backRecentsDeferredClose = false
                    RecentsOverlay.setBackModifierHeld(false)
                } else {
                    return true
                }
            }
            val gest = Prefs.aynBackGestures(applicationContext)
            when (e.action) {
                KeyEvent.ACTION_DOWN -> if (e.repeatCount == 0) {
                    backHeld = true
                    backAt = now
                    if (gest && backTapPending) {
                        main.removeCallbacks(backSingleRun)
                        main.removeCallbacks(backHoldRun)
                        backTapPending = false
                        backCombo = true
                        worker.post { AynActions.run(applicationContext, AynAction.PREV_APP) }
                    } else {
                        backCombo = false
                        // Only arm Back-hold Swap when no Back+Vol modifier combo is active (or hold is still valid if pressed past HOLD_MS).
                        if (gest && !(Prefs.appVolumeEnabled(applicationContext) && Prefs.appVolumeBackVol(applicationContext))) {
                            main.removeCallbacks(backHoldRun)
                            main.postDelayed(backHoldRun, HOLD_MS)
                        }
                    }
                }
                KeyEvent.ACTION_UP -> {
                    backHeld = false
                    stopBackVolRepeat()
                    main.removeCallbacks(backHoldRun)
                    flushPendingBackScope()
                    if (!backCombo) {
                        if (gest) {
                            backTapPending = true
                            main.removeCallbacks(backSingleRun)
                            main.postDelayed(backSingleRun, DOUBLE_TAP_MS)
                        } else {
                            worker.post { AynActions.back(applicationContext) }
                        }
                    }
                }
            }
            return true
        }

        val code = e.keyCode
        if (!held && !homeHeld && !backHeld && RecentsOverlay.isOpen()) {
            if (RecentsOverlay.onKeyEvent(applicationContext, e)) {
                if (e.action == KeyEvent.ACTION_DOWN) swallowed.add(code)
                else if (e.action == KeyEvent.ACTION_UP) swallowed.remove(code)
                logVolKey(e, "recents_vol")
                return true
            }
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
                Prefs.appVolumeEnabled(applicationContext) &&
                Prefs.appVolumeBackVol(applicationContext)
            ) {
                main.removeCallbacks(backHoldRun)
                main.removeCallbacks(backSingleRun)
                main.removeCallbacks(backScopeSingleRun)
                pendingBackScopeCode = 0
                backTapPending = false
                backCombo = true
                backAt = now
                swallowed.add(code)
                dispatchAppVol(volDelta, fromRepeat = false)
                startBackVolRepeat(code, volDelta)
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
                if (code == backVolRepeatCode) stopBackVolRepeat()
                RecentsOverlay.onKeyUp(code)
                logVolKey(e, "swallowed_up")
            } else {
                logVolKey(e, "swallowed_repeat")
            }
            return true
        }
        logVolKey(e, "pass")
        return false
    }

    private fun flagsFor(deviceId: Int): Int {
        val idx = deviceFlags.indexOfKey(deviceId)
        if (idx >= 0) return deviceFlags.valueAt(idx)
        val dev = InputDevice.getDevice(deviceId) ?: return 0
        var flags = 0
        if (dev.vendorId == GPIO_VENDOR) flags = flags or DEV_GPIO
        if (dev.supportsSource(InputDevice.SOURCE_GAMEPAD)) flags = flags or DEV_GAMEPAD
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
