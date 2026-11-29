package dev.popcat19.thorutil.recents

import android.animation.ObjectAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.PinMode
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.Rotation
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.feedback.FeedbackType
import dev.popcat19.thorutil.launcher.LauncherActions
import dev.popcat19.thorutil.launcher.LauncherActivity
import dev.popcat19.thorutil.launcher.LauncherApp
import dev.popcat19.thorutil.launcher.LauncherApps
import dev.popcat19.thorutil.launcher.LauncherStore
import dev.popcat19.thorutil.launcher.LauncherUsage
import dev.popcat19.thorutil.pmd.PmdColor
import dev.popcat19.thorutil.pmd.PmdFonts
import dev.popcat19.thorutil.pmd.PmdPalette
import dev.popcat19.thorutil.pmd.PmdScroll
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class RecentsTab(val label: String) {
    TOP("Top"),
    BOTTOM("Bottom"),
    ALL("All"),
}

object RecentsOverlay {
    private const val TAG = "ThorUtil/Recents"
    private const val REPEAT_DELAY_MS = 280L
    private const val REPEAT_MS = 90L
    private const val CLEAR_CONFIRM_MS = 2_500L
    private const val OUTSIDE_TAP_GRACE_MS = 450L
    private const val HAT_THRESH = 0.5f
    private const val STICK_ENTER = 0.55f
    private const val STICK_EXIT = 0.30f
    private const val TRIGGER_ENTER = 0.35f
    private const val TRIGGER_EXIT = 0.15f
    private const val TRIGGER_DEBOUNCE_MS = 220L

    private enum class NavDir { NONE, UP, DOWN, LEFT, RIGHT }

    private val main = Handler(Looper.getMainLooper())
    private val sessionSeq = AtomicLong(0L)
    private val mutateSeq = AtomicLong(0L)

    @Volatile
    private var openFlag = false

    @Volatile
    private var imeActive = false

    @Volatile
    private var lastAppCtx: Context? = null

    // Main-thread only state.
    private var appCtx: Context? = null
    private var wm: WindowManager? = null
    private var rootView: FrameLayout? = null
    private var scrollView: ScrollView? = null
    private var listContainer: LinearLayout? = null
    private var searchRowView: LinearLayout? = null
    private var searchPromptView: TextView? = null
    private var searchInput: EditText? = null
    private var searchClearBtn: ImageButton? = null
    private var tabViews: Map<RecentsTab, LinearLayout> = emptyMap()
    private var tabLabelViews: Map<RecentsTab, TextView> = emptyMap()
    private var tabMetaViews: Map<RecentsTab, TextView> = emptyMap()
    private var clearBtn: TextView? = null
    private var footerFocusedView: PromptRowBar? = null
    private var footerDividerView: View? = null
    private var footerGlobalLabelView: TextView? = null
    private var footerGlobalView: LinearLayout? = null
    private var rowViews: List<View> = emptyList()
    private var pmd: PmdPalette = PmdColor.generate(PmdColor.DEFAULT_HUE, dark = true)
    private var isDualPane = false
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
    private var keyRepeatCode = 0
    private var keyRepeatTask: Runnable? = null
    private var motionDir = NavDir.NONE
    private var motionRepeatTask: Runnable? = null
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
            updateHeaderAndFooter()
        }
    }

    private fun buzz(ctx: Context, value: Boolean) {
        if (Feedback.hapticOn(ctx, FeedbackType.RECENTS)) {
            Feedback.buzz(ctx, Feedback.hapticFor(ctx, value))
        }
    }

    fun isOpen(): Boolean = openFlag

    fun toggle(ctx: Context, display: Int? = null) {
        if (openFlag) dismiss() else open(ctx, display)
    }

    fun open(ctx: Context, display: Int? = null) {
        val app = ctx.applicationContext
        lastAppCtx = app
        val seq = sessionSeq.incrementAndGet()
        openFlag = true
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
            if (sessionSeq.get() != seq) return@post
            // Redirect gamepad joystick/hat routing to the overlay's display while open.
            AynActions.acquireFocusLockOverride(app, targetDisplay)
            if (sessionSeq.get() != seq) {
                AynActions.releaseFocusLockOverride(app)
                return@post
            }
            main.post {
                if (sessionSeq.get() != seq) {
                    Bg.post { AynActions.releaseFocusLockOverride(app) }
                    return@post
                }
                showOnMain(app, targetDisplay, tasks, pkgs, favs, quickScores)
            }
            // Load installed apps and weekly usage stats asynchronously so opening has zero added latency.
            val apps = LauncherApps.load(app)
            val freshScores = LauncherUsage.scores(app, refreshSystem = true)
            main.post {
                if (!openFlag || sessionSeq.get() != seq) return@post
                installedApps = apps
                usageScores = freshScores
                if (searchQuery.isNotBlank()) rebuildList(keepSelection = true)
            }
        }
    }

    fun dismiss(releaseInput: Boolean = true) {
        sessionSeq.incrementAndGet()
        openFlag = false
        imeActive = false
        val app = lastAppCtx
        if (Looper.myLooper() == Looper.getMainLooper()) {
            removeOnMain()
        } else {
            main.post { removeOnMain() }
        }
        if (releaseInput && app != null) {
            Bg.post { AynActions.releaseFocusLockOverride(app) }
        }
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

    fun onDisplayChanged() {
        if (openFlag) dismiss()
    }

    fun onBack(ctx: Context) {
        if (!openFlag) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            handleBackOnMain()
        } else {
            main.post { handleBackOnMain() }
        }
    }

    fun onKeyUp(code: Int) {
        main.post {
            if (code == keyRepeatCode) stopKeyRepeat()
            if (code == KeyEvent.KEYCODE_BUTTON_L2) l2DigitalDown = false
            if (code == KeyEvent.KEYCODE_BUTTON_R2) r2DigitalDown = false
        }
    }

    fun onKeyEvent(ctx: Context, e: KeyEvent): Boolean {
        if (!openFlag) return false
        val code = e.keyCode
        val imeOn = imeActive
        val isCtrlClear = e.isCtrlPressed && (code == KeyEvent.KEYCODE_U || code == KeyEvent.KEYCODE_W)
        val isDirectText = !imeOn && (
            code == KeyEvent.KEYCODE_DEL ||
                code == KeyEvent.KEYCODE_FORWARD_DEL ||
                isPrintableKey(e)
            )
        if (!isHandledKey(code, imeOn) && !isCtrlClear && !isDirectText) return false

        val app = ctx.applicationContext
        val action = e.action
        val repeat = e.repeatCount
        val unicode = if (isDirectText && isPrintableKey(e)) e.unicodeChar else 0
        if (Looper.myLooper() == Looper.getMainLooper()) {
            handleKeyEventOnMain(app, code, action, repeat, unicode, isCtrlClear, isDirectText)
        } else {
            main.post { handleKeyEventOnMain(app, code, action, repeat, unicode, isCtrlClear, isDirectText) }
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
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT -> !imeOn
        else -> false
    }

    private fun handleKeyEventOnMain(
        ctx: Context,
        code: Int,
        action: Int,
        repeatCount: Int,
        unicode: Int,
        isCtrlClear: Boolean,
        isDirectText: Boolean,
    ) {
        if (action == KeyEvent.ACTION_UP) {
            if (code == keyRepeatCode) stopKeyRepeat()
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
        handleKeyDownOnMain(ctx, code)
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
            when (newDir) {
                NavDir.UP -> {
                    moveSelection(-1, wrap = true, instantScroll = false)
                    startMotionRepeat(NavDir.UP, -1)
                }
                NavDir.DOWN -> {
                    moveSelection(1, wrap = true, instantScroll = false)
                    startMotionRepeat(NavDir.DOWN, 1)
                }
                NavDir.LEFT -> if (!imeActive) stepTab(-1)
                NavDir.RIGHT -> if (!imeActive) stepTab(1)
                NavDir.NONE -> Unit
            }
        }

        // Gamepads often emit both BTN_TL2/BTN_TR2 keys and AXIS_LTRIGGER/RTRIGGER on one pull.
        // Deduplicate digital and analog edges into a single latched press per trigger.
        val l2 = max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))
        if (!l2AnalogDown && l2 >= TRIGGER_ENTER) {
            val wasPressed = l2DigitalDown
            l2AnalogDown = true
            if (!wasPressed) fireL2OnMain()
        } else if (l2AnalogDown && l2 < TRIGGER_EXIT) {
            l2AnalogDown = false
        }

        // Xbox mode maps R2 to AXIS_RTRIGGER; Odin mode may also emit AXIS_GAS.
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
            NavDir.LEFT -> if (stickX <= -STICK_EXIT && ax >= ay * 0.7f) return NavDir.LEFT
            NavDir.RIGHT -> if (stickX >= STICK_EXIT && ax >= ay * 0.7f) return NavDir.RIGHT
            NavDir.NONE -> Unit
        }
        if (ay < STICK_ENTER && ax < STICK_ENTER) return NavDir.NONE
        return if (ay >= ax) {
            if (stickY < 0f) NavDir.UP else NavDir.DOWN
        } else {
            if (stickX < 0f) NavDir.LEFT else NavDir.RIGHT
        }
    }

    private fun handleKeyDownOnMain(ctx: Context, code: Int) {
        val wasPending = clearConfirmPending
        if (code != KeyEvent.KEYCODE_BUTTON_R2 && code != KeyEvent.KEYCODE_BUTTON_THUMBR) {
            cancelClearConfirm()
        }
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                moveSelection(-1, wrap = true, instantScroll = false)
                startKeyRepeat(code, -1)
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                moveSelection(1, wrap = true, instantScroll = false)
                startKeyRepeat(code, 1)
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BUTTON_L1 -> stepTab(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_R1 -> stepTab(1)
            KeyEvent.KEYCODE_BUTTON_L2 -> {
                val wasPressed = l2DigitalDown || l2AnalogDown
                l2DigitalDown = true
                if (!wasPressed) fireL2OnMain()
            }
            KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_SEARCH -> toggleImeOnMain()
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                shownItems.getOrNull(selectedIndex)?.let { triggerPrimary(ctx, it) }
            }
            KeyEvent.KEYCODE_BUTTON_X -> {
                val item = shownItems.getOrNull(selectedIndex)
                if (item is RecentsItem.TaskItem) triggerClose(ctx, item.task)
            }
            KeyEvent.KEYCODE_BUTTON_Y -> {
                when (val item = shownItems.getOrNull(selectedIndex)) {
                    is RecentsItem.TaskItem -> triggerLock(ctx, item.task)
                    is RecentsItem.AppItem -> triggerFavorite(ctx, item.app)
                    null -> Unit
                }
            }
            KeyEvent.KEYCODE_BUTTON_START -> {
                when (val item = shownItems.getOrNull(selectedIndex)) {
                    is RecentsItem.TaskItem -> triggerMove(ctx, item.task)
                    is RecentsItem.AppItem -> triggerLaunchApp(ctx, item.app, otherDisplay(launchTargetDisplay()))
                    null -> Unit
                }
            }
            KeyEvent.KEYCODE_BUTTON_SELECT -> {
                shownItems.getOrNull(selectedIndex)?.let { triggerAppInfo(ctx, it.pkg) }
            }
            KeyEvent.KEYCODE_BUTTON_R2 -> {
                val wasPressed = r2DigitalDown || r2AnalogDown
                r2DigitalDown = true
                if (!wasPressed) fireR2OnMain(ctx)
            }
            KeyEvent.KEYCODE_BUTTON_THUMBR -> handleClearShortcutOnMain(ctx)
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                if (!wasPending) handleBackOnMain()
            }
        }
    }

    private fun handleBackOnMain() {
        when {
            clearConfirmPending -> cancelClearConfirm()
            imeActive -> closeImeOnMain()
            searchQuery.isNotEmpty() -> clearQueryOnMain()
            else -> dismiss()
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
        ed.requestFocus()
        ed.setSelection(ed.text.length)
        updateSearchStyle()
        updateHeaderAndFooter()

        fun showNow() {
            if (!openFlag || !imeActive || imeShowSeq != seq) return
            val cur = searchInput ?: return
            if (!cur.hasFocus()) cur.requestFocus()
            val imm = cur.context.getSystemService(InputMethodManager::class.java)
            imm?.restartInput(cur)
            // Explicit flag 0 (not SHOW_IMPLICIT) ensures soft IME appears even with gamepad/hard-keyboard present.
            imm?.showSoftInput(cur, 0)
            cur.windowInsetsController?.show(android.view.WindowInsets.Type.ime())
        }

        ed.post { showNow() }
        // Rebind Odin's cached mImeInputTargetForSecond so pinned-screen IME never routes to a stale background window.
        if (PinMode.current(app) != PinMode.OFF) {
            Bg.post {
                PinMode.rebindIme(app)
                main.postDelayed({ showNow() }, 80L)
            }
        }
    }

    private fun closeImeOnMain() {
        val ed = searchInput
        val root = rootView
        imeActive = false
        imeWasVisible = false
        imeShowSeq++
        if (ed != null) {
            val imm = ed.context.getSystemService(InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(ed.windowToken, 0)
            ed.windowInsetsController?.hide(android.view.WindowInsets.Type.ime())
            ed.clearFocus()
            ed.isFocusable = false
            ed.isFocusableInTouchMode = false
        }
        root?.requestFocus()
        updateSearchStyle()
        updateHeaderAndFooter()
    }

    private fun fireL2OnMain() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - l2LastFireAt < TRIGGER_DEBOUNCE_MS) return
        l2LastFireAt = now
        toggleImeOnMain()
    }

    private fun fireR2OnMain(ctx: Context) {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - r2LastFireAt < TRIGGER_DEBOUNCE_MS) return
        r2LastFireAt = now
        handleClearShortcutOnMain(ctx)
    }

    private fun toggleImeOnMain() {
        if (imeActive) closeImeOnMain() else openImeOnMain()
    }

    private fun clearQueryOnMain() {
        val ed = searchInput ?: return
        if (ed.text.isNotEmpty()) ed.text.clear()
    }

    private fun handleClearShortcutOnMain(ctx: Context) {
        if (clearConfirmPending) {
            cancelClearConfirm()
            triggerClearAll(ctx)
        } else if (clearableCount() > 0) {
            clearConfirmPending = true
            main.removeCallbacks(clearConfirmTimeout)
            main.postDelayed(clearConfirmTimeout, CLEAR_CONFIRM_MS)
            buzz(ctx, false)
            updateHeaderAndFooter()
        } else {
            Feedback.show(ctx, FeedbackType.RECENTS, "Nothing to clear", false, overlayDisplay)
        }
    }

    private fun startKeyRepeat(code: Int, delta: Int) {
        stopKeyRepeat()
        keyRepeatCode = code
        val r = object : Runnable {
            override fun run() {
                if (!openFlag || keyRepeatCode != code) return stopKeyRepeat()
                moveSelection(delta, wrap = false, instantScroll = true)
                main.postDelayed(this, REPEAT_MS)
            }
        }
        keyRepeatTask = r
        main.postDelayed(r, REPEAT_DELAY_MS)
    }

    private fun stopKeyRepeat() {
        keyRepeatTask?.let { main.removeCallbacks(it) }
        keyRepeatTask = null
        keyRepeatCode = 0
    }

    private fun startMotionRepeat(dir: NavDir, delta: Int) {
        stopMotionRepeat()
        val r = object : Runnable {
            override fun run() {
                if (!openFlag || motionDir != dir) return stopMotionRepeat()
                moveSelection(delta, wrap = false, instantScroll = true)
                main.postDelayed(this, REPEAT_MS)
            }
        }
        motionRepeatTask = r
        main.postDelayed(r, REPEAT_DELAY_MS)
    }

    private fun stopMotionRepeat() {
        motionRepeatTask?.let { main.removeCallbacks(it) }
        motionRepeatTask = null
    }

    private fun cancelClearConfirm() {
        if (!clearConfirmPending) return
        clearConfirmPending = false
        main.removeCallbacks(clearConfirmTimeout)
        updateHeaderAndFooter()
    }

    private fun View.noFocus() {
        isFocusable = false
        isFocusableInTouchMode = false
    }

    private fun launchTargetDisplay(): Int = when (activeTab) {
        RecentsTab.TOP -> AynActions.TOP
        RecentsTab.BOTTOM -> AynActions.BOTTOM
        RecentsTab.ALL -> overlayDisplay
    }

    private fun otherDisplay(display: Int): Int =
        if (display == AynActions.BOTTOM) AynActions.TOP else AynActions.BOTTOM

    private fun showOnMain(
        app: Context,
        displayId: Int,
        tasks: List<RecentsTask>,
        pkgs: Set<String>,
        favs: Set<String>,
        scores: Map<String, Double>,
    ) {
        removeOnMain()

        val a11y = Feedback.a11y
        val base = a11y ?: app.takeIf { Rotation.canOverlay(it) }
        if (base == null) {
            openFlag = false
            Bg.post { AynActions.releaseFocusLockOverride(app) }
            Log.w(TAG, "cannot show recents overlay: neither a11y service nor overlay permission")
            return
        }
        val type = if (a11y != null) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }
        val d = app.getSystemService(DisplayManager::class.java).getDisplay(displayId)
        if (d == null) {
            openFlag = false
            Bg.post { AynActions.releaseFocusLockOverride(app) }
            return
        }
        val wctx = base.createDisplayContext(d).createWindowContext(type, null)
        val dm = wctx.resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()

        appCtx = app
        pmd = PmdColor.resolve(app)
        overlayDisplay = displayId
        activeTab = if (displayId == AynActions.BOTTOM) RecentsTab.BOTTOM else RecentsTab.TOP
        allTasks = tasks
        installedApps = emptyList()
        usageScores = scores
        lockedPkgs = pkgs
        favoritePkgs = favs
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
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (onKeyEvent(app, event)) return true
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
                            dismiss()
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

        val dualPane = dm.widthPixels >= dp(600)
        isDualPane = dualPane
        val panelW = if (dualPane) {
            min((dm.widthPixels * 0.90f).toInt(), dp(780))
        } else {
            min((dm.widthPixels * 0.92f).toInt(), dp(540))
        }
        val targetPanelH = if (dualPane) {
            min((dm.heightPixels * 0.78f).toInt(), dp(440))
        } else {
            min((dm.heightPixels * 0.74f).toInt(), dp(540))
        }

        // Fixed clamped panel height prevents vertical layout shifting across tab switches, task closes, and search typing.
        val panel = object : LinearLayout(wctx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val rootH = (scrim.measuredHeight.takeIf { it > 0 } ?: dm.heightPixels) - imeBottomInset
                val maxH = (rootH - dp(24)).coerceAtLeast(dp(200))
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
                cornerRadius = dp(16).toFloat()
                setStroke(dp(2), pmd.base06Argb)
            }
            setPadding(dp(12), dp(12), dp(12), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                panelW,
                targetPanelH,
                Gravity.CENTER,
            )
        }

        // Title bar elements (hosted in left sidebar on dual-pane, or top row on narrow portrait).
        val titleRow = LinearLayout(wctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            noFocus()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) }
        }
        val titleView = TextView(wctx).apply {
            text = "Recents"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(pmd.base06Argb)
            typeface = PmdFonts.fredokaTypeface(wctx, 600)
            noFocus()
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleRow.addView(titleView)

        val clearView = TextView(wctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(pmd.base06Argb)
            typeface = PmdFonts.fredokaTypeface(wctx, 500)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            maxLines = 1
            noFocus()
            setOnClickListener {
                cancelClearConfirm()
                triggerClearAll(app)
            }
            layoutParams = if (dualPane) {
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(8) }
            } else {
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(6) }
            }
        }
        if (!dualPane) titleRow.addView(clearView)

        val closeOverlayBtn = ImageButton(wctx).apply {
            setImageResource(R.drawable.ic_pip_close)
            imageTintList = ColorStateList.valueOf(pmd.base05Argb)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(pmd.base02Argb)
            }
            val p = dp(6)
            setPadding(p, p, p, p)
            contentDescription = "Close recents"
            noFocus()
            setOnClickListener { dismiss() }
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
        }
        titleRow.addView(closeOverlayBtn)

        // PMD input shell (`base00`, 8dp radius, 2dp base02 rest / base06 active).
        val searchBox = LinearLayout(wctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            noFocus()
            setPadding(dp(10), dp(7), dp(6), dp(7))
            setOnClickListener { openImeOnMain() }
            setOnTouchListener { _, ev ->
                if (ev.actionMasked == MotionEvent.ACTION_UP && !imeActive) openImeOnMain()
                false
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) }
        }
        val promptMark = TextView(wctx).apply {
            text = ">"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(pmd.base04Argb)
            typeface = PmdFonts.firaCodeTypeface(wctx, 600)
            noFocus()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = dp(7) }
        }
        searchBox.addView(promptMark)

        val edit = object : EditText(wctx) {
            override fun onKeyPreIme(keyCode: Int, event: KeyEvent?): Boolean {
                if (keyCode == KeyEvent.KEYCODE_BACK && event?.action == KeyEvent.ACTION_UP && imeActive) {
                    closeImeOnMain()
                    return true
                }
                return super.onKeyPreIme(keyCode, event)
            }
        }.apply {
            hint = if (dualPane) "Search (L2 / type)" else "Search tasks & apps (L2 / type)"
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = PmdFonts.fredokaTypeface(wctx, 500)
            setTextColor(pmd.base05Argb)
            setHintTextColor(pmd.base04Argb)
            background = null
            setPadding(0, 0, 0, 0)
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            noFocus()
            setOnClickListener { openImeOnMain() }
            setOnTouchListener { _, ev ->
                if (ev.actionMasked == MotionEvent.ACTION_UP && !imeActive) openImeOnMain()
                false
            }
            doAfterTextChanged { editable ->
                val q = editable?.toString() ?: ""
                if (q != searchQuery) {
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
                    shownItems.getOrNull(selectedIndex)?.let { triggerPrimary(app, it) }
                    true
                } else {
                    false
                }
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        searchBox.addView(edit)

        val clearQueryBtn = ImageButton(wctx).apply {
            setImageResource(R.drawable.ic_pip_close)
            imageTintList = ColorStateList.valueOf(pmd.base05Argb)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(pmd.base02Argb)
            }
            val p = dp(4)
            setPadding(p, p, p, p)
            contentDescription = "Clear search"
            visibility = View.GONE
            noFocus()
            setOnClickListener { clearQueryOnMain() }
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginStart = dp(6) }
        }
        searchBox.addView(clearQueryBtn)

        // Joined segmented tabs (vertical stack in dual-pane sidebar; horizontal row in narrow portrait).
        val tabsContainer = LinearLayout(wctx).apply {
            orientation = if (dualPane) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            noFocus()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                if (!dualPane) bottomMargin = dp(8)
            }
        }
        val builtTabs = LinkedHashMap<RecentsTab, LinearLayout>()
        val builtTabLabels = LinkedHashMap<RecentsTab, TextView>()
        val builtTabMetas = LinkedHashMap<RecentsTab, TextView>()
        val entries = RecentsTab.entries
        entries.forEachIndexed { i, tab ->
            val labelTv = TextView(wctx).apply {
                text = tab.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                noFocus()
                layoutParams = if (dualPane) {
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                } else {
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    )
                }
            }
            val metaTv = TextView(wctx).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = PmdFonts.firaCodeTypeface(wctx, 600)
                maxLines = 1
                noFocus()
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(6) }
            }
            val tabRow = LinearLayout(wctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = if (dualPane) Gravity.CENTER_VERTICAL else Gravity.CENTER
                setPadding(dp(12), dp(7), dp(12), dp(7))
                noFocus()
                addView(labelTv)
                addView(metaTv)
                setOnClickListener {
                    cancelClearConfirm()
                    if (activeTab != tab) {
                        activeTab = tab
                        selectedIndex = 0
                        rebuildList(keepSelection = false)
                    }
                }
                layoutParams = if (dualPane) {
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        if (i < entries.lastIndex) bottomMargin = dp(4)
                    }
                } else {
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (i < entries.lastIndex) marginEnd = dp(4)
                    }
                }
            }
            builtTabs[tab] = tabRow
            builtTabLabels[tab] = labelTv
            builtTabMetas[tab] = metaTv
            tabsContainer.addView(tabRow)
        }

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

        if (dualPane) {
            val leftW = min((panelW * 0.34f).toInt(), dp(252))
            val leftPane = LinearLayout(wctx).apply {
                orientation = LinearLayout.VERTICAL
                noFocus()
                layoutParams = LinearLayout.LayoutParams(leftW, LinearLayout.LayoutParams.MATCH_PARENT)
                addView(titleRow)
                addView(searchBox)
                addView(tabsContainer)
                addView(View(wctx).apply {
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                })
                addView(clearView)
            }
            val vDivider = RecentsPrompts.buildSeparator(wctx, pmd, vertical = true, thicknessDp = 2).apply {
                (layoutParams as LinearLayout.LayoutParams).apply {
                    marginStart = dp(10)
                    marginEnd = dp(10)
                }
            }
            val bodyRow = LinearLayout(wctx).apply {
                orientation = LinearLayout.HORIZONTAL
                noFocus()
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                addView(leftPane)
                addView(vDivider)
                addView(scroller)
            }
            panel.addView(bodyRow)
        } else {
            panel.addView(titleRow)
            panel.addView(searchBox)
            panel.addView(tabsContainer)
            panel.addView(scroller)
        }

        val hDivider = RecentsPrompts.buildSeparator(wctx, pmd, vertical = false, thicknessDp = 2).apply {
            (layoutParams as LinearLayout.LayoutParams).apply {
                topMargin = dp(8)
                bottomMargin = dp(6)
            }
        }
        panel.addView(hDivider)

        val footerFocused = PromptRowBar(wctx, dp(8)).apply {
            minimumHeight = dp(22)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val footerGlobal = LinearLayout(wctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            noFocus()
        }
        val footerDivider = RecentsPrompts.buildSeparator(wctx, pmd, vertical = true, thicknessDp = 2, lengthPx = dp(18)).apply {
            (layoutParams as LinearLayout.LayoutParams).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
                gravity = Gravity.CENTER_VERTICAL
            }
        }
        val footerGlobalLabel = TextView(wctx).apply {
            noFocus()
            text = "GLOBAL"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = PmdFonts.firaCodeTypeface(wctx, 600)
            setTextColor(pmd.base04Argb)
            setPadding(dp(2), 0, dp(4), 0)
        }
        val footerRow = LinearLayout(wctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            noFocus()
            setPadding(dp(2), 0, dp(2), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            addView(footerFocused)
            addView(footerDivider)
            addView(footerGlobalLabel)
            addView(footerGlobal)
        }
        panel.addView(footerRow)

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

        val manager = wctx.getSystemService(WindowManager::class.java)
        runCatching {
            manager.addView(scrim, lp)
            wm = manager
            rootView = scrim
            shownAt = android.os.SystemClock.uptimeMillis()
            outsideDownValid = false
            scrollView = scroller
            listContainer = listBox
            searchRowView = searchBox
            searchPromptView = promptMark
            searchInput = edit
            searchClearBtn = clearQueryBtn
            tabViews = builtTabs
            tabLabelViews = builtTabLabels
            tabMetaViews = builtTabMetas
            clearBtn = clearView
            footerFocusedView = footerFocused
            footerDividerView = footerDivider
            footerGlobalLabelView = footerGlobalLabel
            footerGlobalView = footerGlobal
            openFlag = true
            updateSearchStyle()
            rebuildList(keepSelection = false)
            scrim.requestFocus()
            buzz(app, true)
        }.onFailure {
            openFlag = false
            imeActive = false
            Bg.post { AynActions.releaseFocusLockOverride(app) }
            Log.w(TAG, "failed to add recents overlay", it)
        }
    }

    private fun removeOnMain() {
        stopKeyRepeat()
        stopMotionRepeat()
        scrollAnim?.cancel()
        scrollAnim = null
        scrollTargetY = null
        motionDir = NavDir.NONE
        l2DigitalDown = false
        l2AnalogDown = false
        r2DigitalDown = false
        r2AnalogDown = false
        imeActive = false
        main.removeCallbacks(clearConfirmTimeout)
        clearConfirmPending = false
        val ed = searchInput
        val v = rootView
        val manager = wm
        if (ed != null) {
            runCatching {
                ed.context.getSystemService(InputMethodManager::class.java)
                    ?.hideSoftInputFromWindow(ed.windowToken, 0)
            }
        }
        rootView = null
        wm = null
        scrollView = null
        listContainer = null
        searchRowView = null
        searchPromptView = null
        searchInput = null
        searchClearBtn = null
        tabViews = emptyMap()
        tabLabelViews = emptyMap()
        tabMetaViews = emptyMap()
        clearBtn = null
        footerFocusedView = null
        footerDividerView = null
        footerGlobalLabelView = null
        footerGlobalView = null
        rowViews = emptyList()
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
        val tabs = RecentsTab.entries
        val next = (tabs.indexOf(activeTab) + delta + tabs.size) % tabs.size
        activeTab = tabs[next]
        selectedIndex = 0
        rebuildList(keepSelection = false)
    }

    private fun moveSelection(delta: Int, wrap: Boolean, instantScroll: Boolean) {
        val n = shownItems.size
        if (n <= 1) return
        val next = if (wrap) {
            (selectedIndex + delta + n) % n
        } else {
            (selectedIndex + delta).coerceIn(0, n - 1)
        }
        if (next == selectedIndex) return
        selectedIndex = next
        updateRowSelectionStyles()
        updateHeaderAndFooter()
        scrollToSelected(instant = instantScroll)
    }

    private fun updateSearchStyle() {
        val box = searchRowView ?: return
        val d = box.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        box.background = GradientDrawable().apply {
            setColor(pmd.base00Argb)
            cornerRadius = dp(8).toFloat()
            setStroke(
                dp(2),
                if (imeActive) pmd.base06Argb else pmd.base02Argb,
            )
        }
        searchPromptView?.setTextColor(if (imeActive) pmd.base06Argb else pmd.base04Argb)
    }

    private fun rebuildList(keepSelection: Boolean) {
        val container = listContainer ?: return
        val app = appCtx ?: return
        val wctx = container.context
        val dm = wctx.resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()

        shownItems = RecentsSearch.buildItems(allTasks, installedApps, usageScores, activeTab, searchQuery)
        selectedIndex = if (shownItems.isEmpty()) {
            0
        } else if (keepSelection) {
            selectedIndex.coerceIn(0, shownItems.lastIndex)
        } else {
            0
        }

        container.removeAllViews()
        val builtRows = ArrayList<View>(shownItems.size)
        val screenLocked = AynActions.lockedDisplay()
        val launchTarget = launchTargetDisplay()
        val launchTargetName = if (launchTarget == AynActions.BOTTOM) "Bottom" else "Top"

        if (shownItems.isEmpty()) {
            val empty = TextView(wctx).apply {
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
                setPadding(dp(14), dp(22), dp(14), dp(22))
            }
            container.addView(empty)
        } else {
            shownItems.forEachIndexed { idx, item ->
                val row = LinearLayout(wctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(44)
                    noFocus()
                    setPadding(dp(10), dp(6), dp(8), dp(6))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        if (idx > 0) topMargin = dp(4)
                    }
                    setOnClickListener {
                        cancelClearConfirm()
                        selectedIndex = idx
                        triggerPrimary(app, item)
                    }
                }

                val iconView = ImageView(wctx).apply {
                    if (item.icon != null) {
                        setImageDrawable(item.icon)
                    } else {
                        setImageResource(android.R.drawable.sym_def_app_icon)
                    }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                        marginEnd = dp(9)
                    }
                }
                row.addView(iconView)

                val textCol = LinearLayout(wctx).apply {
                    orientation = LinearLayout.VERTICAL
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(6)
                    }
                }
                val titleTv = TextView(wctx).apply {
                    text = RecentsSearch.highlightLabel(item.label, item.matchIndices, pmd.base07Argb)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    typeface = PmdFonts.fredokaTypeface(wctx, 500)
                    setTextColor(pmd.base05Argb)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    noFocus()
                }
                val (subText, subColor) = when (item) {
                    is RecentsItem.TaskItem -> {
                        val task = item.task
                        val isAppLocked = task.pkg in lockedPkgs
                        val isOnLockedScreen = screenLocked != null && task.display == screenLocked
                        val parts = ArrayList<String>(4)
                        parts.add(if (task.display == AynActions.BOTTOM) "Bottom" else "Top")
                        if (task.visible) parts.add("Active")
                        if (isAppLocked) parts.add("Locked")
                        if (isOnLockedScreen) parts.add("Screen locked")
                        val color = when {
                            isAppLocked || isOnLockedScreen -> pmd.base07Argb
                            task.visible -> pmd.base06Argb
                            else -> pmd.base04Argb
                        }
                        parts.joinToString(" · ") to color
                    }
                    is RecentsItem.AppItem -> {
                        val targetLocked = screenLocked != null && launchTarget == screenLocked
                        val parts = ArrayList<String>(3)
                        parts.add("App · Launch on $launchTargetName")
                        if (item.pkg in favoritePkgs) parts.add("★")
                        if (targetLocked) parts.add("Screen locked")
                        val color = if (targetLocked) pmd.base07Argb else pmd.base04Argb
                        parts.joinToString(" · ") to color
                    }
                }
                val subTv = TextView(wctx).apply {
                    text = subText
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    typeface = PmdFonts.fredokaTypeface(wctx, 500)
                    setTextColor(subColor)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    noFocus()
                }
                textCol.addView(titleTv)
                textCol.addView(subTv)
                row.addView(textCol)

                // PMD nested button step-down: inside base02 rows, ordinary icon buttons step down to base01;
                // active uses base06/base00, danger uses base01/base06/+2dp base07, disabled uses base00/base03/+2dp base03 (opacity 1).
                fun actionBtn(
                    iconRes: Int,
                    desc: String,
                    tint: Int,
                    bg: Int,
                    stroke: Int? = null,
                    onClick: () -> Unit,
                ): ImageButton = ImageButton(wctx).apply {
                    setImageResource(iconRes)
                    imageTintList = ColorStateList.valueOf(tint)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(bg)
                        if (stroke != null) setStroke(dp(2), stroke)
                    }
                    val p = dp(5)
                    setPadding(p, p, p, p)
                    contentDescription = desc
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                        marginStart = dp(4)
                    }
                    setOnClickListener {
                        cancelClearConfirm()
                        selectedIndex = idx
                        onClick()
                    }
                }

                when (item) {
                    is RecentsItem.TaskItem -> {
                        val task = item.task
                        val isAppLocked = task.pkg in lockedPkgs
                        val isOnLockedScreen = screenLocked != null && task.display == screenLocked
                        val moveBlocked = screenLocked != null
                        val closeBlocked = isAppLocked || isOnLockedScreen
                        row.addView(
                            actionBtn(
                                iconRes = if (isAppLocked) R.drawable.ic_recents_lock else R.drawable.ic_recents_unlock,
                                desc = if (isAppLocked) "Unlock app" else "Lock app",
                                tint = if (isAppLocked) pmd.base00Argb else pmd.base05Argb,
                                bg = if (isAppLocked) pmd.base06Argb else pmd.base01Argb,
                            ) { triggerLock(app, task) },
                        )
                        row.addView(
                            actionBtn(
                                iconRes = R.drawable.ic_recents_move,
                                desc = "Move screen",
                                tint = if (moveBlocked) pmd.base03Argb else pmd.base05Argb,
                                bg = if (moveBlocked) pmd.base00Argb else pmd.base01Argb,
                                stroke = if (moveBlocked) pmd.base03Argb else null,
                            ) { triggerMove(app, task) },
                        )
                        row.addView(
                            actionBtn(
                                iconRes = R.drawable.ic_recents_info,
                                desc = "App info",
                                tint = pmd.base05Argb,
                                bg = pmd.base01Argb,
                            ) { triggerAppInfo(app, task.pkg) },
                        )
                        row.addView(
                            actionBtn(
                                iconRes = R.drawable.ic_pip_close,
                                desc = "Close app",
                                tint = if (closeBlocked) pmd.base03Argb else pmd.base06Argb,
                                bg = if (closeBlocked) pmd.base00Argb else pmd.base01Argb,
                                stroke = if (closeBlocked) pmd.base03Argb else pmd.base07Argb,
                            ) { triggerClose(app, task) },
                        )
                    }
                    is RecentsItem.AppItem -> {
                        val other = otherDisplay(launchTarget)
                        val otherBlocked = screenLocked != null && other == screenLocked
                        row.addView(
                            actionBtn(
                                iconRes = R.drawable.ic_recents_move,
                                desc = "Launch on other screen",
                                tint = if (otherBlocked) pmd.base03Argb else pmd.base05Argb,
                                bg = if (otherBlocked) pmd.base00Argb else pmd.base01Argb,
                                stroke = if (otherBlocked) pmd.base03Argb else null,
                            ) { triggerLaunchApp(app, item.app, other) },
                        )
                        row.addView(
                            actionBtn(
                                iconRes = R.drawable.ic_recents_info,
                                desc = "App info",
                                tint = pmd.base05Argb,
                                bg = pmd.base01Argb,
                            ) { triggerAppInfo(app, item.pkg) },
                        )
                    }
                }

                builtRows.add(row)
                container.addView(row)
            }
        }

        rowViews = builtRows
        updateRowSelectionStyles()
        updateHeaderAndFooter()
        scrollToSelected(instant = true)
    }

    private fun updateRowSelectionStyles() {
        val wctx = listContainer?.context ?: return
        val dm = wctx.resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()
        rowViews.forEachIndexed { idx, row ->
            val selected = idx == selectedIndex
            row.background = GradientDrawable().apply {
                setColor(pmd.base02Argb)
                cornerRadius = dp(12).toFloat()
                if (selected) setStroke(dp(2), pmd.base06Argb)
            }
            val textCol = (row as? LinearLayout)?.getChildAt(1) as? LinearLayout
            val titleTv = textCol?.getChildAt(0) as? TextView
            titleTv?.setTextColor(if (selected) pmd.base06Argb else pmd.base05Argb)
            titleTv?.typeface = PmdFonts.fredokaTypeface(wctx, if (selected) 600 else 500)
        }
    }

    private fun updateHeaderAndFooter() {
        val wctx = rootView?.context ?: return
        val dm = wctx.resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()
        val screenLocked = AynActions.lockedDisplay()

        val topCount = allTasks.count { it.display == AynActions.TOP }
        val bottomCount = allTasks.count { it.display == AynActions.BOTTOM }
        val allCount = allTasks.size

        val outerR = dp(16).toFloat()
        val innerR = dp(8).toFloat()
        val tabs = RecentsTab.entries
        tabs.forEachIndexed { idx, tab ->
            val container = tabViews[tab] ?: return@forEachIndexed
            val labelTv = tabLabelViews[tab] ?: return@forEachIndexed
            val metaTv = tabMetaViews[tab] ?: return@forEachIndexed
            val count = when (tab) {
                RecentsTab.TOP -> topCount
                RecentsTab.BOTTOM -> bottomCount
                RecentsTab.ALL -> allCount
            }
            val lockTag = when {
                tab == RecentsTab.TOP && screenLocked == AynActions.TOP -> " [L]"
                tab == RecentsTab.BOTTOM && screenLocked == AynActions.BOTTOM -> " [L]"
                else -> ""
            }
            val selected = tab == activeTab
            labelTv.text = tab.label
            labelTv.setTextColor(if (selected) pmd.base00Argb else pmd.base05Argb)
            labelTv.typeface = PmdFonts.fredokaTypeface(wctx, if (selected) 600 else 500)
            metaTv.text = "$count$lockTag"
            metaTv.setTextColor(if (selected) pmd.base00Argb else pmd.base04Argb)
            val radii = if (isDualPane) {
                when {
                    idx == 0 -> floatArrayOf(outerR, outerR, outerR, outerR, innerR, innerR, innerR, innerR)
                    idx == tabs.lastIndex -> floatArrayOf(innerR, innerR, innerR, innerR, outerR, outerR, outerR, outerR)
                    else -> floatArrayOf(innerR, innerR, innerR, innerR, innerR, innerR, innerR, innerR)
                }
            } else {
                when {
                    idx == 0 -> floatArrayOf(outerR, outerR, innerR, innerR, innerR, innerR, outerR, outerR)
                    idx == tabs.lastIndex -> floatArrayOf(innerR, innerR, outerR, outerR, outerR, outerR, innerR, innerR)
                    else -> floatArrayOf(innerR, innerR, innerR, innerR, innerR, innerR, innerR, innerR)
                }
            }
            container.background = GradientDrawable().apply {
                setColor(if (selected) pmd.base06Argb else pmd.base02Argb)
                cornerRadii = radii
            }
        }

        clearBtn?.let { btn ->
            val canClear = clearableCount() > 0
            btn.text = if (clearConfirmPending) "Confirm (R2/R3)" else "Clear all"
            btn.alpha = 1f
            val bg: Int
            val fg: Int
            val stroke: Int
            when {
                clearConfirmPending -> {
                    bg = pmd.base07Argb
                    fg = pmd.base00Argb
                    stroke = pmd.base00Argb
                }
                canClear -> {
                    bg = pmd.base01Argb
                    fg = pmd.base06Argb
                    stroke = pmd.base07Argb
                }
                else -> {
                    bg = pmd.base00Argb
                    fg = pmd.base03Argb
                    stroke = pmd.base03Argb
                }
            }
            btn.setTextColor(fg)
            btn.typeface = PmdFonts.fredokaTypeface(wctx, 500)
            btn.background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(40).toFloat()
                setStroke(dp(2), stroke)
            }
        }

        footerFocusedView?.let { fv ->
            fv.clearPrompts()
            for (p in focusedFooterPrompts()) {
                val chip = RecentsPrompts.buildPromptChip(fv.context, p, palette = pmd)
                if (!p.muted) {
                    chip.setOnClickListener {
                        val ctx = appCtx ?: return@setOnClickListener
                        when (p.glyph) {
                            PromptGlyph.A -> shownItems.getOrNull(selectedIndex)?.let { triggerPrimary(ctx, it) }
                            PromptGlyph.X -> {
                                val item = shownItems.getOrNull(selectedIndex)
                                if (item is RecentsItem.TaskItem) triggerClose(ctx, item.task)
                            }
                            PromptGlyph.Y -> when (val item = shownItems.getOrNull(selectedIndex)) {
                                is RecentsItem.TaskItem -> triggerLock(ctx, item.task)
                                is RecentsItem.AppItem -> triggerFavorite(ctx, item.app)
                                null -> Unit
                            }
                            PromptGlyph.START -> when (val item = shownItems.getOrNull(selectedIndex)) {
                                is RecentsItem.TaskItem -> triggerMove(ctx, item.task)
                                is RecentsItem.AppItem -> triggerLaunchApp(ctx, item.app, otherDisplay(launchTargetDisplay()))
                                null -> Unit
                            }
                            PromptGlyph.SELECT -> shownItems.getOrNull(selectedIndex)?.let { triggerAppInfo(ctx, it.pkg) }
                            PromptGlyph.R2R3 -> handleClearShortcutOnMain(ctx)
                            PromptGlyph.B -> handleBackOnMain()
                            else -> Unit
                        }
                    }
                }
                fv.addPromptView(chip)
            }
        }
        val globals = globalFooterPrompts()
        val showGlobal = globals.isNotEmpty()
        footerDividerView?.visibility = if (showGlobal) View.VISIBLE else View.GONE
        footerGlobalLabelView?.visibility = if (showGlobal) View.VISIBLE else View.GONE
        footerGlobalView?.let { gv ->
            gv.visibility = if (showGlobal) View.VISIBLE else View.GONE
            gv.removeAllViews()
            val gap = (8 * gv.resources.displayMetrics.density).toInt()
            globals.forEachIndexed { idx, p ->
                val chip = RecentsPrompts.buildPromptChip(gv.context, p, palette = pmd)
                if (p.glyph == PromptGlyph.L2L3) {
                    chip.setOnClickListener { toggleImeOnMain() }
                } else if (p.glyph == PromptGlyph.L1R1) {
                    chip.setOnClickListener { stepTab(1) }
                } else if (p.glyph == PromptGlyph.R2R3) {
                    chip.setOnClickListener { appCtx?.let { handleClearShortcutOnMain(it) } }
                }
                if (idx > 0) {
                    chip.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { marginStart = gap }
                }
                gv.addView(chip)
            }
        }
    }

    private fun focusedFooterPrompts(): List<ActionPrompt> {
        val danger = pmd.base07Argb
        if (clearConfirmPending) {
            return listOf(
                ActionPrompt(PromptGlyph.R2R3, "Confirm clear ${clearableCount()}", accentColor = danger),
                ActionPrompt(PromptGlyph.B, "Cancel"),
            )
        }
        val sel = shownItems.getOrNull(selectedIndex)
        val lockedDisp = AynActions.lockedDisplay()
        val out = ArrayList<ActionPrompt>(8)
        when (sel) {
            is RecentsItem.TaskItem -> {
                val task = sel.task
                val onLocked = lockedDisp != null && task.display == lockedDisp
                val appLocked = task.pkg in lockedPkgs
                val target = if (task.display == AynActions.BOTTOM) "top" else "bottom"
                out.add(ActionPrompt(PromptGlyph.A, "Switch", muted = onLocked))
                out.add(ActionPrompt(PromptGlyph.X, "Close", muted = onLocked || appLocked, accentColor = danger))
                out.add(ActionPrompt(PromptGlyph.Y, if (appLocked) "Unlock" else "Lock"))
                out.add(ActionPrompt(PromptGlyph.START, "To $target", muted = lockedDisp != null))
                out.add(ActionPrompt(PromptGlyph.SELECT, "Info"))
            }
            is RecentsItem.AppItem -> {
                val primary = launchTargetDisplay()
                val other = otherDisplay(primary)
                val primaryName = if (primary == AynActions.BOTTOM) "bottom" else "top"
                val otherName = if (other == AynActions.BOTTOM) "bottom" else "top"
                val isFav = sel.pkg in favoritePkgs
                out.add(ActionPrompt(PromptGlyph.A, "Launch $primaryName", muted = lockedDisp == primary))
                out.add(ActionPrompt(PromptGlyph.START, "Launch $otherName", muted = lockedDisp == other))
                out.add(ActionPrompt(PromptGlyph.Y, if (isFav) "Unfav" else "Fav"))
                out.add(ActionPrompt(PromptGlyph.SELECT, "Info"))
            }
            null -> Unit
        }
        val backLabel = when {
            imeActive -> "Hide KB"
            searchQuery.isNotEmpty() -> "Clear"
            else -> "Back"
        }
        out.add(ActionPrompt(PromptGlyph.B, backLabel))
        return out
    }

    private fun globalFooterPrompts(): List<ActionPrompt> {
        if (clearConfirmPending) return emptyList()
        val danger = pmd.base07Argb
        val out = ArrayList<ActionPrompt>(3)
        out.add(ActionPrompt(PromptGlyph.L1R1, "Tab"))
        out.add(ActionPrompt(PromptGlyph.L2L3, if (imeActive) "Hide KB" else "Search"))
        if (clearableCount() > 0) {
            out.add(ActionPrompt(PromptGlyph.R2R3, "Clear all", accentColor = danger))
        }
        return out
    }

    private fun scrollToSelected(instant: Boolean) {
        val scroller = scrollView ?: return
        val allowMotion = !instant && runCatching {
            Settings.Global.getFloat(scroller.context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
        scroller.post {
            val row = rowViews.getOrNull(selectedIndex) ?: return@post
            val contentH = scroller.getChildAt(0)?.height ?: return@post
            val maxScroll = (contentH - scroller.height).coerceAtLeast(0)
            val pad = (10 * scroller.resources.displayMetrics.density).toInt()
            val animRunning = scrollAnim?.isRunning == true
            val refTop = if (!instant && animRunning) (scrollTargetY ?: scroller.scrollY) else scroller.scrollY
            val target = PmdScroll.lookaheadTarget(
                index = selectedIndex,
                count = rowViews.size,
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
        when (item) {
            is RecentsItem.TaskItem -> triggerOpen(ctx, item.task)
            is RecentsItem.AppItem -> triggerLaunchApp(ctx, item.app, launchTargetDisplay())
        }
    }

    private fun triggerLaunchApp(ctx: Context, appItem: LauncherApp, targetDisplay: Int) {
        val locked = AynActions.lockedDisplay()
        if (locked != null && targetDisplay == locked) {
            val name = if (locked == AynActions.BOTTOM) "Bottom" else "Top"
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
            val name = if (locked == AynActions.BOTTOM) "Bottom" else "Top"
            Feedback.show(ctx, FeedbackType.SCREEN_LOCK, "$name locked", false, locked)
            return
        }
        dismiss()
        Bg.post { RecentsTasks.open(ctx, task) }
    }

    private fun triggerClose(ctx: Context, task: RecentsTask) {
        val locked = AynActions.lockedDisplay()
        if (locked != null && task.display == locked) {
            val name = if (locked == AynActions.BOTTOM) "Bottom" else "Top"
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
            RecentsTasks.close(ctx, task)
            val updated = RecentsTasks.query(ctx)
            LauncherActivity.refreshTasksIfLive(updated)
            val pkgs = Prefs.recentsLockedPackages(ctx)
            main.post {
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
        val target = if (task.display == AynActions.BOTTOM) AynActions.TOP else AynActions.BOTTOM
        val locked = AynActions.lockedDisplay()
        if (locked != null && (target == locked || task.display == locked)) {
            val name = if (locked == AynActions.BOTTOM) "Bottom" else "Top"
            Feedback.show(ctx, FeedbackType.SCREEN_LOCK, "$name locked", false, locked)
            return
        }
        val seq = sessionSeq.get()
        val mseq = mutateSeq.incrementAndGet()
        allTasks = allTasks.map { if (it.rootId == task.rootId) it.copy(display = target) else it }
        rebuildList(keepSelection = true)
        Bg.post {
            RecentsTasks.move(ctx, task)
            val updated = RecentsTasks.query(ctx)
            LauncherActivity.refreshTasksIfLive(updated)
            val pkgs = Prefs.recentsLockedPackages(ctx)
            main.post {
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
            LauncherActivity.refreshTasksIfLive(updated)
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
