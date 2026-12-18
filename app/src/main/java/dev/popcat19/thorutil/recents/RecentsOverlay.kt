package dev.popcat19.thorutil.recents

import dev.popcat19.thorutil.features.assembly
import dev.popcat19.thorutil.features.BackSession
import dev.popcat19.thorutil.features.InputKey
import dev.popcat19.thorutil.features.RecentsKeyPresses
import dev.popcat19.thorutil.features.RecentsPort
import android.animation.ObjectAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.compose.ui.graphics.toArgb
import androidx.core.widget.doAfterTextChanged
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.PinMode
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.Rotation
import dev.popcat19.thorutil.audio.AppVolumeCodec
import dev.popcat19.thorutil.audio.AppVolumeController
import dev.popcat19.thorutil.audio.AppVolumeEntry
import dev.popcat19.thorutil.audio.AppVolumeStore
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.feedback.FeedbackType
import dev.popcat19.thorutil.launcher.LauncherActions
import dev.popcat19.thorutil.launcher.LauncherApp
import dev.popcat19.thorutil.launcher.LauncherApps
import dev.popcat19.thorutil.launcher.LauncherStore
import dev.popcat19.thorutil.launcher.LauncherUsage
import dev.popcat19.thorutil.pmd.PmdAtomTokens
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdColor
import dev.popcat19.thorutil.pmd.PmdDisplayScale
import dev.popcat19.thorutil.pmd.PmdFonts
import dev.popcat19.thorutil.pmd.PmdPalette
import dev.popcat19.thorutil.pmd.PmdPromptFooterBar
import dev.popcat19.thorutil.pmd.PmdPromptItem
import dev.popcat19.thorutil.pmd.PmdPrompts
import dev.popcat19.thorutil.pmd.NavPolicy
import dev.popcat19.thorutil.pmd.PmdDirection
import dev.popcat19.thorutil.pmd.Stratified
import dev.popcat19.thorutil.pmd.PmdScroll
import dev.popcat19.thorutil.pmd.PmdSearchShell
import dev.popcat19.thorutil.pmd.resolvePmdInputArgb
import dev.popcat19.thorutil.recents.RecentsViews.dp
import dev.popcat19.thorutil.recents.RecentsViews.noFocus
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class RecentsTab(val label: String) {
    TOP("Top"),
    BOTTOM("Bottom"),
    ALL("All"),
}

internal object RecentsOverlay : RecentsPort {
    private const val TAG = "ThorUtil/Recents"
    private const val REPEAT_DELAY_MS = NavPolicy.repeatDelayMs
    private const val REPEAT_MS = NavPolicy.repeatIntervalMs
    private const val VOLUME_REPEAT_DELAY_MS = 280L
    private const val CLEAR_CONFIRM_MS = 2_500L
    private const val OUTSIDE_TAP_GRACE_MS = 450L
    private const val HAT_THRESH = 0.5f
    private const val STICK_ENTER = NavPolicy.threshold
    private const val STICK_EXIT = 0.30f
    private const val STICK_X_ENTER = 0.72f
    private const val STICK_X_DOMINANCE = 1.4f
    private const val RIGHT_STICK_DEADZONE = 0.25f
    private const val RIGHT_STICK_TICK_MS = 16L
    private const val RIGHT_STICK_MAX_DP_PER_TICK = 12f
    private const val TRIGGER_ENTER = 0.35f
    private const val TRIGGER_EXIT = 0.15f
    private const val TRIGGER_DEBOUNCE_MS = 220L

    private enum class NavDir { NONE, UP, DOWN, LEFT, RIGHT }

    private val main = Handler(Looper.getMainLooper())
    private val sessionSeq = AtomicLong(0L)
    private val mutateSeq = AtomicLong(0L)
    private val sessionLock = Any()
    private var pendingSessionSeq: Long? = null
    private var suppressedDisplay: Int? = null

    @Volatile
    private var shownSessionSeq = 0L

    @Volatile
    private var openFlag = false

    @Volatile
    private var imeActive = false

    @Volatile
    private var lastAppCtx: Context? = null

    @Volatile
    private var backModifierHeld = false

    @Volatile
    private var backModifierConsumed = false

    // Main-thread only state.
    private var appCtx: Context? = null
    private var wm: WindowManager? = null
    private var rootView: FrameLayout? = null
    private var scrollView: ScrollView? = null
    private var listContainer: LinearLayout? = null
    private var searchRowView: PmdSearchShell? = null
    private var searchIconView: ImageView? = null
    private var searchInput: EditText? = null
    private var searchClearBtn: ImageButton? = null
    private var tabViews: Map<RecentsTab, RecentsTabViews> = emptyMap()
    private var headerClearSlot: FrameLayout? = null
    private var inspectorContainer: LinearLayout? = null
    private var compactVolumeSlot: FrameLayout? = null
    private var activeVolumeViews: RecentsVolumeViews? = null
    private var actionDockScroll: HorizontalScrollView? = null
    private var actionDockRow: LinearLayout? = null
    private var footerBarView: PmdPromptFooterBar? = null
    private var rowHolders: List<RecentsRowHolder> = emptyList()
    private var pmd: PmdPalette = PmdColor.generate(PmdColor.DEFAULT_HUE, dark = true)
    private var isDualPane = false
    private var appVolumeOn = false
    private var playingPkgs: Set<String> = emptySet()
    private var imeOpenedAt = 0L
    private var imeShowSeq = 0L

    private var overlayDisplay = AynActions.TOP
    private var activeTab = RecentsTab.TOP
    private var allTasks: List<RecentsTask> = emptyList()
    private var installedApps: List<LauncherApp> = emptyList()
    private var usageScores: Map<String, Double> = emptyMap()
    private var shownItems: List<RecentsItem> = emptyList()
    private var selectedIndex = 0
    private var lockedPkgs: Set<String> = emptySet()
    private var favoritePkgs: Set<String> = emptySet()
    private var searchQuery = ""
    private var clearConfirmPending = false

    private var shownAt = 0L
    private var outsideDownValid = false
    private var imeWasVisible = false
    private var imeBottomInset = 0
    private var keyRepeatKey: InputKey? = null
    private var keyRepeatTask: Runnable? = null
    private var volRepeatKey: InputKey? = null
    private var volRepeatTask: Runnable? = null
    private var motionDir = NavDir.NONE
    private var motionRepeatTask: Runnable? = null
    private var rightStickY = 0f
    private var rightStickTask: Runnable? = null
    private var scrollAnim: ObjectAnimator? = null
    private var scrollTargetY: Int? = null
    private var l2DigitalDown = false
    private var l2AnalogDown = false
    private var l2LastFireAt = 0L
    private var r2DigitalDown = false
    private var r2AnalogDown = false
    private var r2LastFireAt = 0L

    private val clearConfirmTimeout = Runnable {
        if (clearConfirmPending) {
            clearConfirmPending = false
            updateControlsAndFooter()
        }
    }

    private val audioListener: () -> Unit = {
        if (openFlag && appVolumeOn) {
            main.post {
                if (!openFlag || !appVolumeOn) return@post
                val app = appCtx ?: return@post
                val wctx = rootView?.context ?: return@post
                playingPkgs = AppVolumeController.playingPackages()
                shownItems.forEachIndexed { idx, item ->
                    val entry = AppVolumeStore.getOrNull(app, item.pkg)
                    rowHolders.getOrNull(idx)?.let { holder ->
                        RecentsViews.styleRowVolumeBadge(wctx, pmd, holder.volBadge, entry, item.pkg in playingPkgs)
                    }
                }
                val selected = shownItems.getOrNull(selectedIndex)
                if (selected != null) {
                    activeVolumeViews?.let {
                        RecentsViews.updateVolumeViews(wctx, pmd, it, AppVolumeStore.get(app, selected.pkg))
                    }
                }
            }
        }
    }

    private fun buzz(ctx: Context, value: Boolean) {
        if (Feedback.hapticOn(ctx, FeedbackType.RECENTS)) {
            Feedback.buzz(ctx, Feedback.hapticFor(ctx, value))
        }
    }

    override fun isOpen(): Boolean = openFlag

    override fun attachedSession(): Long? = shownSessionSeq.takeIf { it != 0L }

    override fun backSession(): BackSession? = synchronized(sessionLock) {
        attachedSession()?.let { BackSession(it, attached = true) }
            ?: pendingSessionSeq?.let { BackSession(it, attached = false) }
    }

    override fun hasBackSession(session: BackSession): Boolean = synchronized(sessionLock) {
        session.isCurrent(shownSessionSeq, pendingSessionSeq)
    }

    override fun cancelBackSession(seq: Long) {
        synchronized(sessionLock) {
            when (seq) {
                pendingSessionSeq -> {
                    pendingSessionSeq = null
                    suppressedDisplay = null
                    openFlag = shownSessionSeq != 0L
                }
                shownSessionSeq -> hideShownSession()
            }
        }
    }

    private fun hideShownSession() {
        shownSessionSeq = 0L
        openFlag = pendingSessionSeq != null
        removeOnMain()
        releaseFocusWhenHidden(lastAppCtx)
    }

    override fun dismissOnDisplay(display: Int) {
        synchronized(sessionLock) {
            if (pendingSessionSeq != null) suppressedDisplay = display
            if (shownSessionSeq == 0L || overlayDisplay != display) return
            hideShownSession()
        }
    }

    override fun toggle(ctx: Context, display: Int?) {
        synchronized(sessionLock) {
            if (openFlag) dismiss() else open(ctx, display)
        }
    }

    override fun open(ctx: Context, display: Int?) {
        val app = ctx.applicationContext
        val seq = synchronized(sessionLock) {
            lastAppCtx = app
            sessionSeq.incrementAndGet().also {
                pendingSessionSeq = it
                suppressedDisplay = null
                openFlag = true
            }
        }
        Bg.post {
            if (sessionSeq.get() != seq) return@post
            val locked = AynActions.lockedDisplay()
            val targetDisplay = when {
                locked != null -> if (locked == AynActions.BOTTOM) AynActions.TOP else AynActions.BOTTOM
                display != null -> display
                else -> AynActions.targetDisplay(app)
            }
            val tasks = RecentsTasks.query(app)
            val pkgs = Prefs.recentsLockedPackages(app)
            val favs = LauncherStore.favorites(app).toHashSet()
            val quickScores = LauncherUsage.scores(app, refreshSystem = false)
            val volOn = Prefs.appVolumeEnabled(app)
            val playing = if (volOn) {
                AppVolumeController.refreshActive(app)
                AppVolumeController.playingPackages()
            } else {
                emptySet()
            }
            main.post {
                synchronized(sessionLock) {
                    if (pendingSessionSeq != seq) return@post
                    pendingSessionSeq = null
                    if (suppressedDisplay == targetDisplay) {
                        suppressedDisplay = null
                        openFlag = shownSessionSeq != 0L
                        return@post
                    }
                    suppressedDisplay = null
                    DiagLog.log(
                        "recents",
                        DiagDomain.STATE,
                        "open",
                        mapOf("disp" to targetDisplay, "tasks" to tasks.size, "locked" to pkgs.size),
                    )
                    if (!showOnMain(app, targetDisplay, tasks, pkgs, favs, quickScores, volOn, playing)) {
                        dismiss()
                        return@post
                    }
                    shownSessionSeq = seq
                }
                // Only an attached window can acquire input or receive its catalog results.
                Bg.post {
                    if (!AynActions.acquireFocusLockOverride(app, targetDisplay) { shownSessionSeq == seq }) return@post
                    val apps = LauncherApps.load(app)
                    val freshScores = LauncherUsage.scores(app, refreshSystem = true)
                    main.post {
                        if (shownSessionSeq != seq) return@post
                        installedApps = apps
                        usageScores = freshScores
                        if (searchQuery.isNotBlank()) rebuildList(keepSelection = true)
                    }
                }
            }
        }
    }

    override fun dismiss(releaseInput: Boolean) {
        synchronized(sessionLock) {
            val wasOpen = openFlag
            val wasIme = imeActive
            sessionSeq.incrementAndGet()
            pendingSessionSeq = null
            suppressedDisplay = null
            shownSessionSeq = 0L
            openFlag = false
            imeActive = false
            if (wasOpen) {
                DiagLog.log(
                    "recents",
                    DiagDomain.STATE,
                    "dismiss",
                    mapOf("disp" to overlayDisplay, "wasIme" to wasIme, "releaseInput" to releaseInput),
                )
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                removeOnMain()
            } else {
                main.post { if (shownSessionSeq == 0L) removeOnMain() }
            }
            if (releaseInput) releaseFocusWhenHidden(lastAppCtx)
        }
    }

    private fun releaseFocusWhenHidden(app: Context?) {
        if (app != null) Bg.post { AynActions.releaseFocusLockOverride(app) { shownSessionSeq == 0L } }
    }

    fun refreshIfOpen(ctx: Context) {
        if (!openFlag) return
        val app = ctx.applicationContext
        val seq = sessionSeq.get()
        val mseq = mutateSeq.get()
        Bg.post {
            val tasks = RecentsTasks.query(app)
            val pkgs = Prefs.recentsLockedPackages(app)
            val favs = LauncherStore.favorites(app).toHashSet()
            main.post {
                if (!openFlag || sessionSeq.get() != seq || mutateSeq.get() != mseq) return@post
                allTasks = tasks
                lockedPkgs = pkgs
                favoritePkgs = favs
                rebuildList(keepSelection = true)
            }
        }
    }

    override fun onDisplayChanged() {
        if (openFlag) dismiss()
    }

    override fun onBack(seq: Long) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (shownSessionSeq == seq) handleBackOnMain(seq)
        } else {
            main.post { if (shownSessionSeq == seq) handleBackOnMain(seq) }
        }
    }

    override fun selectedVolumeStep(ctx: Context, seq: Long, delta: Int): (() -> Boolean)? {
        val pkg = shownItems.getOrNull(selectedIndex)?.pkg ?: return null
        return {
            val current = shownSessionSeq == seq && appVolumeOn && shownItems.getOrNull(selectedIndex)?.pkg == pkg
            if (current) stepSelectedVolumeOnMain(ctx, delta)
            current
        }
    }

    override fun setBackModifierHeld(held: Boolean) {
        backModifierHeld = held
        if (held) backModifierConsumed = false
    }

    override fun consumeBackModifierUsed(): Boolean {
        val used = backModifierConsumed
        backModifierConsumed = false
        backModifierHeld = false
        return used
    }

    override fun stopReplacedKeyRepeat(key: InputKey, seq: Long) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (shownSessionSeq == seq) stopKeyRepeatsFor(key)
        } else {
            main.post { if (shownSessionSeq == seq) stopKeyRepeatsFor(key) }
        }
    }

    private fun stopKeyRepeatsFor(key: InputKey) {
        if (key == keyRepeatKey) stopKeyRepeat()
        if (key == volRepeatKey) stopVolRepeat()
    }

    override fun onKeyEvent(ctx: Context, e: KeyEvent, key: InputKey, seq: Long): Boolean {
        if (shownSessionSeq != seq) return false
        val code = key.keyCode
        val imeOn = imeActive
        val isCtrlClear = e.isCtrlPressed && (code == KeyEvent.KEYCODE_U || code == KeyEvent.KEYCODE_W)
        val isDirectText = !imeOn && (
            code == KeyEvent.KEYCODE_DEL ||
                code == KeyEvent.KEYCODE_FORWARD_DEL ||
                isPrintableKey(e)
            )
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 &&
            !isHandledKey(code, imeOn) && !isCtrlClear && !isDirectText
        ) return false

        val app = ctx.applicationContext
        val action = e.action
        val repeat = e.repeatCount
        val unicode = if (isDirectText && isPrintableKey(e)) e.unicodeChar else 0
        if (Looper.myLooper() == Looper.getMainLooper()) {
            handleKeyEventOnMain(app, key, action, repeat, unicode, isCtrlClear, isDirectText)
        } else {
            main.post {
                if (shownSessionSeq == seq) handleKeyEventOnMain(app, key, action, repeat, unicode, isCtrlClear, isDirectText)
            }
        }
        return true
    }

    private fun isPrintableKey(e: KeyEvent): Boolean {
        if (e.isCtrlPressed || e.isAltPressed || e.isMetaPressed) return false
        val code = e.keyCode
        if (code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER ||
            code == KeyEvent.KEYCODE_TAB || code == KeyEvent.KEYCODE_ESCAPE
        ) return false
        val ch = e.unicodeChar
        return ch != 0 && !Character.isISOControl(ch)
    }

    private fun isHandledKey(code: Int, imeOn: Boolean): Boolean = when (code) {
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_BUTTON_L1,
        KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_BUTTON_L2,
        KeyEvent.KEYCODE_BUTTON_THUMBL,
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_BUTTON_B,
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_ESCAPE,
        KeyEvent.KEYCODE_BUTTON_X,
        KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_BUTTON_SELECT,
        KeyEvent.KEYCODE_BUTTON_R2,
        KeyEvent.KEYCODE_BUTTON_THUMBR,
        KeyEvent.KEYCODE_SEARCH -> true
        KeyEvent.KEYCODE_VOLUME_UP,
        KeyEvent.KEYCODE_VOLUME_DOWN -> appVolumeOn && shownItems.isNotEmpty()
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT -> !imeOn
        else -> false
    }

    private fun handleKeyEventOnMain(
        ctx: Context,
        key: InputKey,
        action: Int,
        repeatCount: Int,
        unicode: Int,
        isCtrlClear: Boolean,
        isDirectText: Boolean,
    ) {
        val code = key.keyCode
        if (action == KeyEvent.ACTION_UP) {
            stopKeyRepeatsFor(key)
            if (code == KeyEvent.KEYCODE_BUTTON_L2) l2DigitalDown = false
            if (code == KeyEvent.KEYCODE_BUTTON_R2) r2DigitalDown = false
            return
        }
        if (!openFlag || action != KeyEvent.ACTION_DOWN) return
        if (isCtrlClear) {
            if (repeatCount == 0) clearQueryOnMain()
            return
        }
        if (isDirectText && !imeActive) {
            cancelClearConfirm()
            when {
                code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_FORWARD_DEL -> {
                    val ed = searchInput ?: return
                    val cur = ed.text
                    if (cur.isNotEmpty()) cur.delete(cur.length - 1, cur.length)
                }
                unicode != 0 -> {
                    searchInput?.append(String(Character.toChars(unicode)))
                }
            }
            return
        }
        if (repeatCount > 0) return
        handleKeyDownOnMain(ctx, key)
    }

    private fun onMotionEventOnMain(ctx: Context, e: MotionEvent): Boolean {
        if (!openFlag) return false
        if ((e.source and InputDevice.SOURCE_CLASS_JOYSTICK) == 0) return false
        if (e.action != MotionEvent.ACTION_MOVE) return true

        val hatX = e.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val stickX = e.getAxisValue(MotionEvent.AXIS_X)
        val stickY = e.getAxisValue(MotionEvent.AXIS_Y)

        val newDir = resolveNavDir(hatX, hatY, stickX, stickY, motionDir)
        if (newDir != motionDir) {
            stopMotionRepeat()
            motionDir = newDir
            if (newDir != NavDir.NONE) cancelClearConfirm()
            val modVol = backModifierHeld && appVolumeOn && shownItems.isNotEmpty()
            when (newDir) {
                NavDir.UP -> if (modVol) {
                    backModifierConsumed = true
                    startMotionVolRepeat(ctx, NavDir.UP, 1)
                } else {
                    moveSelection(PmdDirection.UP.delta, wrap = NavPolicy.freshWrap, instantScroll = false)
                    startMotionRepeat(NavDir.UP, PmdDirection.UP.delta)
                }
                NavDir.DOWN -> if (modVol) {
                    backModifierConsumed = true
                    startMotionVolRepeat(ctx, NavDir.DOWN, -1)
                } else {
                    moveSelection(PmdDirection.DOWN.delta, wrap = NavPolicy.freshWrap, instantScroll = false)
                    startMotionRepeat(NavDir.DOWN, PmdDirection.DOWN.delta)
                }
                NavDir.LEFT -> if (!imeActive && !modVol) stepTab(PmdDirection.LEFT.delta)
                NavDir.RIGHT -> if (!imeActive && !modVol) stepTab(PmdDirection.RIGHT.delta)
                NavDir.NONE -> Unit
            }
        }

        // Passive right-stick vertical scrolling without moving selection.
        updateRightStickScroll(e.getAxisValue(MotionEvent.AXIS_RZ))

        // Gamepads often emit both BTN_TL2/BTN_TR2 keys and AXIS_LTRIGGER/RTRIGGER on one pull.
        // Deduplicate digital and analog edges into a single latched press per trigger.
        val l2 = max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))
        if (!l2AnalogDown && l2 >= TRIGGER_ENTER) {
            val wasPressed = l2DigitalDown
            l2AnalogDown = true
            if (!wasPressed) fireL2OnMain(ctx)
        } else if (l2AnalogDown && l2 < TRIGGER_EXIT) {
            l2AnalogDown = false
        }

        val r2 = max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))
        if (!r2AnalogDown && r2 >= TRIGGER_ENTER) {
            val wasPressed = r2DigitalDown
            r2AnalogDown = true
            if (!wasPressed) fireR2OnMain(ctx)
        } else if (r2AnalogDown && r2 < TRIGGER_EXIT) {
            r2AnalogDown = false
        }

        return true
    }

    private fun resolveNavDir(
        hatX: Float,
        hatY: Float,
        stickX: Float,
        stickY: Float,
        prev: NavDir,
    ): NavDir {
        if (abs(hatY) >= HAT_THRESH || abs(hatX) >= HAT_THRESH) {
            return if (abs(hatY) >= abs(hatX)) {
                if (hatY < 0f) NavDir.UP else NavDir.DOWN
            } else {
                if (hatX < 0f) NavDir.LEFT else NavDir.RIGHT
            }
        }
        val ax = abs(stickX)
        val ay = abs(stickY)
        when (prev) {
            NavDir.UP -> if (stickY <= -STICK_EXIT && ay >= ax * 0.7f) return NavDir.UP
            NavDir.DOWN -> if (stickY >= STICK_EXIT && ay >= ax * 0.7f) return NavDir.DOWN
            NavDir.LEFT -> if (stickX <= -STICK_EXIT && ax >= ay * STICK_X_DOMINANCE) return NavDir.LEFT
            NavDir.RIGHT -> if (stickX >= STICK_EXIT && ax >= ay * STICK_X_DOMINANCE) return NavDir.RIGHT
            NavDir.NONE -> Unit
        }
        if (ay >= STICK_ENTER && ay >= ax) {
            return if (stickY < 0f) NavDir.UP else NavDir.DOWN
        }
        if (ax >= STICK_X_ENTER && ax > ay * STICK_X_DOMINANCE) {
            return if (stickX < 0f) NavDir.LEFT else NavDir.RIGHT
        }
        return NavDir.NONE
    }

    private fun handleKeyDownOnMain(ctx: Context, key: InputKey) {
        val code = Stratified.logicalCode(key.keyCode)
        val wasPending = clearConfirmPending
        if (code != KeyEvent.KEYCODE_BUTTON_R2 && code != KeyEvent.KEYCODE_BUTTON_THUMBR) {
            cancelClearConfirm()
        }
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                val delta = checkNotNull(Stratified.direction(code)).delta
                moveSelection(delta, wrap = NavPolicy.freshWrap, instantScroll = false)
                startKeyRepeat(key, delta)
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BUTTON_L1 -> stepTab(PmdDirection.LEFT.delta)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_R1 -> stepTab(PmdDirection.RIGHT.delta)
            KeyEvent.KEYCODE_BUTTON_L2 -> {
                val wasPressed = l2DigitalDown || l2AnalogDown
                l2DigitalDown = true
                if (!wasPressed) fireL2OnMain(ctx)
            }
            KeyEvent.KEYCODE_BUTTON_THUMBL -> fireL2OnMain(ctx)
            KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_SEARCH -> handleSearchToggleOnMain()
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (imeActive && shownItems.isEmpty() &&
                    (code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER)
                ) {
                    closeImeOnMain()
                } else {
                    dispatchAction(ctx, RecentsActionId.PRIMARY)
                }
            }
            KeyEvent.KEYCODE_BUTTON_X -> dispatchAction(ctx, RecentsActionId.CLOSE)
            KeyEvent.KEYCODE_BUTTON_START -> dispatchAction(ctx, RecentsActionId.MOVE_OR_LAUNCH_OTHER)
            KeyEvent.KEYCODE_BUTTON_SELECT -> dispatchAction(ctx, RecentsActionId.APP_INFO)
            KeyEvent.KEYCODE_BUTTON_R2 -> {
                val wasPressed = r2DigitalDown || r2AnalogDown
                r2DigitalDown = true
                if (!wasPressed) fireR2OnMain(ctx)
            }
            KeyEvent.KEYCODE_BUTTON_THUMBR -> fireR2OnMain(ctx)
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> {
                if (appVolumeOn && shownItems.isNotEmpty()) {
                    val delta = if (code == KeyEvent.KEYCODE_VOLUME_UP) 1 else -1
                    stepSelectedVolumeOnMain(ctx, delta)
                    startVolRepeat(ctx, key, delta)
                }
            }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                if (!wasPending) handleBackOnMain()
            }
        }
    }

    private fun handleBackOnMain(owner: Long? = null) {
        val outcome = RecentsState.resolveBack(clearConfirmPending, imeActive, searchQuery.isNotEmpty())
        DiagLog.log(
            "recents",
            DiagDomain.INPUT,
            "back",
            mapOf(
                "outcome" to outcome.name,
                "imeActive" to imeActive,
                "clearConfirm" to clearConfirmPending,
                "qLen" to searchQuery.length,
            ),
        )
        when (outcome) {
            RecentsBackOutcome.CANCEL_CLEAR_CONFIRM -> cancelClearConfirm()
            RecentsBackOutcome.EXIT_IME -> closeImeOnMain()
            RecentsBackOutcome.CLEAR_QUERY -> clearQueryOnMain()
            RecentsBackOutcome.DISMISS -> if (owner == null) dismiss() else cancelBackSession(owner)
        }
    }

    private fun dispatchAction(ctx: Context, id: RecentsActionId) {
        DiagLog.log(
            "recents",
            DiagDomain.INPUT,
            "action",
            mapOf("id" to id.name, "tab" to activeTab.name, "sel" to selectedIndex, "items" to shownItems.size),
        )
        if (id == RecentsActionId.CLEAR_ALL) {
            handleClearShortcutOnMain(ctx)
            return
        }
        cancelClearConfirm()
        val item = shownItems.getOrNull(selectedIndex) ?: return
        when (id) {
            RecentsActionId.PRIMARY -> triggerPrimary(ctx, item)
            RecentsActionId.CLOSE -> if (item is RecentsItem.TaskItem) triggerClose(ctx, item.task)
            RecentsActionId.LOCK -> if (item is RecentsItem.TaskItem) triggerLock(ctx, item.task)
            RecentsActionId.FAVORITE -> if (item is RecentsItem.AppItem) triggerFavorite(ctx, item.app)
            RecentsActionId.MOVE_OR_LAUNCH_OTHER -> when (item) {
                is RecentsItem.TaskItem -> triggerMove(ctx, item.task)
                is RecentsItem.AppItem -> triggerLaunchApp(
                    ctx,
                    item.app,
                    RecentsState.otherDisplay(launchTargetDisplay()),
                )
            }
            RecentsActionId.APP_INFO -> triggerAppInfo(ctx, item.pkg)
            RecentsActionId.CLEAR_ALL -> Unit
        }
    }

    private fun openImeOnMain() {
        val ed = searchInput ?: return
        val app = appCtx ?: ed.context.applicationContext
        cancelClearConfirm()
        imeActive = true
        imeWasVisible = false
        imeOpenedAt = android.os.SystemClock.uptimeMillis()
        val seq = ++imeShowSeq
        ed.isFocusable = true
        ed.isFocusableInTouchMode = true
        val focused = ed.requestFocus()
        ed.setSelection(ed.text.length)
        updateSearchStyle()
        updateControlsAndFooter()
        val pinMode = PinMode.current(app)
        DiagLog.log(
            "recents",
            DiagDomain.IME,
            "open_ime_start",
            mapOf("disp" to overlayDisplay, "seq" to seq, "focused" to focused, "pin" to pinMode.label),
        )

        fun showNow(pass: String) {
            if (!openFlag || !imeActive || imeShowSeq != seq) return
            val cur = searchInput ?: return
            if (!cur.hasFocus()) cur.requestFocus()
            val imm = cur.context.getSystemService(InputMethodManager::class.java)
            imm?.restartInput(cur)
            // Explicit flag 0 (not SHOW_IMPLICIT) ensures soft IME appears even with gamepad/hard-keyboard present.
            val shown = imm?.showSoftInput(cur, 0)
            cur.windowInsetsController?.show(android.view.WindowInsets.Type.ime())
            DiagLog.log(
                "recents",
                DiagDomain.IME,
                "open_ime_call",
                mapOf("disp" to overlayDisplay, "seq" to seq, "pass" to pass, "immOk" to shown, "hasFocus" to cur.hasFocus()),
            )
        }

        ed.post { showNow("initial") }
        // Rebind Odin's cached mImeInputTargetForSecond so pinned-screen IME never routes to a stale background window.
        if (pinMode != PinMode.OFF) {
            Bg.post {
                val rebound = PinMode.rebindIme(app)
                DiagLog.log("recents", DiagDomain.IME, "rebind_ime", mapOf("disp" to overlayDisplay, "seq" to seq, "ok" to rebound))
                main.postDelayed({ showNow("rebind") }, 80L)
            }
        }
    }

    private fun closeImeOnMain() {
        val ed = searchInput
        val root = rootView
        val wasActive = imeActive
        imeActive = false
        imeWasVisible = false
        imeShowSeq++
        var immOk: Boolean? = null
        if (ed != null) {
            val imm = ed.context.getSystemService(InputMethodManager::class.java)
            immOk = imm?.hideSoftInputFromWindow(ed.windowToken, 0)
            ed.windowInsetsController?.hide(android.view.WindowInsets.Type.ime())
            ed.clearFocus()
            ed.isFocusable = false
            ed.isFocusableInTouchMode = false
        }
        root?.requestFocus()
        updateSearchStyle()
        updateControlsAndFooter()
        DiagLog.log(
            "recents",
            DiagDomain.IME,
            "close_ime",
            mapOf("disp" to overlayDisplay, "wasActive" to wasActive, "immOk" to immOk),
        )
    }

    private fun fireL2OnMain(ctx: Context) {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - l2LastFireAt < TRIGGER_DEBOUNCE_MS) return
        l2LastFireAt = now
        when (shownItems.getOrNull(selectedIndex)) {
            is RecentsItem.TaskItem -> dispatchAction(ctx, RecentsActionId.LOCK)
            is RecentsItem.AppItem -> dispatchAction(ctx, RecentsActionId.FAVORITE)
            null -> Unit
        }
    }

    private fun fireR2OnMain(ctx: Context) {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - r2LastFireAt < TRIGGER_DEBOUNCE_MS) return
        r2LastFireAt = now
        handleClearShortcutOnMain(ctx)
    }

    private fun handleSearchToggleOnMain() {
        if (!imeActive) {
            openImeOnMain()
        } else {
            if (searchQuery.isNotEmpty()) clearQueryOnMain()
            closeImeOnMain()
        }
    }

    private fun clearQueryOnMain() {
        cancelClearConfirm()
        val ed = searchInput ?: return
        if (ed.text.isNotEmpty()) ed.text.clear()
    }

    private fun handleClearShortcutOnMain(ctx: Context) {
        if (clearConfirmPending && clearableCount() > 0) {
            cancelClearConfirm()
            triggerClearAll(ctx)
        } else if (clearableCount() > 0) {
            clearConfirmPending = true
            main.removeCallbacks(clearConfirmTimeout)
            main.postDelayed(clearConfirmTimeout, CLEAR_CONFIRM_MS)
            buzz(ctx, false)
            updateControlsAndFooter()
        } else {
            cancelClearConfirm()
            Feedback.show(ctx, FeedbackType.RECENTS, "Nothing to clear", false, overlayDisplay)
        }
    }

    private fun startKeyRepeat(key: InputKey, delta: Int) {
        stopKeyRepeat()
        keyRepeatKey = key
        val r = object : Runnable {
            override fun run() {
                if (!openFlag || keyRepeatKey != key) return stopKeyRepeat()
                moveSelection(delta, wrap = NavPolicy.repeatWrap, instantScroll = true)
                main.postDelayed(this, REPEAT_MS)
            }
        }
        keyRepeatTask = r
        main.postDelayed(r, REPEAT_DELAY_MS)
    }

    private fun stopKeyRepeat() {
        keyRepeatTask?.let { main.removeCallbacks(it) }
        keyRepeatTask = null
        keyRepeatKey = null
    }

    private fun startVolRepeat(ctx: Context, key: InputKey, delta: Int) {
        stopVolRepeat()
        volRepeatKey = key
        val r = object : Runnable {
            override fun run() {
                if (!openFlag || volRepeatKey != key) return stopVolRepeat()
                stepSelectedVolumeOnMain(ctx, delta)
                main.postDelayed(this, 110L)
            }
        }
        volRepeatTask = r
        main.postDelayed(r, VOLUME_REPEAT_DELAY_MS)
    }

    private fun stopVolRepeat() {
        volRepeatTask?.let { main.removeCallbacks(it) }
        volRepeatTask = null
        volRepeatKey = null
    }

    private fun stepSelectedVolumeOnMain(ctx: Context, deltaSteps: Int) {
        val item = shownItems.getOrNull(selectedIndex) ?: return
        val next = AppVolumeController.stepPackage(ctx, item.pkg, deltaSteps, AppVolumeCodec.HW_STEP)
        applyVolumeUiUpdate(item.pkg, next)
        buzz(ctx, deltaSteps > 0)
    }

    private fun setSelectedVolumeOnMain(ctx: Context, pkg: String, percent: Int) {
        val next = AppVolumeController.setPercent(ctx, pkg, percent)
        applyVolumeUiUpdate(pkg, next)
    }

    private fun toggleSelectedMuteOnMain(ctx: Context, pkg: String) {
        val next = AppVolumeController.toggleMute(ctx, pkg)
        applyVolumeUiUpdate(pkg, next)
        buzz(ctx, !next.muted)
    }

    private fun applyVolumeUiUpdate(pkg: String, entry: AppVolumeEntry) {
        val wctx = rootView?.context ?: return
        val selected = shownItems.getOrNull(selectedIndex)
        if (selected?.pkg == pkg) {
            activeVolumeViews?.let { RecentsViews.updateVolumeViews(wctx, pmd, it, entry) }
        }
        val stored = if (entry.isDefault) null else entry
        val isPlaying = pkg in playingPkgs
        shownItems.forEachIndexed { idx, item ->
            if (item.pkg == pkg) {
                rowHolders.getOrNull(idx)?.let { holder ->
                    RecentsViews.styleRowVolumeBadge(wctx, pmd, holder.volBadge, stored, isPlaying)
                }
            }
        }
    }

    private fun startMotionRepeat(dir: NavDir, delta: Int) {
        stopMotionRepeat()
        val r = object : Runnable {
            override fun run() {
                if (!openFlag || motionDir != dir) return stopMotionRepeat()
                moveSelection(delta, wrap = NavPolicy.repeatWrap, instantScroll = true)
                main.postDelayed(this, REPEAT_MS)
            }
        }
        motionRepeatTask = r
        main.postDelayed(r, REPEAT_DELAY_MS)
    }

    private fun startMotionVolRepeat(ctx: Context, dir: NavDir, delta: Int) {
        stopMotionRepeat()
        val step = selectedVolumeStep(ctx, shownSessionSeq, delta) ?: return
        if (!step()) return
        val r = object : Runnable {
            override fun run() {
                if (motionDir != dir || !backModifierHeld || !step()) return stopMotionRepeat()
                main.postDelayed(this, 110L)
            }
        }
        motionRepeatTask = r
        main.postDelayed(r, VOLUME_REPEAT_DELAY_MS)
    }

    private fun stopMotionRepeat() {
        motionRepeatTask?.let { main.removeCallbacks(it) }
        motionRepeatTask = null
    }

    private fun updateRightStickScroll(rz: Float) {
        if (abs(rz) < RIGHT_STICK_DEADZONE) {
            stopRightStickScroll()
            return
        }
        rightStickY = rz
        if (rightStickTask != null) return
        scrollAnim?.cancel()
        scrollAnim = null
        scrollTargetY = null
        val r = object : Runnable {
            override fun run() {
                if (!openFlag || abs(rightStickY) < RIGHT_STICK_DEADZONE) {
                    stopRightStickScroll()
                    return
                }
                val scroller = scrollView
                if (scroller == null) {
                    stopRightStickScroll()
                    return
                }
                val mag = ((abs(rightStickY) - RIGHT_STICK_DEADZONE) / (1f - RIGHT_STICK_DEADZONE))
                    .coerceIn(0f, 1f)
                val density = scroller.resources.displayMetrics.density
                val stepPx = (mag * (0.35f + 0.65f * mag) * RIGHT_STICK_MAX_DP_PER_TICK * density)
                    .toInt()
                    .coerceAtLeast(1)
                scroller.scrollBy(0, if (rightStickY > 0f) stepPx else -stepPx)
                main.postDelayed(this, RIGHT_STICK_TICK_MS)
            }
        }
        rightStickTask = r
        main.post(r)
    }

    private fun stopRightStickScroll() {
        rightStickTask?.let { main.removeCallbacks(it) }
        rightStickTask = null
        rightStickY = 0f
    }

    private fun cancelClearConfirm(refresh: Boolean = true) {
        if (!clearConfirmPending) return
        clearConfirmPending = false
        main.removeCallbacks(clearConfirmTimeout)
        if (refresh) updateControlsAndFooter()
    }

    private fun launchTargetDisplay(): Int =
        RecentsState.launchTargetDisplay(activeTab, overlayDisplay)

    private fun showOnMain(
        app: Context,
        displayId: Int,
        tasks: List<RecentsTask>,
        pkgs: Set<String>,
        favs: Set<String>,
        scores: Map<String, Double>,
        volOn: Boolean,
        playing: Set<String>,
    ): Boolean {
        shownSessionSeq = 0L
        removeOnMain()

        val a11y = Feedback.a11y
        val base = a11y ?: app.takeIf { Rotation.canOverlay(it) }
        if (base == null) {
            Log.w(TAG, "cannot show recents overlay: neither a11y service nor overlay permission")
            return false
        }
        val type = if (a11y != null) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }
        val d = app.getSystemService(DisplayManager::class.java).getDisplay(displayId) ?: return false
        val rawWctx = base.createDisplayContext(d).createWindowContext(type, null)
        val wctx = PmdDisplayScale.wrapContext(rawWctx)
        val dm = wctx.resources.displayMetrics

        appCtx = app
        pmd = PmdColor.resolve(app)
        overlayDisplay = displayId
        activeTab = if (displayId == AynActions.BOTTOM) RecentsTab.BOTTOM else RecentsTab.TOP
        allTasks = tasks
        installedApps = emptyList()
        usageScores = scores
        lockedPkgs = pkgs
        favoritePkgs = favs
        appVolumeOn = volOn
        playingPkgs = playing
        searchQuery = ""
        selectedIndex = 0
        clearConfirmPending = false
        imeActive = false
        imeWasVisible = false
        imeBottomInset = 0
        motionDir = NavDir.NONE
        l2DigitalDown = false
        l2AnalogDown = false
        l2LastFireAt = 0L
        r2DigitalDown = false
        r2AnalogDown = false
        r2LastFireAt = 0L

        val scrim = object : FrameLayout(wctx) {
            private val presses = RecentsKeyPresses(::stopReplacedKeyRepeat)

            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                val key = InputKey(event.deviceId, event.keyCode, event.scanCode)
                val owner = presses.followUp(key, event.action, event.repeatCount)
                if (owner != null) {
                    onKeyEvent(app, event, key, owner)
                    return true
                }
                val seq = attachedSession()
                if (seq != null && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
                    onKeyEvent(app, event, key, seq)
                ) {
                    presses.record(key, seq)
                    return true
                }
                return super.dispatchKeyEvent(event)
            }

            override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
                if (onMotionEventOnMain(app, event)) return true
                return super.dispatchGenericMotionEvent(event)
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                val panelView = getChildAt(0)
                val inPanel = panelView != null &&
                    event.x >= panelView.left && event.x < panelView.right &&
                    event.y >= panelView.top && event.y < panelView.bottom
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        val age = android.os.SystemClock.uptimeMillis() - shownAt
                        outsideDownValid = !inPanel &&
                            event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) &&
                            age >= OUTSIDE_TAP_GRACE_MS
                    }
                    MotionEvent.ACTION_UP -> {
                        if (outsideDownValid && !inPanel) {
                            outsideDownValid = false
                            if (imeActive) {
                                closeImeOnMain()
                            } else {
                                dismiss()
                            }
                        }
                        outsideDownValid = false
                    }
                    MotionEvent.ACTION_CANCEL -> outsideDownValid = false
                }
                return true
            }
        }.apply {
            setBackgroundColor(
                Color.argb(
                    216,
                    Color.red(pmd.base00Argb),
                    Color.green(pmd.base00Argb),
                    Color.blue(pmd.base00Argb),
                ),
            )
            isClickable = false
            isFocusable = true
            isFocusableInTouchMode = true
            setOnApplyWindowInsetsListener { v, insets ->
                val vis = insets.isVisible(android.view.WindowInsets.Type.ime())
                val bottom = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
                if (bottom != imeBottomInset || imeActive) {
                    DiagLog.log(
                        "recents",
                        DiagDomain.IME,
                        "ime_insets",
                        mapOf(
                            "disp" to overlayDisplay,
                            "vis" to vis,
                            "bottom" to bottom,
                            "prevBottom" to imeBottomInset,
                            "imeActive" to imeActive,
                            "wasVis" to imeWasVisible,
                            "ageMs" to (android.os.SystemClock.uptimeMillis() - imeOpenedAt),
                        ),
                    )
                }
                if (bottom != imeBottomInset) {
                    imeBottomInset = bottom
                    v.setPadding(0, 0, 0, bottom)
                    scrollView?.requestLayout()
                }
                if (vis) {
                    imeWasVisible = true
                } else if (imeWasVisible && imeActive &&
                    android.os.SystemClock.uptimeMillis() - imeOpenedAt >= 350L
                ) {
                    imeWasVisible = false
                    closeImeOnMain()
                }
                v.onApplyWindowInsets(insets)
            }
        }

        val dualPane = dm.widthPixels >= dp(wctx, 680) ||
            (dm.widthPixels >= dp(wctx, 560) && dm.widthPixels >= dm.heightPixels)
        isDualPane = dualPane
        val panelW = if (dualPane) {
            min((dm.widthPixels * 0.90f).toInt(), dp(wctx, 800))
        } else {
            min((dm.widthPixels * 0.94f).toInt(), dp(wctx, 520))
        }
        val targetPanelH = if (dualPane) {
            min((dm.heightPixels * 0.80f).toInt(), dp(wctx, 448))
        } else {
            min((dm.heightPixels * 0.78f).toInt(), dp(wctx, 560))
        }

        // Fixed clamped panel height prevents vertical jumping across tab switches, task closes, and search typing.
        val panel = object : LinearLayout(wctx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val rootH = (scrim.measuredHeight.takeIf { it > 0 } ?: dm.heightPixels) - imeBottomInset
                val maxH = (rootH - dp(wctx, 20)).coerceAtLeast(dp(wctx, 220))
                val fixedH = min(targetPanelH, maxH)
                super.onMeasure(
                    widthMeasureSpec,
                    MeasureSpec.makeMeasureSpec(fixedH, MeasureSpec.EXACTLY),
                )
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            noFocus()
            background = GradientDrawable().apply {
                setColor(pmd.base01Argb)
                cornerRadius = dp(wctx, 16).toFloat()
                setStroke(dp(wctx, 2), pmd.base06Argb)
            }
            setPadding(dp(wctx, 14), dp(wctx, 12), dp(wctx, 14), dp(wctx, 10))
            layoutParams = FrameLayout.LayoutParams(
                panelW,
                targetPanelH,
                Gravity.CENTER,
            )
        }

        // Top control bar: screen tabs + search (+ Clear on portrait) + close overlay button.
        val tabsRow = LinearLayout(wctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            noFocus()
        }
        val builtTabs = LinkedHashMap<RecentsTab, RecentsTabViews>()
        val entries = RecentsTab.entries
        entries.forEachIndexed { idx, tab ->
            val tv = RecentsViews.buildTabView(wctx, tab) {
                cancelClearConfirm()
                if (activeTab != tab) {
                    activeTab = tab
                    selectedIndex = 0
                    rebuildList(keepSelection = false)
                }
            }
            tv.container.layoutParams = LinearLayout.LayoutParams(
                if (dualPane) LinearLayout.LayoutParams.WRAP_CONTENT else 0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                if (dualPane) 0f else 1f,
            ).apply {
                if (idx < entries.lastIndex) marginEnd = dp(wctx, 4)
            }
            builtTabs[tab] = tv
            tabsRow.addView(tv.container)
        }

        val searchBox = PmdSearchShell(wctx).apply {
            onPointerChange = ::updateSearchStyle
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(wctx, 32)
            noFocus()
            setPadding(dp(wctx, 10), dp(wctx, 5), dp(wctx, 6), dp(wctx, 5))
            setOnClickListener { if (!imeActive) openImeOnMain() }
        }
        val searchIcon = ImageView(wctx).apply {
            setImageResource(R.drawable.ic_recents_search)
            imageTintList = ColorStateList.valueOf(pmd.base04Argb)
            scaleType = ImageView.ScaleType.FIT_CENTER
            noFocus()
            layoutParams = LinearLayout.LayoutParams(dp(wctx, 15), dp(wctx, 15)).apply {
                marginEnd = dp(wctx, 7)
            }
        }
        searchBox.addView(searchIcon)

        val edit = object : EditText(wctx) {
            private var backDownConsumed = false
            override fun onKeyPreIme(keyCode: Int, event: KeyEvent?): Boolean {
                if (keyCode == KeyEvent.KEYCODE_BACK && event != null) {
                    if (event.action == KeyEvent.ACTION_DOWN && imeActive) {
                        backDownConsumed = true
                        DiagLog.log(
                            "recents",
                            DiagDomain.IME,
                            "pre_ime_back",
                            mapOf("disp" to overlayDisplay, "action" to "DOWN", "imeActive" to imeActive),
                        )
                        if (event.repeatCount == 0) closeImeOnMain()
                        return true
                    }
                    if (event.action == KeyEvent.ACTION_UP && (imeActive || backDownConsumed)) {
                        backDownConsumed = false
                        return true
                    }
                }
                return super.onKeyPreIme(keyCode, event)
            }
        }.apply {
            hint = "Search tasks & apps"
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, PmdAtomTokens.fieldFontSize.toFloat())
            typeface = PmdFonts.fredokaTypeface(wctx, PmdAtomTokens.fieldFontWeight)
            setTextColor(pmd.base05Argb)
            setHintTextColor(PmdAtomTokens.fieldPlaceholder.color(pmd).toArgb())
            background = null
            setPadding(0, 0, 0, 0)
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            noFocus()
            setOnClickListener { if (!imeActive) openImeOnMain() }
            doAfterTextChanged { editable ->
                val q = editable?.toString() ?: ""
                if (q != searchQuery) {
                    cancelClearConfirm()
                    searchQuery = q
                    selectedIndex = 0
                    searchClearBtn?.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
                    rebuildList(keepSelection = false)
                }
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE ||
                    actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_UNSPECIFIED
                ) {
                    if (imeActive && shownItems.isEmpty()) {
                        closeImeOnMain()
                    } else {
                        dispatchAction(app, RecentsActionId.PRIMARY)
                    }
                    true
                } else {
                    false
                }
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        searchBox.addView(edit)

        val clearQueryBtn = RecentsViews.buildIconCircleButton(
            ctx = wctx,
            pmd = pmd,
            iconRes = R.drawable.ic_recents_close,
            sizeDp = 22,
            padDp = 5,
            desc = "Clear search",
        ) { clearQueryOnMain() }.apply {
            visibility = View.GONE
            (layoutParams as LinearLayout.LayoutParams).marginStart = dp(wctx, 6)
        }
        searchBox.addView(clearQueryBtn)

        val closeOverlayBtn = RecentsViews.buildIconCircleButton(
            ctx = wctx,
            pmd = pmd,
            iconRes = R.drawable.ic_recents_close,
            sizeDp = 30,
            padDp = 7,
            desc = "Close recents",
        ) { dismiss() }

        var portraitClearSlot: FrameLayout? = null
        if (dualPane) {
            val topBar = LinearLayout(wctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                noFocus()
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(wctx, 10) }
            }
            tabsRow.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = dp(wctx, 10) }
            searchBox.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(wctx, 8)
            }
            topBar.addView(tabsRow)
            topBar.addView(searchBox)
            topBar.addView(closeOverlayBtn)
            panel.addView(topBar)
        } else {
            val headerRow = LinearLayout(wctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                noFocus()
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(wctx, 8) }
            }
            val titleTv = TextView(wctx).apply {
                text = "Recents"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = PmdFonts.fredokaTypeface(wctx, 600)
                setTextColor(pmd.base06Argb)
                noFocus()
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val clearSlot = FrameLayout(wctx).apply {
                noFocus()
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(wctx, 6) }
            }
            portraitClearSlot = clearSlot
            headerRow.addView(titleTv)
            headerRow.addView(clearSlot)
            headerRow.addView(closeOverlayBtn)
            panel.addView(headerRow)

            tabsRow.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(wctx, 8) }
            panel.addView(tabsRow)

            searchBox.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(wctx, 8) }
            panel.addView(searchBox)
        }

        // Scrollable task/app list.
        val listBox = LinearLayout(wctx).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        val scroller = ScrollView(wctx).apply {
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            noFocus()
            addView(listBox)
            layoutParams = if (dualPane) {
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            } else {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            }
        }

        var inspectorBox: LinearLayout? = null
        var singleVolSlot: FrameLayout? = null
        var dockScroll: HorizontalScrollView? = null
        var dockRow: LinearLayout? = null

        if (dualPane) {
            val rightW = min((panelW * 0.38f).toInt(), dp(wctx, 268)).coerceAtLeast(dp(wctx, 224))
            val rightInner = LinearLayout(wctx).apply {
                orientation = LinearLayout.VERTICAL
                noFocus()
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                )
            }
            val rightScroller = ScrollView(wctx).apply {
                isVerticalScrollBarEnabled = false
                isFillViewport = true
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                noFocus()
                addView(rightInner)
                layoutParams = LinearLayout.LayoutParams(rightW, LinearLayout.LayoutParams.MATCH_PARENT)
            }
            inspectorBox = rightInner
            val vDivider = PmdPrompts.buildSeparator(wctx, pmd, vertical = true, thicknessDp = 2).apply {
                (layoutParams as LinearLayout.LayoutParams).apply {
                    marginStart = dp(wctx, 12)
                    marginEnd = dp(wctx, 12)
                }
            }
            val bodyRow = LinearLayout(wctx).apply {
                orientation = LinearLayout.HORIZONTAL
                noFocus()
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                addView(scroller)
                addView(vDivider)
                addView(rightScroller)
            }
            panel.addView(bodyRow)
        } else {
            panel.addView(scroller)
            val volSlot = FrameLayout(wctx).apply {
                noFocus()
                visibility = View.GONE
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(wctx, 8) }
            }
            singleVolSlot = volSlot
            panel.addView(volSlot)
            val dockInner = LinearLayout(wctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                noFocus()
            }
            val dockScroller = HorizontalScrollView(wctx).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                isFillViewport = true
                noFocus()
                addView(dockInner)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(wctx, 8) }
            }
            dockScroll = dockScroller
            dockRow = dockInner
            panel.addView(dockScroller)
        }

        val hDivider = PmdPrompts.buildSeparator(wctx, pmd, vertical = false, thicknessDp = 2).apply {
            (layoutParams as LinearLayout.LayoutParams).apply {
                topMargin = dp(wctx, 10)
                bottomMargin = dp(wctx, 8)
            }
        }
        panel.addView(hDivider)

        val footerBar = PmdPromptFooterBar(wctx, pmd, cardSurface = false).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        panel.addView(footerBar)

        scrim.addView(panel)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            @Suppress("DEPRECATION")
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            title = "ThorUtil recents"
        }

        val manager = rawWctx.getSystemService(WindowManager::class.java)
        return runCatching {
            manager.addView(scrim, lp)
            wm = manager
            rootView = scrim
            shownAt = android.os.SystemClock.uptimeMillis()
            outsideDownValid = false
            scrollView = scroller
            listContainer = listBox
            searchRowView = searchBox
            searchIconView = searchIcon
            searchInput = edit
            searchClearBtn = clearQueryBtn
            tabViews = builtTabs
            headerClearSlot = portraitClearSlot
            inspectorContainer = inspectorBox
            compactVolumeSlot = singleVolSlot
            activeVolumeViews = null
            actionDockScroll = dockScroll
            actionDockRow = dockRow
            footerBarView = footerBar
            if (volOn) AppVolumeController.addListener(audioListener)
            updateSearchStyle()
            rebuildList(keepSelection = false, useInitialSelection = true)
            scrim.requestFocus()
            buzz(app, true)
        }.onFailure { Log.w(TAG, "failed to add recents overlay", it) }.isSuccess
    }

    private fun removeOnMain() {
        AppVolumeController.removeListener(audioListener)
        stopKeyRepeat()
        stopVolRepeat()
        stopMotionRepeat()
        stopRightStickScroll()
        scrollAnim?.cancel()
        scrollAnim = null
        scrollTargetY = null
        motionDir = NavDir.NONE
        l2DigitalDown = false
        l2AnalogDown = false
        l2LastFireAt = 0L
        r2DigitalDown = false
        r2AnalogDown = false
        r2LastFireAt = 0L
        backModifierHeld = false
        backModifierConsumed = false
        imeActive = false
        imeWasVisible = false
        imeBottomInset = 0
        main.removeCallbacks(clearConfirmTimeout)
        clearConfirmPending = false
        val ed = searchInput
        val v = rootView
        val manager = wm
        if (ed != null) {
            runCatching {
                ed.windowInsetsController?.hide(android.view.WindowInsets.Type.ime())
                ed.context.getSystemService(InputMethodManager::class.java)
                    ?.hideSoftInputFromWindow(ed.windowToken, 0)
                ed.clearFocus()
                ed.isFocusable = false
                ed.isFocusableInTouchMode = false
            }
        }
        rootView = null
        wm = null
        scrollView = null
        listContainer = null
        searchRowView = null
        searchIconView = null
        searchInput = null
        searchClearBtn = null
        tabViews = emptyMap()
        headerClearSlot = null
        inspectorContainer = null
        compactVolumeSlot = null
        activeVolumeViews = null
        actionDockScroll = null
        actionDockRow = null
        footerBarView = null
        rowHolders = emptyList()
        imeShowSeq++
        allTasks = emptyList()
        installedApps = emptyList()
        usageScores = emptyMap()
        shownItems = emptyList()
        searchQuery = ""
        if (v != null && manager != null) {
            runCatching { manager.removeView(v) }
        }
    }

    private fun clearableTasks(): List<RecentsTask> =
        if (searchQuery.isBlank()) {
            RecentsSearch.tasksForTab(allTasks, activeTab)
        } else {
            shownItems.filterIsInstance<RecentsItem.TaskItem>().map { it.task }
        }

    private fun clearableCount(): Int {
        val lockedDisp = AynActions.lockedDisplay()
        return clearableTasks().count { t ->
            (lockedDisp == null || t.display != lockedDisp) && t.pkg !in lockedPkgs
        }
    }

    private fun stepTab(delta: Int) {
        cancelClearConfirm()
        activeTab = RecentsState.stepTab(activeTab, delta)
        selectedIndex = 0
        rebuildList(keepSelection = false)
    }

    private fun moveSelection(delta: Int, wrap: Boolean, instantScroll: Boolean) {
        val n = shownItems.size
        if (n <= 1) return
        val next = RecentsState.stepIndex(selectedIndex, n, delta, wrap)
        if (next == selectedIndex) return
        selectedIndex = next
        updateRowSelectionStyles()
        updateControlsAndFooter()
        scrollToSelected(instant = instantScroll)
    }

    private fun updateSearchStyle() {
        val box = searchRowView ?: return
        val wctx = box.context
        val paint = resolvePmdInputArgb(
            pmd, enabled = true, isError = false, editing = imeActive,
            hovered = box.pointerHovered, focused = false, pressed = box.pointerHeld,
        )
        box.background = GradientDrawable().apply {
            setColor(paint.bg)
            cornerRadius = dp(wctx, PmdAtomTokens.fieldRadius).toFloat()
            paint.border?.let { setStroke(dp(wctx, PmdAtomTokens.stroke), it) }
        }
        searchIconView?.imageTintList = ColorStateList.valueOf(
            if (imeActive) pmd.base06Argb else pmd.base04Argb,
        )
    }

    private fun rebuildList(keepSelection: Boolean, useInitialSelection: Boolean = false) {
        val container = listContainer ?: return
        val app = appCtx ?: return
        val wctx = container.context

        val prevItems = shownItems
        val prevIndex = selectedIndex
        shownItems = RecentsSearch.buildItems(allTasks, installedApps, usageScores, activeTab, searchQuery)
        selectedIndex = when {
            shownItems.isEmpty() -> 0
            useInitialSelection -> RecentsState.initialSelectionIndex(
                items = shownItems,
                overlayDisplay = overlayDisplay,
                hasQuery = searchQuery.isNotEmpty(),
            )
            else -> RecentsState.resolveSelectionIndex(
                prevItems = prevItems,
                prevIndex = prevIndex,
                nextItems = shownItems,
                keepSelection = keepSelection,
            )
        }
        if (clearConfirmPending && clearableCount() == 0) {
            cancelClearConfirm(refresh = false)
        }

        container.removeAllViews()
        val holders = ArrayList<RecentsRowHolder>(shownItems.size)
        val screenLocked = AynActions.lockedDisplay()
        val launchTarget = launchTargetDisplay()

        if (shownItems.isEmpty()) {
            val emptyBox = LinearLayout(wctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = RecentsViews.passiveBoxBackground(wctx, pmd, radiusDp = 12)
                setPadding(dp(wctx, 16), dp(wctx, 24), dp(wctx, 16), dp(wctx, 24))
                noFocus()
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            }
            emptyBox.addView(
                TextView(wctx).apply {
                    text = if (searchQuery.isNotBlank()) {
                        "No tasks or apps matching \"$searchQuery\""
                    } else {
                        when (activeTab) {
                            RecentsTab.TOP -> "No open apps on top screen"
                            RecentsTab.BOTTOM -> "No open apps on bottom screen"
                            RecentsTab.ALL -> "No open apps"
                        }
                    }
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    typeface = PmdFonts.fredokaTypeface(wctx, 500)
                    setTextColor(pmd.base04Argb)
                    gravity = Gravity.CENTER
                    noFocus()
                },
            )
            if (searchQuery.isBlank()) {
                emptyBox.addView(
                    TextView(wctx).apply {
                        text = "Press Y or type to search installed apps"
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        typeface = PmdFonts.fredokaTypeface(wctx, 500)
                        setTextColor(pmd.base03Argb)
                        gravity = Gravity.CENTER
                        noFocus()
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { topMargin = dp(wctx, 4) }
                    },
                )
            }
            container.addView(emptyBox)
        } else {
            shownItems.forEachIndexed { idx, item ->
                val holder = RecentsViews.buildListRow(
                    ctx = wctx,
                    pmd = pmd,
                    item = item,
                    idx = idx,
                    screenLocked = screenLocked,
                    lockedPkgs = lockedPkgs,
                    favoritePkgs = favoritePkgs,
                    launchTarget = launchTarget,
                    volumeEntry = if (appVolumeOn) AppVolumeStore.getOrNull(app, item.pkg) else null,
                    playing = appVolumeOn && item.pkg in playingPkgs,
                ) {
                    cancelClearConfirm()
                    if (selectedIndex == idx) {
                        triggerPrimary(app, item)
                    } else {
                        selectedIndex = idx
                        updateRowSelectionStyles()
                        updateControlsAndFooter()
                        scrollToSelected(instant = false)
                    }
                }
                holders.add(holder)
                container.addView(holder.root)
            }
        }

        rowHolders = holders
        updateRowSelectionStyles()
        updateControlsAndFooter()
        scrollToSelected(instant = true)
    }

    private fun updateRowSelectionStyles() {
        val wctx = listContainer?.context ?: return
        rowHolders.forEachIndexed { idx, holder ->
            RecentsViews.styleRowSelection(wctx, pmd, holder, selected = idx == selectedIndex)
        }
    }

    private fun updateControlsAndFooter() {
        val wctx = rootView?.context ?: return
        val app = appCtx ?: return
        val screenLocked = AynActions.lockedDisplay()

        val topCount = allTasks.count { it.display == AynActions.TOP }
        val bottomCount = allTasks.count { it.display == AynActions.BOTTOM }
        val allCount = allTasks.size
        val tabs = RecentsTab.entries
        tabs.forEachIndexed { idx, tab ->
            val tv = tabViews[tab] ?: return@forEachIndexed
            val count = when (tab) {
                RecentsTab.TOP -> topCount
                RecentsTab.BOTTOM -> bottomCount
                RecentsTab.ALL -> allCount
            }
            val tabLocked = (tab == RecentsTab.TOP && screenLocked == AynActions.TOP) ||
                (tab == RecentsTab.BOTTOM && screenLocked == AynActions.BOTTOM)
            RecentsViews.styleTabView(
                ctx = wctx,
                pmd = pmd,
                views = tv,
                idx = idx,
                total = tabs.size,
                count = count,
                selected = tab == activeTab,
                screenLocked = tabLocked,
            )
        }

        val selected = shownItems.getOrNull(selectedIndex)
        val clearable = clearableCount()
        val model = RecentsState.resolveControls(
            selected = selected,
            activeTab = activeTab,
            overlayDisplay = overlayDisplay,
            lockedDisplay = screenLocked,
            lockedPkgs = lockedPkgs,
            favoritePkgs = favoritePkgs,
            clearableCount = clearable,
            clearConfirmPending = clearConfirmPending,
            imeActive = imeActive,
            hasQuery = searchQuery.isNotEmpty(),
            dualPane = isDualPane,
        )

        if (isDualPane) {
            renderDualPaneInspector(wctx, app, selected, screenLocked, model)
        } else {
            renderSinglePaneControls(wctx, app, selected, model)
        }

        renderFooter(app, model)
    }

    private fun renderDualPaneInspector(
        wctx: Context,
        app: Context,
        selected: RecentsItem?,
        screenLocked: Int?,
        model: RecentsControlsModel,
    ) {
        val pane = inspectorContainer ?: return
        pane.removeAllViews()

        val preview = RecentsViews.buildInspectorPreview(
            ctx = wctx,
            pmd = pmd,
            item = selected,
            screenLocked = screenLocked,
            lockedPkgs = lockedPkgs,
            favoritePkgs = favoritePkgs,
            launchTarget = launchTargetDisplay(),
        )
        pane.addView(preview)

        val pillRadii = RecentsViews.radiiAll(dp(wctx, 40).toFloat())
        val outerR = dp(wctx, 16).toFloat()
        val innerR = dp(wctx, 8).toFloat()

        model.primary?.let { primaryAction ->
            val cta = RecentsViews.buildLabeledActionButton(
                ctx = wctx,
                pmd = pmd,
                action = primaryAction,
                radii = pillRadii,
                minHeightDp = 36,
                useCompactLabel = false,
                hPadDp = 12,
            ) { dispatchAction(app, primaryAction.id) }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(wctx, 8) }
            }
            pane.addView(cta)
        }

        if (model.secondary.isNotEmpty()) {
            val rows = model.secondary.chunked(2)
            val grid = LinearLayout(wctx).apply {
                orientation = LinearLayout.VERTICAL
                noFocus()
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(wctx, 8) }
            }
            rows.forEachIndexed { rIdx, pair ->
                val rowView = LinearLayout(wctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        if (rIdx > 0) topMargin = dp(wctx, 4)
                    }
                }
                pair.forEachIndexed { cIdx, action ->
                    val radii = RecentsViews.radiiGridCell(
                        row = rIdx,
                        col = cIdx,
                        totalRows = rows.size,
                        rowCols = pair.size,
                        outer = outerR,
                        inner = innerR,
                    )
                    val btn = RecentsViews.buildLabeledActionButton(
                        ctx = wctx,
                        pmd = pmd,
                        action = action,
                        radii = radii,
                        minHeightDp = 34,
                        useCompactLabel = pair.size > 1,
                        hPadDp = 9,
                    ) { dispatchAction(app, action.id) }.apply {
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1f,
                        ).apply {
                            if (cIdx > 0) marginStart = dp(wctx, 4)
                        }
                    }
                    rowView.addView(btn)
                }
                grid.addView(rowView)
            }
            pane.addView(grid)
        }

        if (appVolumeOn && selected != null) {
            val pkg = selected.pkg
            val volViews = RecentsViews.buildInspectorVolumeBox(
                ctx = wctx,
                pmd = pmd,
                entry = AppVolumeStore.get(app, pkg),
                playing = pkg in playingPkgs,
                onPercent = { pct -> setSelectedVolumeOnMain(app, pkg, pct) },
                onToggleMute = { toggleSelectedMuteOnMain(app, pkg) },
            )
            activeVolumeViews = volViews
            pane.addView(volViews.container)
        } else {
            activeVolumeViews = null
        }

        pane.addView(
            View(wctx).apply {
                noFocus()
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            },
        )

        val clearBtn = RecentsViews.buildLabeledActionButton(
            ctx = wctx,
            pmd = pmd,
            action = model.clearAll,
            radii = pillRadii,
            minHeightDp = 34,
            useCompactLabel = false,
            hPadDp = 12,
        ) { dispatchAction(app, RecentsActionId.CLEAR_ALL) }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(wctx, 8) }
        }
        pane.addView(clearBtn)
    }

    private fun renderSinglePaneControls(
        wctx: Context,
        app: Context,
        selected: RecentsItem?,
        model: RecentsControlsModel,
    ) {
        compactVolumeSlot?.let { slot ->
            slot.removeAllViews()
            if (appVolumeOn && selected != null) {
                val pkg = selected.pkg
                val volViews = RecentsViews.buildCompactVolumeBar(
                    ctx = wctx,
                    pmd = pmd,
                    entry = AppVolumeStore.get(app, pkg),
                    onPercent = { pct -> setSelectedVolumeOnMain(app, pkg, pct) },
                    onToggleMute = { toggleSelectedMuteOnMain(app, pkg) },
                )
                activeVolumeViews = volViews
                slot.addView(volViews.container)
                slot.visibility = View.VISIBLE
            } else {
                activeVolumeViews = null
                slot.visibility = View.GONE
            }
        }

        headerClearSlot?.let { slot ->
            slot.removeAllViews()
            val pillRadii = RecentsViews.radiiAll(dp(wctx, 40).toFloat())
            val btn = RecentsViews.buildCompactActionButton(
                ctx = wctx,
                pmd = pmd,
                action = model.clearAll,
                radii = pillRadii,
                minHeightDp = 30,
                hPadDp = 10,
            ) { dispatchAction(app, RecentsActionId.CLEAR_ALL) }
            slot.addView(btn)
        }

        val dockScroll = actionDockScroll ?: return
        val dockRow = actionDockRow ?: return
        dockRow.removeAllViews()
        val allActions = buildList {
            model.primary?.let { add(it) }
            addAll(model.secondary)
        }
        if (allActions.isEmpty()) {
            dockScroll.visibility = View.GONE
            return
        }
        dockScroll.visibility = View.VISIBLE
        val outerR = dp(wctx, 16).toFloat()
        val innerR = dp(wctx, 8).toFloat()
        allActions.forEachIndexed { idx, action ->
            val radii = RecentsViews.radiiJoinedHorizontal(idx, allActions.size, outerR, innerR)
            val btn = RecentsViews.buildCompactActionButton(
                ctx = wctx,
                pmd = pmd,
                action = action,
                radii = radii,
                minHeightDp = 34,
                hPadDp = 10,
            ) { dispatchAction(app, action.id) }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (idx > 0) marginStart = dp(wctx, 4)
                }
            }
            dockRow.addView(btn)
        }
    }

    private fun renderFooter(app: Context, model: RecentsControlsModel) {
        val bar = footerBarView ?: return
        fun toPrompt(item: RecentsFooterItem): PmdPromptItem {
            val isPassive = item.kind == RecentsFooterKind.NAVIGATE
            return PmdPromptItem(
                glyph = Stratified.boundGlyph(item.glyph),
                label = item.label,
                enabled = !item.muted,
                style = if (item.danger) PmdButtonStyle.DANGER else PmdButtonStyle.STANDARD,
                selected = item.danger,
                onClick = if (isPassive) null else ({ handleFooterClick(app, item.kind) }),
            )
        }
        bar.render(
            pmd = pmd,
            focusedNav = model.footerFocused.map(::toPrompt),
            global = model.footerGlobal.map(::toPrompt),
        )
    }

    private fun handleFooterClick(app: Context, kind: RecentsFooterKind) {
        when (kind) {
            RecentsFooterKind.TAB -> {
                cancelClearConfirm()
                stepTab(1)
            }
            RecentsFooterKind.SEARCH -> handleSearchToggleOnMain()
            RecentsFooterKind.CLEAR -> handleClearShortcutOnMain(app)
            RecentsFooterKind.BACK -> handleBackOnMain()
            RecentsFooterKind.NAVIGATE -> Unit
        }
    }

    private fun scrollToSelected(instant: Boolean) {
        val scroller = scrollView ?: return
        val allowMotion = !instant && runCatching {
            Settings.Global.getFloat(scroller.context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
        scroller.post {
            val row = rowHolders.getOrNull(selectedIndex)?.root ?: return@post
            val contentH = scroller.getChildAt(0)?.height ?: return@post
            val maxScroll = (contentH - scroller.height).coerceAtLeast(0)
            val pad = dp(scroller.context, NavPolicy.focusMargin)
            val animRunning = scrollAnim?.isRunning == true
            val refTop = if (!instant && animRunning) (scrollTargetY ?: scroller.scrollY) else scroller.scrollY
            val target = PmdScroll.focusTarget(
                itemStart = row.top,
                itemSize = row.height,
                viewportSize = scroller.height,
                currentScroll = refTop,
                maxScroll = maxScroll,
                margin = pad,
            )
            if (instant) {
                scrollAnim?.cancel()
                scrollTargetY = target
                if (scroller.scrollY != target) scroller.scrollTo(0, target)
                return@post
            }
            if (animRunning && scrollTargetY == target) return@post
            if (!animRunning && scroller.scrollY == target) return@post
            DiagLog.log(
                "recents",
                DiagDomain.LAYOUT,
                "list_scroll",
                mapOf(
                    "sel" to selectedIndex,
                    "rows" to rowHolders.size,
                    "from" to scroller.scrollY,
                    "to" to target,
                    "max" to maxScroll,
                    "vp" to scroller.height,
                ),
            )
            scrollAnim?.cancel()
            scrollTargetY = target
            if (allowMotion) {
                scrollAnim = ObjectAnimator.ofInt(scroller, "scrollY", scroller.scrollY, target).apply {
                    duration = 140L
                    interpolator = DecelerateInterpolator()
                    start()
                }
            } else {
                scroller.scrollTo(0, target)
            }
        }
    }

    private fun triggerPrimary(ctx: Context, item: RecentsItem) {
        if (!RecentsState.canActivate(item in shownItems)) return
        when (item) {
            is RecentsItem.TaskItem -> triggerOpen(ctx, item.task)
            is RecentsItem.AppItem -> triggerLaunchApp(ctx, item.app, launchTargetDisplay())
        }
    }

    private fun triggerLaunchApp(ctx: Context, appItem: LauncherApp, targetDisplay: Int) {
        val locked = AynActions.lockedDisplay()
        if (locked != null && targetDisplay == locked) {
            val name = RecentsState.screenName(locked)
            Feedback.show(ctx, FeedbackType.SCREEN_LOCK, "$name locked", false, locked)
            return
        }
        dismiss()
        LauncherApps.launch(appItem, targetDisplay, ctx)
    }

    private fun triggerFavorite(ctx: Context, appItem: LauncherApp) {
        val fav = LauncherActions.toggleFavorite(ctx, appItem.pkg)
        favoritePkgs = LauncherStore.favorites(ctx).toHashSet()
        val msg = if (fav) "Favorited: ${appItem.label}" else "Unfavorited: ${appItem.label}"
        Feedback.show(ctx, FeedbackType.RECENTS, msg, fav, overlayDisplay)
        rebuildList(keepSelection = true)
    }

    private fun triggerOpen(ctx: Context, task: RecentsTask) {
        val locked = AynActions.lockedDisplay()
        if (locked != null && task.display == locked) {
            val name = RecentsState.screenName(locked)
            Feedback.show(ctx, FeedbackType.SCREEN_LOCK, "$name locked", false, locked)
            return
        }
        dismiss()
        Bg.post { RecentsTasks.open(ctx, task) }
    }

    private fun triggerClose(ctx: Context, task: RecentsTask) {
        val locked = AynActions.lockedDisplay()
        if (locked != null && task.display == locked) {
            val name = RecentsState.screenName(locked)
            Feedback.show(ctx, FeedbackType.SCREEN_LOCK, "$name locked", false, locked)
            return
        }
        if (task.pkg in lockedPkgs) {
            Feedback.show(ctx, FeedbackType.RECENTS, "Locked: ${task.label}", false, overlayDisplay)
            return
        }
        val seq = sessionSeq.get()
        val mseq = mutateSeq.incrementAndGet()
        allTasks = allTasks.filterNot { it.rootId == task.rootId }
        buzz(ctx, false)
        rebuildList(keepSelection = true)
        Bg.post {
            val closed = RecentsTasks.close(ctx, task)
            val updated = RecentsTasks.query(ctx)
            assembly.home.refreshTasksIfLive(updated)
            val pkgs = Prefs.recentsLockedPackages(ctx)
            main.post {
                if (!closed) {
                    Toast.makeText(ctx, "Couldn't close ${task.label}", Toast.LENGTH_SHORT).show()
                }
                if (!openFlag || sessionSeq.get() != seq || mutateSeq.get() != mseq) return@post
                allTasks = updated
                lockedPkgs = pkgs
                rebuildList(keepSelection = true)
            }
        }
    }

    private fun triggerLock(ctx: Context, task: RecentsTask) {
        val nowLocked = Prefs.toggleRecentsLockedPackage(ctx, task.pkg)
        lockedPkgs = Prefs.recentsLockedPackages(ctx)
        val msg = if (nowLocked) "Locked: ${task.label}" else "Unlocked: ${task.label}"
        Feedback.show(ctx, FeedbackType.RECENTS, msg, nowLocked, overlayDisplay)
        rebuildList(keepSelection = true)
    }

    private fun triggerMove(ctx: Context, task: RecentsTask) {
        val target = RecentsState.otherDisplay(task.display)
        val locked = AynActions.lockedDisplay()
        if (locked != null && (target == locked || task.display == locked)) {
            val name = RecentsState.screenName(locked)
            Feedback.show(ctx, FeedbackType.SCREEN_LOCK, "$name locked", false, locked)
            return
        }
        val seq = sessionSeq.get()
        val mseq = mutateSeq.incrementAndGet()
        allTasks = allTasks.map { if (it.rootId == task.rootId) it.copy(display = target) else it }
        rebuildList(keepSelection = true)
        Bg.post {
            val moved = RecentsTasks.move(ctx, task) != null
            val updated = RecentsTasks.query(ctx)
            assembly.home.refreshTasksIfLive(updated)
            val pkgs = Prefs.recentsLockedPackages(ctx)
            main.post {
                if (!moved) {
                    Toast.makeText(ctx, "Couldn't move ${task.label}", Toast.LENGTH_SHORT).show()
                }
                if (!openFlag || sessionSeq.get() != seq || mutateSeq.get() != mseq) return@post
                allTasks = updated
                lockedPkgs = pkgs
                rebuildList(keepSelection = true)
            }
        }
    }

    private fun triggerAppInfo(ctx: Context, pkg: String) {
        val display = overlayDisplay
        dismiss()
        Bg.post { RecentsTasks.openAppInfoPkg(ctx, pkg, display) }
    }

    private fun triggerClearAll(ctx: Context) {
        val targets = clearableTasks()
        if (targets.isEmpty()) return
        val seq = sessionSeq.get()
        val mseq = mutateSeq.incrementAndGet()
        val lockedDisp = AynActions.lockedDisplay()
        val removedIds = targets
            .filter { (lockedDisp == null || it.display != lockedDisp) && it.pkg !in lockedPkgs }
            .mapTo(HashSet()) { it.rootId }
        if (removedIds.isNotEmpty()) {
            allTasks = allTasks.filterNot { it.rootId in removedIds }
            rebuildList(keepSelection = true)
        }
        Bg.post {
            val res = RecentsTasks.clearAll(ctx, targets)
            val msg = when {
                res.cleared == 0 && res.skippedScreenLocked > 0 -> "Screen locked"
                res.cleared == 0 && res.skippedLocked > 0 -> "All apps locked"
                res.cleared == 0 -> "Nothing to clear"
                res.skippedLocked > 0 -> "Cleared ${res.cleared} (${res.skippedLocked} locked)"
                else -> "Cleared ${res.cleared}"
            }
            Feedback.show(ctx, FeedbackType.RECENTS, msg, res.cleared > 0, overlayDisplay)
            val updated = RecentsTasks.query(ctx)
            assembly.home.refreshTasksIfLive(updated)
            val pkgs = Prefs.recentsLockedPackages(ctx)
            main.post {
                if (!openFlag || sessionSeq.get() != seq || mutateSeq.get() != mseq) return@post
                allTasks = updated
                lockedPkgs = pkgs
                rebuildList(keepSelection = true)
            }
        }
    }
}
