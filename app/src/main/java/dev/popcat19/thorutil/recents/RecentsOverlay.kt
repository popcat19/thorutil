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
    private var searchInput: EditText? = null
    private var searchClearBtn: ImageButton? = null
    private var tabViews: Map<RecentsTab, TextView> = emptyMap()
    private var clearBtn: TextView? = null
    private var footerView: PromptFlowLayout? = null
    private var rowViews: List<View> = emptyList()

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
                NavDir.LEFT -> stepTab(-1)
                NavDir.RIGHT -> stepTab(1)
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
        cancelClearConfirm()
        imeActive = true
        imeWasVisible = false
        ed.isFocusable = true
        ed.isFocusableInTouchMode = true
        ed.requestFocus()
        ed.setSelection(ed.text.length)
        updateSearchStyle()
        updateHeaderAndFooter()
        ed.post {
            val imm = ed.context.getSystemService(InputMethodManager::class.java)
            imm?.restartInput(ed)
            imm?.showSoftInput(ed, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun closeImeOnMain() {
        val ed = searchInput
        val root = rootView
        imeActive = false
        imeWasVisible = false
        if (ed != null) {
            val imm = ed.context.getSystemService(InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(ed.windowToken, 0)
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
            setBackgroundColor(0xB3000000.toInt())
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
                } else if (imeWasVisible && imeActive) {
                    imeWasVisible = false
                    closeImeOnMain()
                }
                v.onApplyWindowInsets(insets)
            }
        }

        val panelW = min((dm.widthPixels * 0.92f).toInt(), dp(540))
        val maxPanelH = (dm.heightPixels * 0.88f).toInt()
        val defaultMaxListH = (min(maxPanelH, dp(640)) - dp(196)).coerceAtLeast(dp(120))

        val panel = LinearLayout(wctx).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            noFocus()
            background = GradientDrawable().apply {
                setColor(0xF414171D.toInt())
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0x33FFFFFF)
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                panelW,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            )
        }

        // Row 1: Title, Clear all, Close.
        val titleRow = LinearLayout(wctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            noFocus()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) }
        }
        val titleView = TextView(wctx).apply {
            text = "Recents"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            noFocus()
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleRow.addView(titleView)

        val clearView = TextView(wctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(Color.WHITE)
            setPadding(dp(9), dp(5), dp(9), dp(5))
            maxLines = 1
            noFocus()
            setOnClickListener {
                cancelClearConfirm()
                triggerClearAll(app)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = dp(6) }
        }
        titleRow.addView(clearView)

        val closeOverlayBtn = ImageButton(wctx).apply {
            setImageResource(R.drawable.ic_pip_close)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x24FFFFFF)
            }
            val p = dp(5)
            setPadding(p, p, p, p)
            contentDescription = "Close recents"
            noFocus()
            setOnClickListener { dismiss() }
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
        }
        titleRow.addView(closeOverlayBtn)
        panel.addView(titleRow)

        // Row 2: Fuzzel-style search bar (`>` prompt + EditText + inline clear button).
        val searchBox = LinearLayout(wctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            noFocus()
            setPadding(dp(10), dp(6), dp(6), dp(6))
            setOnClickListener { openImeOnMain() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) }
        }
        val promptMark = TextView(wctx).apply {
            text = ">"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(0xFF60A5FA.toInt())
            typeface = Typeface.MONOSPACE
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
            hint = "Search tasks & apps (L2 / type)"
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(Color.WHITE)
            setHintTextColor(0x78FFFFFF)
            background = null
            setPadding(0, 0, 0, 0)
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            noFocus()
            setOnClickListener { openImeOnMain() }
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
            imageTintList = ColorStateList.valueOf(0xCCFFFFFF.toInt())
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x1EFFFFFF)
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
        panel.addView(searchBox)

        // Row 3: Equal-width Top / Bottom / All tab pills.
        val tabsRow = LinearLayout(wctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            noFocus()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) }
        }
        val builtTabs = LinkedHashMap<RecentsTab, TextView>()
        val entries = RecentsTab.entries
        entries.forEachIndexed { i, tab ->
            val tv = TextView(wctx).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(5), dp(8), dp(5))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                noFocus()
                setOnClickListener {
                    cancelClearConfirm()
                    if (activeTab != tab) {
                        activeTab = tab
                        selectedIndex = 0
                        rebuildList(keepSelection = false)
                    }
                }
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i < entries.lastIndex) marginEnd = dp(6)
                }
            }
            builtTabs[tab] = tv
            tabsRow.addView(tv)
        }
        panel.addView(tabsRow)

        val listBox = LinearLayout(wctx).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        val scroller = object : ScrollView(wctx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val rootH = (scrim.measuredHeight.takeIf { it > 0 } ?: dm.heightPixels) - imeBottomInset
                val dynamicMax = min(defaultMaxListH, (rootH - dp(215)).coerceAtLeast(dp(96)))
                super.onMeasure(
                    widthMeasureSpec,
                    MeasureSpec.makeMeasureSpec(dynamicMax, MeasureSpec.AT_MOST),
                )
            }
        }.apply {
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            noFocus()
            addView(listBox)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        panel.addView(scroller)

        val footer = PromptFlowLayout(wctx, dp(10), dp(5)).apply {
            setPadding(dp(2), dp(8), dp(2), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        panel.addView(footer)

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
            searchInput = edit
            searchClearBtn = clearQueryBtn
            tabViews = builtTabs
            clearBtn = clearView
            footerView = footer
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
        searchInput = null
        searchClearBtn = null
        tabViews = emptyMap()
        clearBtn = null
        footerView = null
        rowViews = emptyList()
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
            setColor(if (imeActive) 0x2B3B82F6 else 0x1AFFFFFF)
            cornerRadius = dp(10).toFloat()
            setStroke(
                max(1, dp(if (imeActive) 2 else 1)),
                if (imeActive) 0xFF60A5FA.toInt() else 0x2AFFFFFF,
            )
        }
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
                setTextColor(0x99FFFFFF.toInt())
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
                    setPadding(dp(8), dp(5), dp(6), dp(5))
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
                    text = RecentsSearch.highlightLabel(item.label, item.matchIndices)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(Color.WHITE)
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
                            isAppLocked || isOnLockedScreen -> 0xFFFBBF24.toInt()
                            task.visible -> 0xFF4ADE80.toInt()
                            else -> 0x99FFFFFF.toInt()
                        }
                        parts.joinToString(" · ") to color
                    }
                    is RecentsItem.AppItem -> {
                        val targetLocked = screenLocked != null && launchTarget == screenLocked
                        val parts = ArrayList<String>(3)
                        parts.add("App · Launch on $launchTargetName")
                        if (item.pkg in favoritePkgs) parts.add("★")
                        if (targetLocked) parts.add("Screen locked")
                        val color = if (targetLocked) 0xFFFBBF24.toInt() else 0x8893C5FD.toInt()
                        parts.joinToString(" · ") to color
                    }
                }
                val subTv = TextView(wctx).apply {
                    text = subText
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    setTextColor(subColor)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    noFocus()
                }
                textCol.addView(titleTv)
                textCol.addView(subTv)
                row.addView(textCol)

                fun actionBtn(
                    iconRes: Int,
                    desc: String,
                    tint: Int,
                    bg: Int,
                    alphaVal: Float = 1f,
                    onClick: () -> Unit,
                ): ImageButton = ImageButton(wctx).apply {
                    setImageResource(iconRes)
                    imageTintList = ColorStateList.valueOf(tint)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(bg)
                    }
                    val p = dp(5)
                    setPadding(p, p, p, p)
                    alpha = alphaVal
                    contentDescription = desc
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                        marginStart = dp(3)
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
                                tint = if (isAppLocked) 0xFFFBBF24.toInt() else 0xCCFFFFFF.toInt(),
                                bg = if (isAppLocked) 0x33FBBF24 else 0x1EFFFFFF,
                            ) { triggerLock(app, task) },
                        )
                        row.addView(
                            actionBtn(
                                iconRes = R.drawable.ic_recents_move,
                                desc = "Move screen",
                                tint = 0xE6FFFFFF.toInt(),
                                bg = 0x1EFFFFFF,
                                alphaVal = if (moveBlocked) 0.3f else 1f,
                            ) { triggerMove(app, task) },
                        )
                        row.addView(
                            actionBtn(
                                iconRes = R.drawable.ic_recents_info,
                                desc = "App info",
                                tint = 0xE6FFFFFF.toInt(),
                                bg = 0x1EFFFFFF,
                            ) { triggerAppInfo(app, task.pkg) },
                        )
                        row.addView(
                            actionBtn(
                                iconRes = R.drawable.ic_pip_close,
                                desc = "Close app",
                                tint = 0xFFF87171.toInt(),
                                bg = 0x26EF4444,
                                alphaVal = if (closeBlocked) 0.25f else 1f,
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
                                tint = 0xE6FFFFFF.toInt(),
                                bg = 0x1EFFFFFF,
                                alphaVal = if (otherBlocked) 0.3f else 1f,
                            ) { triggerLaunchApp(app, item.app, other) },
                        )
                        row.addView(
                            actionBtn(
                                iconRes = R.drawable.ic_recents_info,
                                desc = "App info",
                                tint = 0xE6FFFFFF.toInt(),
                                bg = 0x1EFFFFFF,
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
                setColor(if (selected) 0x383B82F6 else 0x10FFFFFF)
                cornerRadius = dp(10).toFloat()
                if (selected) setStroke(dp(2), 0xFF60A5FA.toInt())
            }
            val textCol = (row as? LinearLayout)?.getChildAt(1) as? LinearLayout
            val titleTv = textCol?.getChildAt(0) as? TextView
            titleTv?.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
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

        for ((tab, tv) in tabViews) {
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
            tv.text = "${tab.label} ($count)$lockTag"
            tv.setTextColor(if (selected) Color.WHITE else 0xCCFFFFFF.toInt())
            tv.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            tv.background = GradientDrawable().apply {
                setColor(if (selected) 0xFF3B82F6.toInt() else 0x20FFFFFF)
                cornerRadius = dp(9).toFloat()
            }
        }

        clearBtn?.let { btn ->
            val canClear = clearableCount() > 0
            btn.text = if (clearConfirmPending) "Confirm (R2/R3)" else "Clear all"
            btn.alpha = if (canClear || clearConfirmPending) 1f else 0.35f
            btn.background = GradientDrawable().apply {
                setColor(if (clearConfirmPending) 0xCCDC2626.toInt() else 0x38EF4444)
                cornerRadius = dp(9).toFloat()
            }
        }

        footerView?.let { fv ->
            fv.removeAllViews()
            for (p in footerPrompts()) {
                val chip = RecentsPrompts.buildPromptChip(fv.context, p)
                if (p.glyph == PromptGlyph.L2L3) {
                    chip.setOnClickListener { toggleImeOnMain() }
                } else if (p.glyph == PromptGlyph.B) {
                    chip.setOnClickListener { handleBackOnMain() }
                }
                fv.addView(chip)
            }
        }
    }

    private fun footerPrompts(): List<ActionPrompt> {
        val danger = 0xFFFCA5A5.toInt()
        if (clearConfirmPending) {
            return listOf(
                ActionPrompt(PromptGlyph.R2R3, "Confirm clear ${clearableCount()}", accentColor = danger),
                ActionPrompt(PromptGlyph.B, "Cancel"),
            )
        }
        val sel = shownItems.getOrNull(selectedIndex)
        val lockedDisp = AynActions.lockedDisplay()
        val out = ArrayList<ActionPrompt>(10)
        if (shownItems.size > 1) out.add(ActionPrompt(PromptGlyph.DPAD, "Select"))
        out.add(ActionPrompt(PromptGlyph.L1R1, "Tab"))
        out.add(ActionPrompt(PromptGlyph.L2L3, if (imeActive) "Hide KB" else "Search"))
        when (sel) {
            is RecentsItem.TaskItem -> {
                val task = sel.task
                val onLocked = lockedDisp != null && task.display == lockedDisp
                val appLocked = task.pkg in lockedPkgs
                val target = if (task.display == AynActions.BOTTOM) "top" else "bottom"
                out.add(ActionPrompt(PromptGlyph.A, "Switch to", muted = onLocked))
                out.add(ActionPrompt(PromptGlyph.X, "Close", muted = onLocked || appLocked, accentColor = danger))
                out.add(ActionPrompt(PromptGlyph.Y, if (appLocked) "Unlock" else "Lock"))
                out.add(ActionPrompt(PromptGlyph.START, "Move to $target", muted = lockedDisp != null))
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
        if (clearableCount() > 0) {
            out.add(ActionPrompt(PromptGlyph.R2R3, "Clear all", accentColor = danger))
        }
        val backLabel = when {
            imeActive -> "Hide KB"
            searchQuery.isNotEmpty() -> "Clear"
            else -> "Back"
        }
        out.add(ActionPrompt(PromptGlyph.B, backLabel))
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
            val top = row.top
            val bottom = row.bottom
            val refTop = if (!instant && scrollAnim?.isRunning == true) (scrollTargetY ?: scroller.scrollY) else scroller.scrollY
            val refBottom = refTop + scroller.height
            val target = when {
                top - pad < refTop -> (top - pad).coerceIn(0, maxScroll)
                bottom + pad > refBottom -> (bottom + pad - scroller.height).coerceIn(0, maxScroll)
                else -> return@post
            }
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
