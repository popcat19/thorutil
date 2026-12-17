package dev.popcat19.thorutil.launcher

import dev.popcat19.thorutil.features.assembly
// Purpose: Render Home panels and route overlay requests through the Recents port.

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.ActivityOptions
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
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
import android.widget.TextClock
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.widget.doAfterTextChanged
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.MainActivity
import dev.popcat19.thorutil.PinMode
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.pmd.PmdAtomTokens
import dev.popcat19.thorutil.pmd.PmdButtonArgb
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdColor
import dev.popcat19.thorutil.pmd.PmdDisplayScale
import dev.popcat19.thorutil.pmd.PmdFonts
import dev.popcat19.thorutil.pmd.PmdPalette
import dev.popcat19.thorutil.pmd.PmdPromptFooterBar
import dev.popcat19.thorutil.pmd.PmdPromptItem
import dev.popcat19.thorutil.pmd.PmdPrompts
import dev.popcat19.thorutil.pmd.PmdPrompts.noFocus
import dev.popcat19.thorutil.pmd.PmdScroll
import dev.popcat19.thorutil.pmd.PmdSearchShell
import dev.popcat19.thorutil.pmd.resolvePmdButtonArgb
import dev.popcat19.thorutil.pmd.resolvePmdInputArgb
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.pmd.PromptRowBar
import dev.popcat19.thorutil.recents.RecentsSearch
import dev.popcat19.thorutil.recents.RecentsTask
import dev.popcat19.thorutil.recents.RecentsTasks
import java.util.EnumMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max

open class LauncherActivity : Activity() {
    private var all: List<LauncherApp> = emptyList()
    private var homePackages: Set<String> = emptySet()
    private var catalogLoaded = false
    private var renderedQuery: String? = null
    private var renderedCols = 0
    private var renderedFavCols = 0
    private var shown: List<LauncherApp> = emptyList()
    private var usageScores: Map<String, Double> = emptyMap()
    private var favApps: List<LauncherApp> = emptyList()
    private var freqApps: List<LauncherApp> = emptyList()
    private var visibleTasks: List<RecentsTask> = emptyList()
    private var display = 0

    @Volatile private var imeUp = false
    @Volatile private var imeActive = false
    private var imeWasVisible = false
    private var imeOpenedAt = 0L
    private var imeShowSeq = 0L
    private var dismissImeOnResume = false
    private val imeRebindCallbacks = mutableListOf<Runnable>()

    // Two-level stratified navigation: parent bento cards first, then strict-scope inner contents.
    @Volatile private var navLevel = NavLevel.CARDS
    private var selectedCard = BentoCard.FAVORITES
    private val innerIndex = EnumMap<BentoCard, Int>(BentoCard::class.java).apply {
        put(BentoCard.MEDIA, 1) // Default to Play/Pause when entering Media.
    }

    private lateinit var rootView: LinearLayout
    private lateinit var stripScroll: HorizontalScrollView
    private lateinit var leftPane: ScrollView
    private lateinit var midPane: ScrollView
    private lateinit var clockCard: LinearLayout
    private lateinit var clockTime: TextClock
    private lateinit var clockDate: TextClock
    private lateinit var rightCard: LinearLayout
    private lateinit var appsScroll: ScrollView
    private lateinit var appsGrid: LinearLayout
    private lateinit var searchPrompt: TextView
    private lateinit var search: EditText
    private lateinit var searchBox: PmdSearchShell
    private lateinit var searchClearBtn: ImageButton
    private lateinit var footerBar: PmdPromptFooterBar
    private lateinit var pmd: PmdPalette
    private var themeApplied = false

    private lateinit var favCard: LinearLayout
    private lateinit var favHeader: TextView
    private lateinit var favGrid: LinearLayout
    private lateinit var freqCard: LinearLayout
    private lateinit var freqHeader: TextView
    private lateinit var freqGrid: LinearLayout
    private lateinit var mediaCard: LinearLayout
    private lateinit var mediaHeader: TextView
    private lateinit var mediaTitle: TextView
    private lateinit var mediaBtns: List<ImageView>
    private lateinit var tasksCard: LinearLayout
    private lateinit var tasksHeader: TextView
    private lateinit var tasksList: LinearLayout
    private lateinit var appsHeader: TextView

    private var favCells: List<View> = emptyList()
    private var freqCells: List<View> = emptyList()
    private var taskRows: List<View> = emptyList()
    private var appsCells: List<View> = emptyList()
    private var appsRows: List<View> = emptyList()
    private var appsCols = 4

    private var mediaOk = false
    private var mediaPlaying = false
    private var mediaHoldUntil = 0L
    private var resumeGen = 0L
    private var refreshGen = 0L
    private var userInteractedSinceResume = false
    private var stickDir: NavDir? = null
    private var stickRepeatTask: Runnable? = null
    private var keyRepeatCode = 0
    private var keyRepeatTask: Runnable? = null
    private var rightStickX = 0f
    private var rightStickY = 0f
    private var rightStickTickTask: Runnable? = null
    private var l2DigitalDown = false
    private var l2AnalogDown = false
    private var l2LastFireAt = 0L
    private var r2DigitalDown = false
    private var r2AnalogDown = false
    private var r2LastFireAt = 0L
    private var consumedBackDown = false
    private var stripScrollAnim: ObjectAnimator? = null
    private var stripScrollTargetX: Int? = null
    private var vertScrollAnim: ObjectAnimator? = null
    private var vertScrollTargetY: Int? = null
    private var appsScrollAnim: ObjectAnimator? = null
    private var appsScrollTargetY: Int? = null
    private var activeMenuDialog: Dialog? = null
    @Volatile private var menuShowing = false
    private val mediaHandler = Handler(Looper.getMainLooper())
    // Separate thread so transport commands never queue behind app loading or shell calls on Bg.
    private val mediaExec = Executors.newSingleThreadExecutor()
    private val mediaPoll = object : Runnable {
        override fun run() {
            mediaRefresh()
            mediaHandler.postDelayed(this, 2000)
        }
    }

    companion object {
        private val live = ConcurrentHashMap<Int, LauncherActivity>()
        private val homeLoad = Executors.newSingleThreadExecutor { task ->
            Thread(task, "thorutil-home").apply { isDaemon = true }
        }
        private const val REPEAT_DELAY_MS = 280L
        private const val REPEAT_MS = 90L
        private const val RIGHT_STICK_DEADZONE = 0.25f
        private const val RIGHT_STICK_TICK_MS = 16L
        private const val TRIGGER_ENTER = 0.35f
        private const val TRIGGER_EXIT = 0.15f
        private const val TRIGGER_DEBOUNCE_MS = 220L
        private const val COL_GAP_DP = 12
        private const val CARD_RADIUS_DP = 16
        private const val ITEM_RADIUS_DP = 12
        private const val STROKE_DP = 2

        // Consumes pad Back when a menu dialog is open, IME is open, search has text on ALL_APPS, or navigation is stratified inside a card.
        fun consumeBack(display: Int): Boolean {
            val a = live[display] ?: return false
            val hasWork = a.menuShowing || a.imeUp || a.imeActive || a.navLevel == NavLevel.INSIDE ||
                (a.selectedCard == BentoCard.ALL_APPS && a.hasSearchQuery())
            if (!hasWork) return false
            a.runOnUiThread { a.handleBack() }
            return true
        }

        fun refreshTasksIfLive(tasks: List<RecentsTask>) {
            for (a in live.values) {
                a.runOnUiThread { a.renderTasks(tasks) }
            }
        }

        fun refreshThemeIfLive() {
            for (a in live.values) {
                a.runOnUiThread { a.applyPmdTheme() }
            }
        }
    }

    private fun hasSearchQuery(): Boolean = ::search.isInitialized && search.text.isNotEmpty()

    private lateinit var uiCtx: android.content.Context

    private fun refreshUiContext() {
        uiCtx = PmdDisplayScale.wrapContext(this)
    }

    private fun dp(v: Int) = PmdPrompts.dp(uiCtx, v)

    private fun favCols(): Int = if (display == AynActions.BOTTOM) 3 else 4

    private fun allowMotion(): Boolean = ValueAnimator.areAnimatorsEnabled()

    // PMD bento container: interactive cards use flat base01 fill (resting borderless, 2dp base05 on pointer hover);
    // uninteractable/passive cards use base00 floor fill with a 2dp base01 border.
    private fun cardBg(
        bg: Int = pmd.base01Argb,
        stroke: Int? = null,
        radiusDp: Int = CARD_RADIUS_DP,
        hoverOutline: Boolean = false,
    ): android.graphics.drawable.Drawable {
        val radii = PmdPrompts.radiiAll(dp(radiusDp).toFloat())
        val strokePx = max(1, dp(STROKE_DP))
        val rest = PmdPrompts.solidRect(
            color = bg,
            radii = radii,
            strokePx = if (stroke != null) strokePx else 0,
            strokeColor = stroke ?: 0,
        )
        if (!hoverOutline || stroke != null) return rest
        val hovered = PmdPrompts.solidRect(
            color = bg,
            radii = radii,
            strokePx = strokePx,
            strokeColor = pmd.base05Argb,
        )
        return android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_hovered), hovered)
            addState(intArrayOf(), rest)
        }
    }

    private fun passiveCardBg(radiusDp: Int = CARD_RADIUS_DP) =
        cardBg(bg = pmd.base00Argb, stroke = pmd.base01Argb, radiusDp = radiusDp)

    // PMD flat interactive surface: base02 on card (base01), canonical hover/focus/pressed states.
    private fun itemBg(
        selected: Boolean,
        restingBg: Int = pmd.base02Argb,
        radiusDp: Int = ITEM_RADIUS_DP,
    ): android.graphics.drawable.Drawable {
        val radii = PmdPrompts.radiiAll(dp(radiusDp).toFloat())
        val strokePx = max(1, dp(STROKE_DP))
        if (restingBg == pmd.base02Argb) {
            return PmdPrompts.buttonBackground(
                pmd = pmd,
                style = PmdButtonStyle.STANDARD,
                radii = radii,
                strokePx = strokePx,
                enabled = true,
                selected = false,
                focused = selected,
            )
        }
        val pressed = PmdPrompts.solidRect(restingBg, radii)
        val hovered = PmdPrompts.solidRect(restingBg, radii, strokePx, pmd.base05Argb)
        val rest = PmdPrompts.solidRect(
            color = if (selected) pmd.base02Argb else restingBg,
            radii = radii,
            strokePx = if (selected) strokePx else 0,
            strokeColor = if (selected) pmd.base06Argb else 0,
        )
        return android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(android.R.attr.state_hovered), hovered)
            addState(intArrayOf(), rest)
        }
    }

    private fun sectionLabel(title: String): TextView = TextView(uiCtx).apply {
        text = title.uppercase()
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTextColor(pmd.base04Argb)
        typeface = PmdFonts.fredokaTypeface(this@LauncherActivity, 500)
        letterSpacing = 0.06f
        noFocus()
        setPadding(dp(2), 0, 0, dp(6))
    }

    private fun bentoCard(bottomMarginDp: Int = 0, passive: Boolean = false): LinearLayout = LinearLayout(uiCtx).apply {
        orientation = LinearLayout.VERTICAL
        background = if (passive) passiveCardBg() else cardBg()
        noFocus()
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            if (bottomMarginDp > 0) bottomMargin = dp(bottomMarginDp)
        }
    }

    // Uses physical display touch slop (not density-capped uiCtx) and directional axis lock so
    // slightly diagonal vertical card drags are never stolen by the outer horizontal strip.
    private inner class AxisLockedHorizontalScrollView(ctx: android.content.Context) : HorizontalScrollView(ctx) {
        private var downX = 0f
        private var downY = 0f
        private var axis = TouchScrollAxis.NONE

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    axis = TouchScrollAxis.NONE
                    return super.onInterceptTouchEvent(ev)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (axis == TouchScrollAxis.NONE) {
                        val slop = ViewConfiguration.get(this@LauncherActivity).scaledTouchSlop.toFloat()
                        axis = LauncherNav.resolveTouchAxis(ev.x - downX, ev.y - downY, slop)
                    }
                    return when (axis) {
                        TouchScrollAxis.HORIZONTAL -> super.onInterceptTouchEvent(ev)
                        TouchScrollAxis.VERTICAL, TouchScrollAxis.NONE -> false
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    axis = TouchScrollAxis.NONE
                    return super.onInterceptTouchEvent(ev)
                }
            }
            return super.onInterceptTouchEvent(ev)
        }
    }

    private inner class AxisLockedVerticalScrollView(
        ctx: android.content.Context,
        private val onVerticalScrollStart: (() -> Unit)? = null,
    ) : ScrollView(ctx) {
        private var downX = 0f
        private var downY = 0f
        private var axis = TouchScrollAxis.NONE
        private var disallowedParent = false

        private fun releaseParent() {
            if (disallowedParent) {
                disallowedParent = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    axis = TouchScrollAxis.NONE
                    releaseParent()
                    return super.onInterceptTouchEvent(ev)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (axis == TouchScrollAxis.NONE) {
                        val slop = ViewConfiguration.get(this@LauncherActivity).scaledTouchSlop.toFloat()
                        axis = LauncherNav.resolveTouchAxis(ev.x - downX, ev.y - downY, slop)
                    }
                    when (axis) {
                        TouchScrollAxis.VERTICAL -> {
                            val canVert = canScrollVertically(1) || canScrollVertically(-1)
                            if (canVert && !disallowedParent) {
                                disallowedParent = true
                                parent?.requestDisallowInterceptTouchEvent(true)
                                onVerticalScrollStart?.invoke()
                            }
                            return super.onInterceptTouchEvent(ev)
                        }
                        TouchScrollAxis.HORIZONTAL -> {
                            releaseParent()
                            return false
                        }
                        TouchScrollAxis.NONE -> return false
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    axis = TouchScrollAxis.NONE
                    releaseParent()
                    return super.onInterceptTouchEvent(ev)
                }
            }
            return super.onInterceptTouchEvent(ev)
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (axis == TouchScrollAxis.NONE) {
                        val slop = ViewConfiguration.get(this@LauncherActivity).scaledTouchSlop.toFloat()
                        axis = LauncherNav.resolveTouchAxis(ev.x - downX, ev.y - downY, slop)
                    }
                    if (axis == TouchScrollAxis.VERTICAL && !disallowedParent &&
                        (canScrollVertically(1) || canScrollVertically(-1))
                    ) {
                        disallowedParent = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                        onVerticalScrollStart?.invoke()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    axis = TouchScrollAxis.NONE
                    releaseParent()
                }
            }
            return super.onTouchEvent(ev)
        }
    }

    private fun cancelScrollAnimations() {
        stripScrollAnim?.cancel()
        vertScrollAnim?.cancel()
        appsScrollAnim?.cancel()
        stripScrollTargetX = null
        vertScrollTargetY = null
        appsScrollTargetY = null
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            userInteractedSinceResume = true
            cancelScrollAnimations()
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun computeColumnMetrics(): Triple<Int, Int, Int> {
        val dm = uiCtx.resources.displayMetrics
        val padH = dp(16)
        val availW = (dm.widthPixels - padH * 2).coerceAtLeast(dp(360))
        val availDp = availW / dm.density
        val colGap = dp(COL_GAP_DP)
        // Asymmetric horizontal bento strip (narrow status / medium favorites / wide all-apps)
        // matching PMD column tiers (296 / 344 / 408+ dp on >= 960dp, responsive below).
        val leftColW: Int
        val midColW: Int
        val rightColW: Int
        when {
            availDp >= 960f -> {
                leftColW = dp(292)
                midColW = dp(340)
                rightColW = (availW - leftColW - midColW - colGap * 2).coerceAtLeast(dp(384))
            }
            availDp >= 600f -> {
                leftColW = dp(296)
                midColW = (availW - leftColW - colGap - dp(20)).coerceIn(dp(280), dp(360))
                rightColW = (availW * 0.56f).toInt().coerceIn(dp(360), dp(520))
            }
            else -> {
                val singleW = (availW - dp(16)).coerceAtLeast(dp(280))
                leftColW = singleW
                midColW = singleW
                rightColW = singleW
            }
        }
        appsCols = ((rightColW - dp(32)) / dp(88)).coerceAtLeast(3)
        return Triple(leftColW, midColW, rightColW)
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        @Suppress("DEPRECATION")
        display = windowManager.defaultDisplay.displayId
        pmd = PmdColor.resolve(this)
        buildLayout()
    }

    private fun buildLayout() {
        renderedQuery = null
        renderedFavCols = 0
        refreshUiContext()
        val padH = dp(16)
        val colGap = dp(COL_GAP_DP)
        val (leftColW, midColW, rightColW) = computeColumnMetrics()

        rootView = LinearLayout(uiCtx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pmd.base00Argb)
            setPadding(padH, dp(12), padH, dp(8))
            isFocusable = true
            isFocusableInTouchMode = true
            defaultFocusHighlightEnabled = false
        }

        // Column 0: Clock + Media + Running Tasks.
        val leftInner = LinearLayout(uiCtx).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
        }
        clockTime = TextClock(uiCtx).apply {
            format12Hour = "h:mm"
            format24Hour = "H:mm"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 38f)
            typeface = PmdFonts.fredokaTypeface(this@LauncherActivity, 700)
            setTextColor(pmd.base06Argb)
            noFocus()
        }
        clockDate = TextClock(uiCtx).apply {
            format12Hour = "EEEE, MMM d"
            format24Hour = "EEEE, MMM d"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = PmdFonts.fredokaTypeface(this@LauncherActivity, 500)
            setTextColor(pmd.base04Argb)
            noFocus()
        }
        clockCard = bentoCard(bottomMarginDp = 12, passive = true).apply {
            addView(clockTime)
            addView(clockDate)
            setOnClickListener {
                userInteractedSinceResume = true
                if (navLevel == NavLevel.INSIDE) {
                    navLevel = NavLevel.CARDS
                    updateSelectionVisuals(scrollToActive = false)
                }
            }
        }
        leftInner.addView(clockCard)

        mediaHeader = sectionLabel("Media")
        mediaTitle = TextView(uiCtx).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = PmdFonts.fredokaTypeface(this@LauncherActivity, 500)
            setTextColor(pmd.base06Argb)
            noFocus()
            setPadding(dp(6), dp(4), dp(6), dp(4))
            setOnClickListener {
                selectCardForPointerAction(BentoCard.MEDIA, if (mediaOk) 1 else 0)
                if (!mediaOk) {
                    LauncherMedia.openListenerSettings(this@LauncherActivity)
                } else {
                    mediaAct(true) { LauncherMedia.playPause(it) }
                    updateFooter()
                }
            }
        }
        mediaBtns = listOf(
            mediaBtn(0, R.drawable.ic_media_prev) { LauncherMedia.previous(it) },
            mediaBtn(1, R.drawable.ic_media_play, true) { LauncherMedia.playPause(it) },
            mediaBtn(2, R.drawable.ic_media_next) { LauncherMedia.next(it) },
        )
        mediaCard = bentoCard(bottomMarginDp = 12).apply {
            visibility = View.GONE
            setOnClickListener { toggleCardEntry(BentoCard.MEDIA) }
            addView(mediaHeader)
            addView(mediaTitle)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                noFocus()
                setPadding(0, dp(6), 0, 0)
                for (btn in mediaBtns) addView(btn)
            })
        }
        leftInner.addView(mediaCard)

        tasksHeader = sectionLabel("Running")
        tasksList = LinearLayout(uiCtx).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
        }
        tasksCard = bentoCard(passive = true).apply {
            setOnClickListener {
                if (visibleTasks.isNotEmpty()) {
                    toggleCardEntry(BentoCard.RUNNING)
                } else if (navLevel == NavLevel.INSIDE) {
                    navLevel = NavLevel.CARDS
                    updateSelectionVisuals(scrollToActive = false)
                }
            }
            addView(tasksHeader)
            addView(tasksList)
        }
        leftInner.addView(tasksCard)

        leftPane = AxisLockedVerticalScrollView(uiCtx).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            noFocus()
            addView(leftInner)
            layoutParams = LinearLayout.LayoutParams(leftColW, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                marginEnd = colGap
            }
        }

        // Column 1: Favorites + Frequent bento cards.
        val midInner = LinearLayout(uiCtx).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
        }
        favHeader = sectionLabel("Favorites")
        favGrid = LinearLayout(uiCtx).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
        }
        favCard = bentoCard(bottomMarginDp = 12).apply {
            visibility = View.GONE
            setOnClickListener { if (favApps.isNotEmpty()) toggleCardEntry(BentoCard.FAVORITES) }
            addView(favHeader)
            addView(favGrid)
        }
        midInner.addView(favCard)

        freqHeader = sectionLabel("Frequent")
        freqGrid = LinearLayout(uiCtx).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
        }
        freqCard = bentoCard().apply {
            visibility = View.GONE
            setOnClickListener { if (freqApps.isNotEmpty()) toggleCardEntry(BentoCard.FREQUENT) }
            addView(freqHeader)
            addView(freqGrid)
        }
        midInner.addView(freqCard)

        midPane = AxisLockedVerticalScrollView(uiCtx).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            noFocus()
            addView(midInner)
            layoutParams = LinearLayout.LayoutParams(midColW, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                marginEnd = colGap
            }
        }

        // Column 2: Inline fuzzel-style search + All Apps grid.
        rightCard = bentoCard().apply {
            setPadding(dp(16), dp(14), dp(16), 0)
            setOnClickListener { toggleCardEntry(BentoCard.ALL_APPS) }
            layoutParams = LinearLayout.LayoutParams(rightColW, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        searchBox = PmdSearchShell(uiCtx).apply {
            onPointerChange = ::updateSearchStyle
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            noFocus()
            setPadding(dp(10), dp(7), dp(6), dp(7))
            setOnClickListener { if (!imeActive) enterSearchWithIme() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) }
        }
        searchPrompt = TextView(uiCtx).apply {
            text = ">"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(pmd.base06Argb)
            typeface = PmdFonts.firaCodeTypeface(this@LauncherActivity, 600)
            noFocus()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = dp(7) }
        }
        searchBox.addView(searchPrompt)
        search = object : EditText(uiCtx) {
            private var consumedBackDown = false

            override fun onKeyPreIme(keyCode: Int, event: KeyEvent?): Boolean {
                if (keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event?.action == KeyEvent.ACTION_DOWN) {
                        if (imeActive || imeUp) {
                            consumedBackDown = true
                            DiagLog.log(
                                "home",
                                DiagDomain.IME,
                                "pre_ime_back",
                                mapOf("disp" to display, "action" to "DOWN", "imeActive" to imeActive, "imeUp" to imeUp),
                            )
                            if (event.repeatCount == 0) dismissIme()
                            return true
                        }
                    } else if (event?.action == KeyEvent.ACTION_UP) {
                        if (consumedBackDown || imeActive || imeUp) {
                            consumedBackDown = false
                            return true
                        }
                    }
                }
                return super.onKeyPreIme(keyCode, event)
            }
        }.apply {
            hint = "Search apps (Y / type)"
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, PmdAtomTokens.fieldFontSize.toFloat())
            typeface = PmdFonts.fredokaTypeface(this@LauncherActivity, PmdAtomTokens.fieldFontWeight)
            setTextColor(pmd.base05Argb)
            setHintTextColor(PmdAtomTokens.fieldPlaceholder.color(pmd).toArgb())
            background = null
            setPadding(0, 0, 0, 0)
            noFocus()
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setOnClickListener { if (!imeActive) enterSearchWithIme() }
            doAfterTextChanged { ed ->
                val q = ed?.toString() ?: ""
                searchClearBtn.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
                innerIndex[BentoCard.ALL_APPS] = 0
                applyFilter()
                if (q.isNotEmpty()) {
                    selectedCard = BentoCard.ALL_APPS
                    navLevel = NavLevel.INSIDE
                    updateSelectionVisuals(scrollToActive = true)
                } else if (selectedCard == BentoCard.ALL_APPS) {
                    scrollAllAppsTo(0)
                }
            }
            setOnEditorActionListener { _, actionId, event ->
                // Hardware ENTER / DPAD_CENTER is handled in dispatchKeyEvent; only handle soft IME action here.
                if (event != null) return@setOnEditorActionListener true
                if (actionId == EditorInfo.IME_ACTION_GO ||
                    actionId == EditorInfo.IME_ACTION_DONE ||
                    actionId == EditorInfo.IME_ACTION_SEARCH
                ) {
                    shown.getOrNull(innerIdx(BentoCard.ALL_APPS))?.let { launchApp(it) }
                    true
                } else {
                    false
                }
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        searchBox.addView(search)
        searchClearBtn = ImageButton(uiCtx).apply {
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
            setOnClickListener {
                search.text.clear()
                dismissIme()
            }
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginStart = dp(6) }
        }
        searchBox.addView(searchClearBtn)
        updateSearchStyle()
        rightCard.addView(searchBox)

        appsHeader = sectionLabel("All apps")
        rightCard.addView(appsHeader)

        appsGrid = LinearLayout(uiCtx).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
        }
        appsScroll = AxisLockedVerticalScrollView(uiCtx) {
            if (imeActive || imeUp) dismissIme()
        }.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            clipToPadding = false
            setPadding(0, 0, 0, dp(14))
            noFocus()
            addView(appsGrid)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        rightCard.addView(appsScroll)

        val strip = LinearLayout(uiCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            noFocus()
            addView(leftPane)
            addView(midPane)
            addView(rightCard)
        }
        stripScroll = AxisLockedHorizontalScrollView(uiCtx).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            isFillViewport = true
            noFocus()
            addView(strip)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        rootView.addView(stripScroll)

        footerBar = PmdPromptFooterBar(uiCtx, pmd, cardSurface = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        rootView.addView(footerBar)
        setContentView(rootView)

        rootView.setOnClickListener { if (imeActive || imeUp) dismissIme() }
        rootView.setOnApplyWindowInsetsListener { v, insets ->
            val vis = insets.isVisible(android.view.WindowInsets.Type.ime())
            val prevUp = imeUp
            imeUp = vis
            if (vis != prevUp || imeActive) {
                DiagLog.log(
                    "home",
                    DiagDomain.IME,
                    "ime_insets",
                    mapOf(
                        "disp" to display,
                        "vis" to vis,
                        "prev" to prevUp,
                        "imeActive" to imeActive,
                        "wasVis" to imeWasVisible,
                        "ageMs" to (android.os.SystemClock.uptimeMillis() - imeOpenedAt),
                    ),
                )
            }
            if (vis) {
                imeWasVisible = true
            } else if (imeWasVisible && imeActive &&
                android.os.SystemClock.uptimeMillis() - imeOpenedAt >= 350L
            ) {
                imeWasVisible = false
                dismissIme()
            }
            v.onApplyWindowInsets(insets)
        }
        rootView.requestFocus()
        updateFooter()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val prevDpi = uiCtx.resources.displayMetrics.densityDpi
        refreshUiContext()
        val nextDpi = uiCtx.resources.displayMetrics.densityDpi
        if (prevDpi != nextDpi) {
            val savedQuery = search.text?.toString().orEmpty()
            val wasIme = imeActive
            buildLayout()
            if (savedQuery.isNotEmpty()) {
                search.setText(savedQuery)
                search.setSelection(savedQuery.length)
            }
            if (wasIme) imeActive = false
            renderTasks(visibleTasks, force = true)
            applyFilter()
            mediaRefresh()
            updateSelectionVisuals(scrollToActive = false)
            stripScroll.post { scrollColumnIntoView() }
            DiagLog.log(
                "home",
                DiagDomain.LAYOUT,
                "config_rebuild",
                mapOf(
                    "disp" to display,
                    "wDp" to newConfig.screenWidthDp,
                    "hDp" to newConfig.screenHeightDp,
                    "dpi" to "$prevDpi->$nextDpi",
                    "card" to selectedCard.name,
                ),
            )
            return
        }
        val (leftColW, midColW, rightColW) = computeColumnMetrics()
        DiagLog.log(
            "home",
            DiagDomain.LAYOUT,
            "config_change",
            mapOf(
                "disp" to display,
                "wDp" to newConfig.screenWidthDp,
                "hDp" to newConfig.screenHeightDp,
                "cols" to "$leftColW/$midColW/$rightColW",
                "card" to selectedCard.name,
            ),
        )
        val colGap = dp(COL_GAP_DP)
        (leftPane.layoutParams as? LinearLayout.LayoutParams)?.apply {
            width = leftColW
            marginEnd = colGap
        }
        (midPane.layoutParams as? LinearLayout.LayoutParams)?.apply {
            width = midColW
            marginEnd = colGap
        }
        (rightCard.layoutParams as? LinearLayout.LayoutParams)?.apply {
            width = rightColW
        }
        leftPane.requestLayout()
        midPane.requestLayout()
        rightCard.requestLayout()
        if (all.isNotEmpty()) {
            applyFilter()
        } else {
            updateSelectionVisuals(scrollToActive = false)
        }
    }

    private fun refreshAppsAndTasks(force: Boolean = true, onApps: () -> Unit = {}) {
        val generation = ++refreshGen
        val ctx = applicationContext
        val requested = SystemClock.uptimeMillis()
        fun current() = generation == refreshGen && !isFinishing && !isDestroyed
        homeLoad.execute {
            val started = SystemClock.uptimeMillis()
            val catalog = LauncherApps.homeCatalog(ctx, force)
            val scores = LauncherUsage.scores(ctx, refreshSystem = false)
            val loaded = SystemClock.uptimeMillis()
            runOnUiThread {
                if (!current()) return@runOnUiThread
                val renderStart = SystemClock.uptimeMillis()
                all = catalog.apps
                homePackages = catalog.homePackages
                usageScores = scores
                val firstLoad = !catalogLoaded
                catalogLoaded = true
                val rebuiltGrid = applyFilter(force = firstLoad)
                onApps()
                if (DiagLog.isEnabled()) {
                    DiagLog.log("home", DiagDomain.STATE, "apps_ready", mapOf(
                        "disp" to display, "count" to all.size, "gridRebuilt" to rebuiltGrid,
                        "queueMs" to started - requested,
                        "loadMs" to loaded - started, "renderMs" to SystemClock.uptimeMillis() - renderStart,
                        "totalMs" to SystemClock.uptimeMillis() - requested,
                    ))
                }
            }
            val tasks = RecentsTasks.query(ctx)
            runOnUiThread {
                if (!current()) return@runOnUiThread
                renderTasks(tasks)
                onApps()
            }
            val freshScores = LauncherUsage.scores(ctx)
            runOnUiThread {
                if (!current()) return@runOnUiThread
                usageScores = freshScores
                applyFilter()
                onApps()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        live[display] = this
        val gen = ++resumeGen
        userInteractedSinceResume = false
        l2DigitalDown = false
        l2AnalogDown = false
        r2DigitalDown = false
        r2AnalogDown = false
        applyPmdTheme()
        if (search.text.isNotEmpty()) search.text.clear()
        if (dismissImeOnResume) dismissIme()
        dismissImeOnResume = false
        navLevel = NavLevel.CARDS
        stripScrollAnim?.cancel()
        vertScrollAnim?.cancel()
        appsScrollAnim?.cancel()
        stripScrollTargetX = 0
        vertScrollTargetY = 0
        appsScrollTargetY = 0
        stripScroll.scrollTo(0, 0)
        leftPane.scrollTo(0, 0)
        midPane.scrollTo(0, 0)
        appsScroll.scrollTo(0, 0)
        mediaHandler.removeCallbacks(mediaPoll)
        mediaHandler.post(mediaPoll)
        updateSelectionVisuals(scrollToActive = false)
        schedulePinnedImeRebind("resume")
        refreshAppsAndTasks(force = false) {
            if (!userInteractedSinceResume && !imeActive && !menuShowing) {
                val initial = LauncherNav.initialCard(availableCards())
                if (initial != selectedCard) {
                    selectedCard = initial
                    updateSelectionVisuals(scrollToActive = false)
                }
                stripScroll.post {
                    if (gen == resumeGen && !userInteractedSinceResume && !imeActive && !menuShowing) {
                        scrollColumnIntoView()
                    }
                }
            }
        }
    }

    private fun applyPmdTheme() {
        val next = PmdColor.resolve(this)
        if (themeApplied && pmd == next) return
        themeApplied = true
        pmd = next
        window.statusBarColor = pmd.base00Argb
        window.navigationBarColor = pmd.base00Argb
        window.insetsController?.let { ic ->
            val lightFlag = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            ic.setSystemBarsAppearance(if (pmd.dark) 0 else lightFlag, lightFlag)
        }
        rootView.setBackgroundColor(pmd.base00Argb)
        clockCard.background = passiveCardBg()
        clockTime.setTextColor(pmd.base06Argb)
        clockDate.setTextColor(pmd.base04Argb)
        mediaTitle.setTextColor(pmd.base06Argb)
        for (b in mediaBtns) {
            b.imageTintList = ColorStateList.valueOf(pmd.base06Argb)
        }
        searchPrompt.setTextColor(pmd.base06Argb)
        search.setTextColor(pmd.base05Argb)
        search.setHintTextColor(PmdAtomTokens.fieldPlaceholder.color(pmd).toArgb())
        searchClearBtn.imageTintList = ColorStateList.valueOf(pmd.base05Argb)
        searchClearBtn.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(pmd.base02Argb)
        }
        footerBar.applyTheme(pmd)
        updateSearchStyle()
        applyFilter(force = true)
        renderTasks(visibleTasks, force = true)
        updateSelectionVisuals(scrollToActive = false)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        DiagLog.log(
            "home",
            DiagDomain.LAYOUT,
            "window_focus",
            mapOf(
                "disp" to display,
                "hasFocus" to hasFocus,
                "nav" to navLevel.name,
                "card" to selectedCard.name,
                "imeActive" to imeActive,
                "imeUp" to imeUp,
                "menu" to menuShowing,
            ),
        )
        if (hasFocus) {
            schedulePinnedImeRebind("window-focus")
        } else {
            cancelPinnedImeRebind()
            stopKeyRepeat()
            stopStickRepeat()
            stopRightStickScroll()
            stickDir = null
        }
    }

    private fun schedulePinnedImeRebind(reason: String) {
        if (display != AynActions.BOTTOM || !Prefs.imeRebindFix(applicationContext) ||
            PinMode.current(applicationContext) != PinMode.BOTTOM
        ) return
        cancelPinnedImeRebind()
        val gen = resumeGen
        for (delayMs in longArrayOf(500L, 1300L)) {
            val callback = Runnable {
                if (gen != resumeGen || live[display] !== this || isFinishing || !hasWindowFocus()) {
                    DiagLog.log(
                        "home", DiagDomain.IME, "rebind_skipped",
                        mapOf("disp" to display, "seq" to gen, "reason" to reason, "delayMs" to delayMs, "focus" to hasWindowFocus()),
                    )
                    return@Runnable
                }
                Bg.post {
                    val rebound = PinMode.rebindIme(applicationContext)
                    DiagLog.log(
                        "home", DiagDomain.IME, "focus_rebind_ime",
                        mapOf("disp" to display, "seq" to gen, "reason" to reason, "delayMs" to delayMs, "ok" to rebound),
                    )
                }
            }
            imeRebindCallbacks.add(callback)
            mediaHandler.postDelayed(callback, delayMs)
        }
    }

    private fun cancelPinnedImeRebind() {
        imeRebindCallbacks.forEach(mediaHandler::removeCallbacks)
        imeRebindCallbacks.clear()
    }

    override fun onPause() {
        cancelPinnedImeRebind()
        dismissImeOnResume = imeActive || imeUp
        if (live[display] === this) live.remove(display)
        resumeGen++
        refreshGen++
        imeUp = false
        imeActive = false
        l2DigitalDown = false
        l2AnalogDown = false
        r2DigitalDown = false
        r2AnalogDown = false
        consumedBackDown = false
        stopKeyRepeat()
        stopStickRepeat()
        stopRightStickScroll()
        stripScrollAnim?.cancel()
        vertScrollAnim?.cancel()
        appsScrollAnim?.cancel()
        activeMenuDialog?.dismiss()
        activeMenuDialog = null
        menuShowing = false
        stickDir = null
        mediaHandler.removeCallbacks(mediaPoll)
        super.onPause()
    }

    private fun availableCards(): Set<BentoCard> {
        val out = HashSet<BentoCard>(5)
        if (mediaCard.visibility == View.VISIBLE) out.add(BentoCard.MEDIA)
        if (visibleTasks.isNotEmpty()) out.add(BentoCard.RUNNING)
        if (favApps.isNotEmpty()) out.add(BentoCard.FAVORITES)
        if (freqApps.isNotEmpty()) out.add(BentoCard.FREQUENT)
        out.add(BentoCard.ALL_APPS)
        return out
    }

    private fun cardItemCount(card: BentoCard): Int = when (card) {
        BentoCard.MEDIA -> if (mediaOk) mediaBtns.size else 1
        BentoCard.RUNNING -> visibleTasks.size
        BentoCard.FAVORITES -> favApps.size
        BentoCard.FREQUENT -> freqApps.size
        BentoCard.ALL_APPS -> shown.size
    }

    private fun innerIdx(card: BentoCard): Int {
        val count = cardItemCount(card)
        if (count <= 0) return 0
        val defaultIdx = if (card == BentoCard.MEDIA && mediaOk) 1 else 0
        return (innerIndex[card] ?: defaultIdx).coerceIn(0, count - 1)
    }

    private fun setInnerIdx(card: BentoCard, idx: Int) {
        val count = cardItemCount(card)
        innerIndex[card] = if (count <= 0) 0 else idx.coerceIn(0, count - 1)
    }

    private fun cardView(card: BentoCard): LinearLayout = when (card) {
        BentoCard.MEDIA -> mediaCard
        BentoCard.RUNNING -> tasksCard
        BentoCard.FAVORITES -> favCard
        BentoCard.FREQUENT -> freqCard
        BentoCard.ALL_APPS -> rightCard
    }

    private fun cardHeader(card: BentoCard): TextView = when (card) {
        BentoCard.MEDIA -> mediaHeader
        BentoCard.RUNNING -> tasksHeader
        BentoCard.FAVORITES -> favHeader
        BentoCard.FREQUENT -> freqHeader
        BentoCard.ALL_APPS -> appsHeader
    }

    private fun columnView(col: Int): View = when (col) {
        0 -> leftPane
        1 -> midPane
        else -> rightCard
    }

    private fun ensureValidSelection() {
        val avail = availableCards()
        if (selectedCard !in avail) {
            selectedCard = LauncherNav.initialCard(avail)
            navLevel = NavLevel.CARDS
        } else if (navLevel == NavLevel.INSIDE && cardItemCount(selectedCard) == 0 && selectedCard != BentoCard.ALL_APPS) {
            navLevel = NavLevel.CARDS
        }
    }

    private fun toggleCardEntry(card: BentoCard) {
        userInteractedSinceResume = true
        if (selectedCard == card && navLevel == NavLevel.INSIDE) {
            if (imeActive || imeUp) dismissIme()
            navLevel = NavLevel.CARDS
            updateSelectionVisuals(scrollToActive = false)
        } else {
            selectCardAndEnter(card, scrollToActive = false)
        }
    }

    private fun selectCardAndEnter(card: BentoCard, idx: Int? = null, scrollToActive: Boolean = true) {
        if (card !in availableCards()) return
        userInteractedSinceResume = true
        if (card != BentoCard.ALL_APPS && (imeActive || imeUp)) dismissIme()
        selectedCard = card
        if (idx != null) setInnerIdx(card, idx)
        navLevel = NavLevel.INSIDE
        updateSelectionVisuals(scrollToActive = scrollToActive)
    }

    // Pointer/touch clicks on inner controls operate directly without trapping the user in INSIDE mode
    // (or dimming sibling cards); if already in INSIDE mode on another card, exits cleanly to CARDS.
    private fun selectCardForPointerAction(card: BentoCard, idx: Int? = null, dismissOtherIme: Boolean = true) {
        if (card !in availableCards()) return
        userInteractedSinceResume = true
        if (card != BentoCard.ALL_APPS && (imeActive || imeUp)) dismissIme()
        if (dismissOtherIme && display == AynActions.BOTTOM) LauncherIme.dismissOther(this)
        if (navLevel == NavLevel.INSIDE && selectedCard != card) {
            navLevel = NavLevel.CARDS
        }
        selectedCard = card
        if (idx != null) setInnerIdx(card, idx)
        updateSelectionVisuals(scrollToActive = false)
    }

    // Explicit ObjectAnimator bypasses Android ScrollView's 250ms ANIMATED_SCROLL_GAP teleport cliff,
    // so rapid directional taps and pane wraps always glide smoothly without skipping.
    private fun scrollColumnIntoView() {
        stripScroll.post {
            val col = columnView(selectedCard.col)
            val viewW = stripScroll.width
            val contentW = stripScroll.getChildAt(0)?.width ?: return@post
            if (viewW <= 0) return@post
            val maxScroll = (contentW - viewW).coerceAtLeast(0)
            val animRunning = stripScrollAnim?.isRunning == true
            val refX = if (animRunning) (stripScrollTargetX ?: stripScroll.scrollX) else stripScroll.scrollX
            val targetX = PmdScroll.lookaheadTarget(
                index = selectedCard.col,
                count = 3,
                itemStart = col.left,
                itemSize = col.width,
                viewportSize = viewW,
                currentScroll = refX,
                maxScroll = maxScroll,
                margin = dp(12),
            )
            if (animRunning && stripScrollTargetX == targetX) return@post
            if (!animRunning && stripScroll.scrollX == targetX) return@post
            DiagLog.log(
                "home",
                DiagDomain.LAYOUT,
                "strip_scroll",
                mapOf(
                    "disp" to display,
                    "card" to selectedCard.name,
                    "from" to stripScroll.scrollX,
                    "to" to targetX,
                    "max" to maxScroll,
                    "vp" to viewW,
                ),
            )
            stripScrollAnim?.cancel()
            stripScrollTargetX = targetX
            if (allowMotion()) {
                stripScrollAnim = ObjectAnimator.ofInt(stripScroll, "scrollX", stripScroll.scrollX, targetX).apply {
                    duration = 180L
                    interpolator = DecelerateInterpolator()
                    start()
                }
            } else {
                stripScroll.scrollTo(targetX, 0)
            }
        }
    }

    private fun scrollCardVerticallyIfNeeded() {
        val card = selectedCard
        val scroller = when (card.col) {
            0 -> leftPane
            1 -> midPane
            else -> return
        }
        scroller.post {
            val curCard = selectedCard
            if (curCard.col != card.col) return@post
            val avail = availableCards()
            val colCards = BentoCard.entries.filter { it.col == curCard.col && it in avail }
            val count = cardItemCount(curCard)
            val idx = innerIdx(curCard)
            val isGridCard = curCard == BentoCard.FAVORITES || curCard == BentoCard.FREQUENT
            val atTopInside = if (isGridCard) {
                idx / favCols().coerceAtLeast(1) == 0
            } else {
                idx == 0
            }
            val atBottomInside = if (isGridCard) {
                val cols = favCols().coerceAtLeast(1)
                idx / cols >= (count - 1).coerceAtLeast(0) / cols
            } else {
                idx >= count - 1
            }
            val atTopOfCol = curCard == colCards.firstOrNull() &&
                (navLevel == NavLevel.CARDS || atTopInside)
            val atBottomOfCol = curCard == colCards.lastOrNull() &&
                (navLevel == NavLevel.CARDS || atBottomInside)
            val target: View = if (navLevel == NavLevel.INSIDE) {
                when (curCard) {
                    BentoCard.RUNNING -> taskRows.getOrNull(innerIdx(curCard)) ?: cardView(curCard)
                    BentoCard.FAVORITES -> favCells.getOrNull(innerIdx(curCard)) ?: cardView(curCard)
                    BentoCard.FREQUENT -> freqCells.getOrNull(innerIdx(curCard)) ?: cardView(curCard)
                    else -> cardView(curCard)
                }
            } else {
                cardView(curCard)
            }
            val rect = android.graphics.Rect(0, 0, target.width, target.height)
            scroller.offsetDescendantRectToMyCoords(target, rect)
            val h = scroller.height
            val contentH = scroller.getChildAt(0)?.height ?: return@post
            if (h <= 0) return@post
            val maxScroll = (contentH - h).coerceAtLeast(0)
            val animRunning = vertScrollAnim?.isRunning == true && vertScrollAnim?.target === scroller
            val refY = if (animRunning) (vertScrollTargetY ?: scroller.scrollY) else scroller.scrollY
            val pad = dp(8)
            val targetY = PmdScroll.lookaheadTarget(
                index = when {
                    atTopOfCol -> 0
                    atBottomOfCol -> 2
                    else -> 1
                },
                count = 3,
                itemStart = rect.top,
                itemSize = rect.height(),
                viewportSize = h,
                currentScroll = refY,
                maxScroll = maxScroll,
                margin = pad,
            )
            if (animRunning && vertScrollTargetY == targetY) return@post
            if (!animRunning && scroller.scrollY == targetY) return@post
            vertScrollAnim?.cancel()
            vertScrollTargetY = targetY
            if (allowMotion()) {
                vertScrollAnim = ObjectAnimator.ofInt(scroller, "scrollY", scroller.scrollY, targetY).apply {
                    duration = 160L
                    interpolator = DecelerateInterpolator()
                    start()
                }
            } else {
                scroller.scrollTo(0, targetY)
            }
        }
    }

    private fun scrollAllAppsTo(idx: Int) {
        if (shown.isEmpty() || appsRows.isEmpty()) return
        appsScroll.post {
            val cols = appsCols.coerceAtLeast(1)
            val targetRow = (idx / cols).coerceIn(0, appsRows.lastIndex)
            val rowView = appsRows.getOrNull(targetRow) ?: return@post
            val h = appsScroll.height
            val contentH = appsScroll.getChildAt(0)?.height ?: return@post
            if (h <= 0) return@post
            val maxScroll = (contentH - h).coerceAtLeast(0)
            val animRunning = appsScrollAnim?.isRunning == true
            val refY = if (animRunning) (appsScrollTargetY ?: appsScroll.scrollY) else appsScroll.scrollY
            val pad = dp(6)
            val targetY = PmdScroll.lookaheadTarget(
                index = targetRow,
                count = appsRows.size,
                itemStart = rowView.top,
                itemSize = rowView.height,
                viewportSize = h,
                currentScroll = refY,
                maxScroll = maxScroll,
                margin = pad,
            )
            if (animRunning && appsScrollTargetY == targetY) return@post
            if (!animRunning && appsScroll.scrollY == targetY) return@post
            appsScrollAnim?.cancel()
            appsScrollTargetY = targetY
            if (allowMotion()) {
                appsScrollAnim = ObjectAnimator.ofInt(appsScroll, "scrollY", appsScroll.scrollY, targetY).apply {
                    duration = 160L
                    interpolator = DecelerateInterpolator()
                    start()
                }
            } else {
                appsScroll.scrollTo(0, targetY)
            }
        }
    }

    private fun updateSelectionVisuals(scrollToActive: Boolean = false) {
        ensureValidSelection()

        val avail = availableCards()
        val insideAny = navLevel == NavLevel.INSIDE
        clockCard.alpha = if (insideAny) 0.48f else 1f
        for (card in BentoCard.entries) {
            val view = cardView(card)
            val header = cardHeader(card)
            val interactive = card in avail
            val isTarget = interactive && card == selectedCard
            view.alpha = if (insideAny && !isTarget) 0.48f else 1f
            when {
                !interactive -> {
                    view.background = passiveCardBg()
                    header.setTextColor(pmd.base04Argb)
                }
                isTarget && navLevel == NavLevel.CARDS -> {
                    view.background = cardBg(bg = pmd.base01Argb, stroke = pmd.base06Argb)
                    header.setTextColor(pmd.base06Argb)
                }
                isTarget && navLevel == NavLevel.INSIDE -> {
                    view.background = cardBg(bg = pmd.base01Argb, stroke = pmd.base05Argb)
                    header.setTextColor(pmd.base07Argb)
                }
                else -> {
                    view.background = cardBg(bg = pmd.base01Argb, stroke = null, hoverOutline = true)
                    header.setTextColor(pmd.base04Argb)
                }
            }
        }

        val mediaInside = navLevel == NavLevel.INSIDE && selectedCard == BentoCard.MEDIA
        val mediaSel = innerIdx(BentoCard.MEDIA)
        mediaTitle.background = itemBg(selected = mediaInside && !mediaOk, restingBg = Color.TRANSPARENT)
        mediaBtns.forEachIndexed { idx, btn ->
            btn.background = itemBg(
                selected = mediaInside && mediaOk && idx == mediaSel,
                restingBg = pmd.base02Argb,
                radiusDp = 40,
            )
            btn.imageTintList = ColorStateList.valueOf(
                if (mediaInside && mediaOk && idx == mediaSel) pmd.base07Argb else pmd.base06Argb,
            )
        }

        updateItemSelection(BentoCard.RUNNING, taskRows)
        updateItemSelection(BentoCard.FAVORITES, favCells)
        updateItemSelection(BentoCard.FREQUENT, freqCells)
        updateItemSelection(BentoCard.ALL_APPS, appsCells, Color.TRANSPARENT)

        if (scrollToActive) {
            scrollColumnIntoView()
            if (selectedCard == BentoCard.ALL_APPS) {
                if (navLevel == NavLevel.INSIDE && shown.isNotEmpty()) {
                    scrollAllAppsTo(innerIdx(BentoCard.ALL_APPS))
                }
            } else {
                scrollCardVerticallyIfNeeded()
            }
        }
        updateFooter()
    }

    private fun updateItemSelection(card: BentoCard, views: List<View>, restingBg: Int = pmd.base02Argb) {
        val selected = if (navLevel == NavLevel.INSIDE && selectedCard == card) innerIdx(card) else -1
        views.forEachIndexed { index, view ->
            val active = index == selected
            if (view.tag == active) return@forEachIndexed
            view.tag = active
            view.background = itemBg(selected = active, restingBg = restingBg)
            ((view as? LinearLayout)?.getChildAt(1) as? TextView)?.apply {
                setTextColor(if (active) pmd.base06Argb else pmd.base05Argb)
                typeface = PmdFonts.fredokaTypeface(this@LauncherActivity, if (active) 600 else 500)
            }
        }
    }

    private fun isMediaActive(): Boolean =
        ::mediaCard.isInitialized && mediaCard.visibility == View.VISIBLE && mediaOk

    private fun currentSelectedApp(): LauncherApp? = when (selectedCard) {
        BentoCard.FAVORITES -> favApps.getOrNull(innerIdx(BentoCard.FAVORITES))
        BentoCard.FREQUENT -> freqApps.getOrNull(innerIdx(BentoCard.FREQUENT))
        BentoCard.ALL_APPS -> shown.getOrNull(innerIdx(BentoCard.ALL_APPS))
        else -> null
    }

    private fun promptItem(
        glyph: PromptGlyph,
        label: String,
        enabled: Boolean = true,
        style: PmdButtonStyle = PmdButtonStyle.STANDARD,
        selected: Boolean = false,
    ): PmdPromptItem = PmdPromptItem(
        glyph = glyph,
        label = label,
        enabled = enabled,
        style = style,
        selected = selected,
        onClick = { onPrompt(glyph) },
    )

    private fun updateFooter() {
        val isEmpty = cardItemCount(selectedCard) == 0
        val canEnterCard = !isEmpty || selectedCard == BentoCard.ALL_APPS

        val focusedNav: List<PmdPromptItem>
        val focusedActions: List<PmdPromptItem>
        when (navLevel) {
            NavLevel.CARDS -> {
                focusedNav = buildList {
                    add(promptItem(PromptGlyph.A, "Enter", enabled = canEnterCard))
                    if (selectedCard == BentoCard.ALL_APPS && hasSearchQuery()) {
                        add(promptItem(PromptGlyph.B, "Clear"))
                    }
                }
                focusedActions = buildList {
                    when (selectedCard) {
                        BentoCard.MEDIA -> add(
                            promptItem(
                                PromptGlyph.X,
                                if (!mediaOk) "Enable" else if (mediaPlaying) "Pause" else "Play",
                                style = if (!mediaOk) PmdButtonStyle.CTA else PmdButtonStyle.STANDARD,
                            ),
                        )
                        BentoCard.RUNNING -> add(promptItem(PromptGlyph.X, "Recents"))
                        else -> Unit
                    }
                    add(promptItem(PromptGlyph.START, "Menu"))
                }
            }
            NavLevel.INSIDE -> {
                val primary = when {
                    selectedCard == BentoCard.MEDIA -> "Trigger"
                    selectedCard == BentoCard.RUNNING && visibleTasks.getOrNull(innerIdx(BentoCard.RUNNING))?.pinned == true -> "Restore"
                    else -> "Open"
                }
                val backLabel = when {
                    imeActive || imeUp -> "Hide KB"
                    selectedCard == BentoCard.ALL_APPS && hasSearchQuery() -> "Clear"
                    else -> "Cards"
                }
                focusedNav = listOf(
                    promptItem(PromptGlyph.A, primary, enabled = !isEmpty, style = PmdButtonStyle.CTA),
                    promptItem(PromptGlyph.B, backLabel),
                )
                focusedActions = if (selectedCard != BentoCard.MEDIA) {
                    buildList {
                        add(promptItem(PromptGlyph.X, "Options", enabled = !isEmpty))
                        if (selectedCard == BentoCard.RUNNING) {
                            val selTask = visibleTasks.getOrNull(innerIdx(BentoCard.RUNNING))
                            val locked = selTask != null && selTask.pkg in Prefs.recentsLockedPackages(applicationContext)
                            add(promptItem(PromptGlyph.L2L3, if (locked) "Unlock" else "Lock", enabled = !isEmpty, selected = locked))
                            val other = if ((selTask?.display ?: display) == AynActions.BOTTOM) "Top" else "Bot"
                            add(promptItem(PromptGlyph.START, "→ $other", enabled = !isEmpty))
                        } else {
                            val selApp = currentSelectedApp()
                            val fav = selApp != null && LauncherStore.isFavorite(this@LauncherActivity, selApp.pkg)
                            add(promptItem(PromptGlyph.L2L3, if (fav) "Unfav" else "Fav", enabled = !isEmpty, selected = fav))
                            val other = if (display == AynActions.BOTTOM) "Top" else "Bot"
                            add(promptItem(PromptGlyph.START, "→ $other", enabled = !isEmpty))
                        }
                        add(promptItem(PromptGlyph.SELECT, "Info", enabled = !isEmpty))
                    }
                } else {
                    emptyList()
                }
            }
        }
        val bShowsHideKb = navLevel == NavLevel.INSIDE && (imeActive || imeUp)
        val globalPrompts = buildList {
            if (isMediaActive()) {
                add(promptItem(PromptGlyph.R2R3, if (mediaPlaying) "Pause" else "Play"))
            }
            add(promptItem(PromptGlyph.L1R1, "Pane"))
            when {
                !imeActive -> add(promptItem(PromptGlyph.Y, "Search"))
                hasSearchQuery() -> add(promptItem(PromptGlyph.Y, "Clear"))
                !bShowsHideKb -> add(promptItem(PromptGlyph.Y, "Hide KB"))
            }
        }
        footerBar.render(
            pmd = pmd,
            focusTitle = selectedCard.title,
            focusedNav = focusedNav,
            focusedActions = focusedActions,
            global = globalPrompts,
        )
    }

    // PMD text field: base00 fill, 2dp base02 rest, 2dp base07 accent focus when IME active.
    private fun updateSearchStyle() {
        val paint = resolvePmdInputArgb(
            pmd, enabled = true, isError = false, editing = imeActive,
            hovered = searchBox.pointerHovered, focused = false, pressed = searchBox.pointerHeld,
        )
        searchBox.background = GradientDrawable().apply {
            setColor(paint.bg)
            cornerRadius = dp(PmdAtomTokens.fieldRadius).toFloat()
            paint.border?.let { setStroke(dp(PmdAtomTokens.stroke), it) }
        }
    }

    private fun applyFilter(force: Boolean = false): Boolean {
        val q = search.text.toString()
        val fav = LauncherStore.favorites(this)
        val favorites = fav.mapNotNull { p -> all.firstOrNull { it.pkg == p } }
        val frequent = LauncherUsage.topFrequent(all, usageScores, exclude = fav.toHashSet(), homes = homePackages)
        val filtered = LauncherApps.filter(all, q, usageScores)
        val cols = favCols()
        var changed = false
        val rebuildBento = force || cols != renderedFavCols
        if (rebuildBento || favorites != favApps) {
            favApps = favorites
            favCells = renderBentoGrid(favGrid, favCard, BentoCard.FAVORITES, favApps, cols)
            changed = true
        }
        if (rebuildBento || frequent != freqApps) {
            freqApps = frequent
            freqCells = renderBentoGrid(freqGrid, freqCard, BentoCard.FREQUENT, freqApps, cols)
            changed = true
        }
        renderedFavCols = cols
        val rebuildGrid = force || q != renderedQuery || appsCols != renderedCols || filtered != shown
        if (rebuildGrid) {
            shown = filtered
            renderedQuery = q
            renderedCols = appsCols
            appsHeader.text = if (q.isBlank()) "ALL APPS (${shown.size})" else "MATCHES (${shown.size})"
            renderAllAppsGrid(q)
            changed = true
        }
        if (changed) updateSelectionVisuals(scrollToActive = false)
        return rebuildGrid
    }

    private fun renderAllAppsGrid(query: String) {
        appsGrid.removeAllViews()
        if (shown.isEmpty()) {
            appsCells = emptyList()
            appsRows = emptyList()
            appsGrid.addView(TextView(uiCtx).apply {
                text = when {
                    !catalogLoaded -> "Loading apps"
                    query.isNotBlank() -> "No apps matching \"$query\""
                    else -> "No apps"
                }
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = PmdFonts.fredokaTypeface(this@LauncherActivity, 500)
                setTextColor(pmd.base04Argb)
                gravity = Gravity.CENTER
                noFocus()
                setPadding(dp(8), dp(20), dp(8), dp(20))
            })
            return
        }
        val cols = appsCols.coerceAtLeast(1)
        val rowsCount = (shown.size + cols - 1) / cols
        val builtCells = ArrayList<View>(shown.size)
        val builtRows = ArrayList<View>(rowsCount)
        for (r in 0 until rowsCount) {
            val row = LinearLayout(uiCtx).apply {
                orientation = LinearLayout.HORIZONTAL
                noFocus()
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (r > 0) topMargin = dp(4)
                }
            }
            for (c in 0 until cols) {
                val idx = r * cols + c
                val a = shown.getOrNull(idx)
                if (a == null) {
                    row.addView(View(uiCtx).apply {
                        noFocus()
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                    })
                    continue
                }
                val match = if (query.isNotBlank()) LauncherApps.matchApp(a.label, a.pkg, query) else null
                val cell = LinearLayout(uiCtx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    noFocus()
                    setPadding(dp(4), dp(6), dp(4), dp(6))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (c > 0) marginStart = dp(4)
                    }
                    addView(ImageView(context).apply {
                        noFocus()
                        setImageDrawable(a.icon.constantState?.newDrawable(resources)?.mutate() ?: a.icon)
                        layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply { bottomMargin = dp(4) }
                    })
                    addView(TextView(context).apply {
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        typeface = PmdFonts.fredokaTypeface(this@LauncherActivity, 500)
                        setTextColor(pmd.base05Argb)
                        text = if (match != null && match.indices.isNotEmpty()) {
                            RecentsSearch.highlightLabel(a.label, match.indices, pmd.base07Argb)
                        } else {
                            a.label
                        }
                        noFocus()
                    })
                    setOnClickListener {
                        selectCardForPointerAction(BentoCard.ALL_APPS, idx, dismissOtherIme = false)
                        launchApp(a)
                    }
                    setOnLongClickListener {
                        selectCardForPointerAction(BentoCard.ALL_APPS, idx)
                        showMenu(a)
                        true
                    }
                }
                builtCells.add(cell)
                row.addView(cell)
            }
            builtRows.add(row)
            appsGrid.addView(row)
        }
        appsCells = builtCells
        appsRows = builtRows
    }

    private fun renderBentoGrid(
        container: LinearLayout,
        card: LinearLayout,
        cardId: BentoCard,
        apps: List<LauncherApp>,
        cols: Int,
    ): List<View> {
        container.removeAllViews()
        if (apps.isEmpty()) {
            card.visibility = View.GONE
            return emptyList()
        }
        card.visibility = View.VISIBLE
        val cells = ArrayList<View>(apps.size)
        val rows = (apps.size + cols - 1) / cols
        for (r in 0 until rows) {
            val row = LinearLayout(uiCtx).apply {
                orientation = LinearLayout.HORIZONTAL
                noFocus()
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (r > 0) topMargin = dp(4)
                }
            }
            for (c in 0 until cols) {
                val idx = r * cols + c
                val a = apps.getOrNull(idx)
                if (a == null) {
                    row.addView(View(uiCtx).apply {
                        noFocus()
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                    })
                    continue
                }
                val cell = LinearLayout(uiCtx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    noFocus()
                    setPadding(dp(4), dp(7), dp(4), dp(7))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (c > 0) marginStart = dp(4)
                    }
                    addView(ImageView(context).apply {
                        noFocus()
                        setImageDrawable(a.icon.constantState?.newDrawable(resources)?.mutate() ?: a.icon)
                        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { bottomMargin = dp(4) }
                    })
                    addView(TextView(context).apply {
                        text = a.label
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                        typeface = PmdFonts.fredokaTypeface(this@LauncherActivity, 500)
                        gravity = Gravity.CENTER
                        setTextColor(pmd.base05Argb)
                        noFocus()
                    })
                    setOnClickListener {
                        selectCardForPointerAction(cardId, idx, dismissOtherIme = false)
                        launchApp(a)
                    }
                    setOnLongClickListener {
                        selectCardForPointerAction(cardId, idx)
                        showMenu(a)
                        true
                    }
                }
                cells.add(cell)
                row.addView(cell)
            }
            container.addView(row)
        }
        return cells
    }

    private fun renderTasks(tasks: List<RecentsTask>, force: Boolean = false) {
        val next = tasks.sortedWith(
            compareByDescending<RecentsTask> { it.display == display }
                .thenByDescending { it.visible },
        ).take(6)
        if (!force && next == visibleTasks && tasksList.childCount != 0) return
        tasksList.removeAllViews()
        val prevTasks = visibleTasks
        val prevIdx = innerIdx(BentoCard.RUNNING)
        visibleTasks = next
        setInnerIdx(
            BentoCard.RUNNING,
            LauncherNav.remapSelectionIndex(prevTasks, prevIdx, visibleTasks) { it.rootId },
        )
        if (visibleTasks.isEmpty()) {
            taskRows = emptyList()
            tasksList.addView(TextView(uiCtx).apply {
                text = "No running apps"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = PmdFonts.fredokaTypeface(this@LauncherActivity, 500)
                setTextColor(pmd.base04Argb)
                noFocus()
                setPadding(dp(4), dp(6), dp(4), dp(6))
            })
            updateSelectionVisuals(scrollToActive = false)
            return
        }
        val rows = ArrayList<View>(visibleTasks.size)
        visibleTasks.forEachIndexed { idx, task ->
            val row = LinearLayout(uiCtx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                noFocus()
                setPadding(dp(8), dp(6), dp(8), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (idx > 0) topMargin = dp(6)
                }
                addView(ImageView(context).apply {
                    noFocus()
                    if (task.icon != null) setImageDrawable(task.icon.constantState?.newDrawable(resources)?.mutate() ?: task.icon)
                    else setImageResource(android.R.drawable.sym_def_app_icon)
                    layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(8) }
                })
                addView(TextView(context).apply {
                    text = task.label
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = PmdFonts.fredokaTypeface(this@LauncherActivity, 500)
                    setTextColor(pmd.base05Argb)
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(TextView(context).apply {
                    val screenTag = if (task.display == AynActions.BOTTOM) "BOT" else "TOP"
                    text = if (task.pinned) "PIP $screenTag" else screenTag
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    typeface = PmdFonts.firaCodeTypeface(this@LauncherActivity, 600)
                    setTextColor(if (task.visible || task.pinned) pmd.base00Argb else pmd.base05Argb)
                    noFocus()
                    setPadding(dp(7), dp(2), dp(7), dp(2))
                    background = GradientDrawable().apply {
                        setColor(if (task.visible || task.pinned) pmd.base06Argb else pmd.base01Argb)
                        cornerRadius = dp(40).toFloat()
                    }
                })
                setOnClickListener {
                    selectCardForPointerAction(BentoCard.RUNNING, idx)
                    Bg.post { RecentsTasks.open(applicationContext, task) }
                }
                setOnLongClickListener {
                    selectCardForPointerAction(BentoCard.RUNNING, idx)
                    showTaskMenu(task)
                    true
                }
            }
            rows.add(row)
            tasksList.addView(row)
        }
        taskRows = rows
        updateSelectionVisuals(scrollToActive = false)
    }

    private data class PmdMenuItem(
        val label: String,
        val danger: Boolean = false,
        val action: () -> Unit,
    )

    private class PmdMenuOptionView(
        context: Context,
        private val palette: PmdPalette,
        private val style: PmdButtonStyle,
    ) : TextView(context) {
        private var paint: PmdButtonArgb? = null
        private var controllerFocused = false

        fun updateControllerFocus(focused: Boolean) {
            controllerFocused = focused
            updatePaint()
        }

        override fun drawableStateChanged() {
            super.drawableStateChanged()
            // TextView can dispatch drawable-state changes before subclass initialization.
            if (paint != null) updatePaint()
        }

        private fun updatePaint() {
            val next = resolvePmdButtonArgb(palette, style, isEnabled, false, isHovered, controllerFocused, isPressed)
            val previous = paint
            if (next == previous) return
            paint = next
            if (next.fg != previous?.fg) setTextColor(next.fg)
            if (next.weight != previous?.weight) typeface = PmdFonts.fredokaTypeface(context, next.weight)
            if (next.bg != previous?.bg || next.border != previous?.border) {
                background = PmdPrompts.solidRect(
                    next.bg,
                    PmdPrompts.radiiAll(PmdPrompts.dp(context, PmdAtomTokens.menuOptionRadius).toFloat()),
                    if (next.border != null) PmdPrompts.dp(context, PmdAtomTokens.stroke) else 0,
                    next.border ?: 0,
                )
            }
        }
    }

    private fun showPmdMenu(title: String, items: List<PmdMenuItem>) {
        if (items.isEmpty()) return
        stopKeyRepeat()
        stopStickRepeat()
        stopRightStickScroll()
        stickDir = null
        l2DigitalDown = false
        l2AnalogDown = false
        r2DigitalDown = false
        r2AnalogDown = false
        activeMenuDialog?.dismiss()

        val palette = pmd
        var selectedIdx = 0
        var menuStickY = 0
        var menuStickRepeat: Runnable? = null
        val rowViews = ArrayList<PmdMenuOptionView>(items.size)

        fun stopMenuStickRepeat() {
            menuStickRepeat?.let { mediaHandler.removeCallbacks(it) }
            menuStickRepeat = null
        }

        val dialog = Dialog(this).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setCancelable(true)
            setCanceledOnTouchOutside(true)
        }

        val maxListHeight = (uiCtx.resources.displayMetrics.heightPixels * 0.56f).toInt().coerceAtLeast(dp(180))
        val rowsScroll = object : ScrollView(uiCtx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cappedHeightSpec = when (View.MeasureSpec.getMode(heightMeasureSpec)) {
                    View.MeasureSpec.EXACTLY -> heightMeasureSpec
                    View.MeasureSpec.AT_MOST -> View.MeasureSpec.makeMeasureSpec(
                        minOf(View.MeasureSpec.getSize(heightMeasureSpec), maxListHeight), View.MeasureSpec.AT_MOST,
                    )
                    else -> View.MeasureSpec.makeMeasureSpec(maxListHeight, View.MeasureSpec.AT_MOST)
                }
                super.onMeasure(widthMeasureSpec, cappedHeightSpec)
            }
        }.apply {
            noFocus()
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        fun updateRowStyles() {
            rowViews.forEachIndexed { idx, view -> view.updateControllerFocus(idx == selectedIdx) }
            val selView = rowViews.getOrNull(selectedIdx)
            if (selView != null && rowsScroll.height > 0) {
                val top = selView.top
                val bot = selView.bottom
                val cur = rowsScroll.scrollY
                val h = rowsScroll.height
                if (top < cur) rowsScroll.smoothScrollTo(0, top)
                else if (bot > cur + h) rowsScroll.smoothScrollTo(0, bot - h)
            }
        }

        fun step(delta: Int, wrap: Boolean) {
            val next = if (wrap) {
                (selectedIdx + delta).mod(items.size)
            } else {
                (selectedIdx + delta).coerceIn(0, items.lastIndex)
            }
            if (next != selectedIdx) {
                selectedIdx = next
                updateRowStyles()
            }
        }

        fun startMenuStickRepeat(dir: Int) {
            stopMenuStickRepeat()
            val r = object : Runnable {
                override fun run() {
                    if (menuStickY != dir || !dialog.isShowing) return stopMenuStickRepeat()
                    step(dir, wrap = false)
                    mediaHandler.postDelayed(this, REPEAT_MS)
                }
            }
            menuStickRepeat = r
            mediaHandler.postDelayed(r, REPEAT_DELAY_MS)
        }

        fun commit(idx: Int) {
            val item = items.getOrNull(idx) ?: return
            stopMenuStickRepeat()
            dialog.dismiss()
            item.action()
        }

        val scrimColor = Color.argb(
            224,
            Color.red(palette.base00Argb),
            Color.green(palette.base00Argb),
            Color.blue(palette.base00Argb),
        )
        val dm = uiCtx.resources.displayMetrics
        val cardWidth = kotlin.math.min((dm.widthPixels * 0.86f).toInt(), dp(360))

        val scrim = object : FrameLayout(uiCtx) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                val code = event.keyCode
                if (event.action == KeyEvent.ACTION_DOWN) {
                    val wrap = event.repeatCount == 0
                    when (code) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            step(-1, wrap)
                            return true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            step(1, wrap)
                            return true
                        }
                        KeyEvent.KEYCODE_BUTTON_A,
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER,
                        -> {
                            if (event.repeatCount == 0) commit(selectedIdx)
                            return true
                        }
                        KeyEvent.KEYCODE_BUTTON_B,
                        KeyEvent.KEYCODE_BACK,
                        KeyEvent.KEYCODE_ESCAPE,
                        KeyEvent.KEYCODE_BUTTON_X,
                        KeyEvent.KEYCODE_BUTTON_START,
                        -> {
                            if (event.repeatCount == 0) dialog.dismiss()
                            return true
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.KEYCODE_DPAD_RIGHT,
                        KeyEvent.KEYCODE_BUTTON_L1,
                        KeyEvent.KEYCODE_BUTTON_R1,
                        KeyEvent.KEYCODE_BUTTON_L2,
                        KeyEvent.KEYCODE_BUTTON_R2,
                        KeyEvent.KEYCODE_BUTTON_THUMBL,
                        KeyEvent.KEYCODE_BUTTON_THUMBR,
                        KeyEvent.KEYCODE_BUTTON_Y,
                        KeyEvent.KEYCODE_SEARCH,
                        KeyEvent.KEYCODE_BUTTON_SELECT,
                        -> return true
                    }
                } else if (event.action == KeyEvent.ACTION_UP) {
                    when (code) {
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
                        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE,
                        KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_START,
                        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
                        KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2,
                        KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR,
                        KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_SEARCH,
                        KeyEvent.KEYCODE_BUTTON_SELECT,
                        -> return true
                    }
                }
                return super.dispatchKeyEvent(event)
            }

            override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
                val fromPad = (event.source and InputDevice.SOURCE_CLASS_JOYSTICK) != 0 ||
                    (event.source and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD
                if (fromPad && event.action == MotionEvent.ACTION_MOVE) {
                    val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
                    val stickY = event.getAxisValue(MotionEvent.AXIS_Y)
                    val dir = when {
                        hatY < -0.5f -> -1
                        hatY > 0.5f -> 1
                        stickY < (if (menuStickY != 0) -0.3f else -0.55f) -> -1
                        stickY > (if (menuStickY != 0) 0.3f else 0.55f) -> 1
                        else -> 0
                    }
                    if (dir != menuStickY) {
                        stopMenuStickRepeat()
                        menuStickY = dir
                        if (dir != 0) {
                            step(dir, wrap = true)
                            startMenuStickRepeat(dir)
                        }
                    }
                    return true
                }
                return super.dispatchGenericMotionEvent(event)
            }
        }.apply {
            setBackgroundColor(scrimColor)
            isFocusable = true
            isFocusableInTouchMode = true
            setOnClickListener { dialog.dismiss() }
        }

        val card = LinearLayout(uiCtx).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            noFocus()
            background = GradientDrawable().apply {
                setColor(palette.base01Argb)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(2), palette.base06Argb)
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = FrameLayout.LayoutParams(
                cardWidth,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            )
        }

        card.addView(TextView(uiCtx).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = PmdFonts.fredokaTypeface(this@LauncherActivity, 600)
            setTextColor(palette.base06Argb)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            noFocus()
            setPadding(dp(4), dp(2), dp(4), dp(8))
        })

        card.addView(
            PmdPrompts.buildSeparator(uiCtx, palette, vertical = false, thicknessDp = 2).apply {
                (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(8)
            },
        )

        val rowsContainer = LinearLayout(uiCtx).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
        }
        items.forEachIndexed { idx, item ->
            val style = if (item.danger) PmdButtonStyle.DANGER else PmdButtonStyle.STANDARD
            val row = PmdMenuOptionView(uiCtx, palette, style).apply {
                text = item.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, PmdAtomTokens.actionFontSize.toFloat())
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(44)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                noFocus()
                val inline = dp(PmdAtomTokens.menuOptionInline)
                val block = dp(PmdAtomTokens.menuOptionBlock)
                setPadding(inline, block, inline, block)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (idx > 0) topMargin = dp(PmdAtomTokens.spacingCompact)
                }
                setOnClickListener { commit(idx) }
            }
            rowViews.add(row)
            rowsContainer.addView(row)
        }
        rowsScroll.addView(rowsContainer)
        rowsScroll.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        card.addView(rowsScroll)

        card.addView(
            PmdPrompts.buildSeparator(uiCtx, palette, vertical = false, thicknessDp = 2).apply {
                (layoutParams as LinearLayout.LayoutParams).topMargin = dp(10)
            },
        )

        val footer = PromptRowBar(uiCtx, dp(4)).apply {
            setRowGravity(Gravity.CENTER)
            setPadding(dp(2), dp(10), dp(2), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            addPrompt(PmdPromptItem(PromptGlyph.DPAD, "Pick"), palette)
            addPrompt(
                PmdPromptItem(
                    glyph = PromptGlyph.B,
                    label = "Back",
                    onClick = { dialog.dismiss() },
                ),
                palette,
                startGapPx = dp(10),
            )
            addPrompt(
                PmdPromptItem(
                    glyph = PromptGlyph.A,
                    label = "Select",
                    style = PmdButtonStyle.CTA,
                    onClick = { commit(selectedIdx) },
                ),
                palette,
            )
        }
        card.addView(footer)

        scrim.addView(card)
        updateRowStyles()

        dialog.setContentView(scrim)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            setDimAmount(0f)
        }
        dialog.setOnDismissListener {
            stopMenuStickRepeat()
            if (activeMenuDialog === dialog) {
                activeMenuDialog = null
                menuShowing = false
            }
        }
        activeMenuDialog = dialog
        menuShowing = true
        dialog.show()
        scrim.requestFocus()
    }

    private fun showTaskMenu(task: RecentsTask) {
        val other = if (task.display == AynActions.BOTTOM) "Top" else "Bottom"
        showPmdMenu(
            title = task.label,
            items = listOf(
                PmdMenuItem(if (task.pinned) "Restore ${task.label}" else "Switch to ${task.label}") {
                    Bg.post { RecentsTasks.open(applicationContext, task) }
                },
                PmdMenuItem("Move to $other") {
                    Bg.post {
                        if (RecentsTasks.move(applicationContext, task) != null) {
                            val updated = RecentsTasks.query(applicationContext)
                            refreshTasksIfLive(updated)
                        }
                    }
                },
                PmdMenuItem("App info") {
                    LauncherActions.appInfo(this, task.pkg)
                },
                PmdMenuItem("Close", danger = true) {
                    val lockedDisp = AynActions.lockedDisplay()
                    val lockedPkgs = dev.popcat19.thorutil.Prefs.recentsLockedPackages(applicationContext)
                    val canClose = (lockedDisp == null || task.display != lockedDisp) && task.pkg !in lockedPkgs
                    if (canClose) {
                        // Optimistic removal so the row disappears immediately even before stack teardown settles.
                        renderTasks(visibleTasks.filterNot { it.rootId == task.rootId })
                    }
                    Bg.post {
                        RecentsTasks.close(applicationContext, task)
                        val updated = RecentsTasks.query(applicationContext)
                        refreshTasksIfLive(updated)
                    }
                },
            ),
        )
    }

    private fun launchApp(a: LauncherApp, targetDisplay: Int = display) {
        if (imeActive || imeUp) dismissIme()
        LauncherApps.launch(a, targetDisplay, applicationContext, dismissOtherIme = display == AynActions.BOTTOM)
    }

    private fun openThorUtilSettings() {
        if (imeActive || imeUp) dismissIme()
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val opts = ActivityOptions.makeBasic().setLaunchDisplayId(display).toBundle()
        runCatching { startActivity(intent, opts) }
            .onFailure { runCatching { startActivity(intent) } }
    }

    private fun toggleGlobalMediaPlayPause() {
        if (!mediaOk) {
            LauncherMedia.openListenerSettings(this)
            return
        }
        if (mediaCard.visibility != View.VISIBLE) return
        mediaAct(toggle = true) { LauncherMedia.playPause(it) }
        updateFooter()
    }

    private fun showHomeMenu() {
        val items = ArrayList<PmdMenuItem>()
        items.add(PmdMenuItem("Open ThorUtil Settings") { openThorUtilSettings() })
        items.add(PmdMenuItem("Refresh apps & tasks") { refreshAppsAndTasks() })
        items.add(PmdMenuItem("Open Recents overlay") { assembly.recents.open(this) })
        if (!mediaOk) {
            items.add(PmdMenuItem("Enable media access") { LauncherMedia.openListenerSettings(this) })
        } else if (mediaCard.visibility == View.VISIBLE) {
            items.add(PmdMenuItem(if (mediaPlaying) "Pause media" else "Play media") { toggleGlobalMediaPlayPause() })
        }
        showPmdMenu(title = "Home", items = items)
    }

    private fun triggerQuickFavOrLock() {
        if (navLevel != NavLevel.INSIDE) return
        when (selectedCard) {
            BentoCard.RUNNING -> {
                val task = visibleTasks.getOrNull(innerIdx(BentoCard.RUNNING)) ?: return
                Prefs.toggleRecentsLockedPackage(applicationContext, task.pkg)
                updateFooter()
            }
            BentoCard.FAVORITES, BentoCard.FREQUENT, BentoCard.ALL_APPS -> {
                val app = currentSelectedApp() ?: return
                LauncherActions.toggleFavorite(this, app.pkg)
                applyFilter()
            }
            BentoCard.MEDIA -> Unit
        }
    }

    private fun triggerQuickOtherScreen() {
        if (navLevel != NavLevel.INSIDE) return
        when (selectedCard) {
            BentoCard.RUNNING -> {
                val task = visibleTasks.getOrNull(innerIdx(BentoCard.RUNNING)) ?: return
                Bg.post {
                    if (RecentsTasks.move(applicationContext, task) != null) {
                        val updated = RecentsTasks.query(applicationContext)
                        refreshTasksIfLive(updated)
                    }
                }
            }
            BentoCard.FAVORITES, BentoCard.FREQUENT, BentoCard.ALL_APPS -> {
                val app = currentSelectedApp() ?: return
                val otherDisplay = if (display == AynActions.BOTTOM) AynActions.TOP else AynActions.BOTTOM
                launchApp(app, otherDisplay)
            }
            BentoCard.MEDIA -> Unit
        }
    }

    private fun triggerQuickAppInfo() {
        if (navLevel != NavLevel.INSIDE) return
        val pkg = when (selectedCard) {
            BentoCard.RUNNING -> visibleTasks.getOrNull(innerIdx(BentoCard.RUNNING))?.pkg
            BentoCard.FAVORITES, BentoCard.FREQUENT, BentoCard.ALL_APPS -> currentSelectedApp()?.pkg
            BentoCard.MEDIA -> null
        } ?: return
        if (imeActive || imeUp) dismissIme()
        LauncherActions.appInfo(this, pkg)
    }

    private fun triggerCardQuickX() {
        when (selectedCard) {
            BentoCard.MEDIA -> {
                if (!mediaOk) LauncherMedia.openListenerSettings(this)
                else toggleGlobalMediaPlayPause()
            }
            BentoCard.RUNNING -> assembly.recents.open(this)
            else -> Unit
        }
    }

    private fun fireL2() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - l2LastFireAt < TRIGGER_DEBOUNCE_MS) return
        l2LastFireAt = now
        userInteractedSinceResume = true
        triggerQuickFavOrLock()
    }

    private fun fireR2() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - r2LastFireAt < TRIGGER_DEBOUNCE_MS) return
        r2LastFireAt = now
        userInteractedSinceResume = true
        if (isMediaActive()) toggleGlobalMediaPlayPause()
    }

    private fun mediaRefresh() {
        mediaExec.execute {
            val ok = LauncherMedia.listenerEnabled(applicationContext)
            val info = if (ok) LauncherMedia.info(applicationContext) else null
            runOnUiThread { renderMedia(ok, info) }
        }
    }

    private fun mediaAct(toggle: Boolean = false, action: (android.content.Context) -> Unit) {
        val cmd: (android.content.Context) -> Unit = if (toggle) {
            mediaPlaying = !mediaPlaying
            mediaHoldUntil = android.os.SystemClock.uptimeMillis() + 2000
            mediaBtns[1].setImageResource(if (mediaPlaying) R.drawable.ic_media_pause else R.drawable.ic_media_play)
            val play = mediaPlaying
            { LauncherMedia.setPlaying(it, play) }
        } else {
            action
        }
        mediaExec.execute {
            cmd(applicationContext)
            mediaHandler.postDelayed({ mediaRefresh() }, 2100)
        }
    }

    private fun mediaBtn(idx: Int, icon: Int, toggle: Boolean = false, action: (android.content.Context) -> Unit) =
        ImageView(uiCtx).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(pmd.base06Argb)
            noFocus()
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(34)).apply { marginEnd = dp(6) }
            setOnClickListener {
                selectCardForPointerAction(BentoCard.MEDIA, idx)
                mediaAct(toggle, action)
            }
        }

    private fun renderMedia(ok: Boolean, info: MediaInfo?) {
        val wasVisible = mediaCard.visibility == View.VISIBLE
        val wasOk = mediaOk
        val wasPlaying = mediaPlaying
        mediaOk = ok
        if (!ok) {
            mediaCard.visibility = View.VISIBLE
            mediaTitle.text = "Enable media access"
            for (b in mediaBtns) b.visibility = View.GONE
            if (!wasVisible || wasOk != ok) updateSelectionVisuals(scrollToActive = false)
            return
        }
        if (info == null) {
            mediaCard.visibility = View.GONE
            if (wasVisible || wasOk != ok) updateSelectionVisuals(scrollToActive = false)
            return
        }
        mediaCard.visibility = View.VISIBLE
        mediaTitle.text = if (info.artist.isBlank()) info.title else "${info.title} \u00B7 ${info.artist}"
        for (b in mediaBtns) b.visibility = View.VISIBLE
        if (android.os.SystemClock.uptimeMillis() >= mediaHoldUntil) {
            mediaPlaying = info.playing
            mediaBtns[1].setImageResource(if (info.playing) R.drawable.ic_media_pause else R.drawable.ic_media_play)
        }
        if (!wasOk && ok) {
            setInnerIdx(BentoCard.MEDIA, 1)
        }
        if (!wasVisible || wasOk != ok) {
            updateSelectionVisuals(scrollToActive = false)
        } else if (wasPlaying != mediaPlaying) {
            updateFooter()
        }
    }

    private fun ime() = getSystemService(InputMethodManager::class.java)

    private fun enterSearchWithIme() {
        selectedCard = BentoCard.ALL_APPS
        navLevel = NavLevel.INSIDE
        showIme()
        updateSelectionVisuals(scrollToActive = true)
    }

    private fun showIme() {
        imeActive = true
        imeWasVisible = false
        imeOpenedAt = android.os.SystemClock.uptimeMillis()
        val seq = ++imeShowSeq
        search.isFocusable = true
        search.isFocusableInTouchMode = true
        val focused = search.requestFocus()
        search.setSelection(search.text.length)
        updateSearchStyle()
        updateFooter()
        val pinMode = PinMode.current(applicationContext)
        DiagLog.log(
            "home",
            DiagDomain.IME,
            "show_ime_start",
            mapOf("disp" to display, "seq" to seq, "focused" to focused, "pin" to pinMode.label),
        )

        fun showNow(pass: String) {
            if (!imeActive || imeShowSeq != seq) return
            if (!search.hasFocus()) search.requestFocus()
            ime().restartInput(search)
            // Explicit flag 0 (not SHOW_IMPLICIT) ensures soft IME appears even with gamepad/hard-keyboard present.
            val shown = ime().showSoftInput(search, 0)
            search.windowInsetsController?.show(android.view.WindowInsets.Type.ime())
            DiagLog.log(
                "home",
                DiagDomain.IME,
                "show_ime_call",
                mapOf("disp" to display, "seq" to seq, "pass" to pass, "immOk" to shown, "hasFocus" to search.hasFocus()),
            )
        }

        search.post { showNow("initial") }
        // Rebind Odin's cached mImeInputTargetForSecond so pinned-screen IME never routes to a stale background window.
        val app = applicationContext
        if (pinMode != PinMode.OFF) {
            Bg.post {
                val rebound = PinMode.rebindIme(app)
                DiagLog.log("home", DiagDomain.IME, "rebind_ime", mapOf("disp" to display, "seq" to seq, "ok" to rebound))
                mediaHandler.postDelayed({ showNow("rebind") }, 80L)
            }
        }
    }

    private fun dismissIme() {
        val wasActive = imeActive
        val wasUp = imeUp
        imeActive = false
        imeWasVisible = false
        imeShowSeq++
        val immOk = ime().hideSoftInputFromWindow(search.windowToken, 0)
        search.windowInsetsController?.hide(android.view.WindowInsets.Type.ime())
        search.clearFocus()
        search.noFocus()
        rootView.requestFocus()
        updateSearchStyle()
        updateFooter()
        DiagLog.log(
            "home",
            DiagDomain.IME,
            "dismiss_ime",
            mapOf("disp" to display, "wasActive" to wasActive, "wasUp" to wasUp, "immOk" to immOk),
        )
    }

    private fun triggerCurrentItem() {
        when (selectedCard) {
            BentoCard.MEDIA -> {
                if (!mediaOk) {
                    LauncherMedia.openListenerSettings(this)
                } else {
                    mediaBtns.getOrNull(innerIdx(BentoCard.MEDIA))?.performClick()
                }
            }
            BentoCard.RUNNING -> {
                visibleTasks.getOrNull(innerIdx(BentoCard.RUNNING))?.let { task ->
                    Bg.post { RecentsTasks.open(applicationContext, task) }
                }
            }
            BentoCard.FAVORITES -> favApps.getOrNull(innerIdx(BentoCard.FAVORITES))?.let { launchApp(it) }
            BentoCard.FREQUENT -> freqApps.getOrNull(innerIdx(BentoCard.FREQUENT))?.let { launchApp(it) }
            BentoCard.ALL_APPS -> shown.getOrNull(innerIdx(BentoCard.ALL_APPS))?.let { launchApp(it) }
        }
    }

    private fun triggerCurrentOptions() {
        when (selectedCard) {
            BentoCard.RUNNING -> visibleTasks.getOrNull(innerIdx(BentoCard.RUNNING))?.let { showTaskMenu(it) }
            BentoCard.FAVORITES -> favApps.getOrNull(innerIdx(BentoCard.FAVORITES))?.let { showMenu(it) }
            BentoCard.FREQUENT -> freqApps.getOrNull(innerIdx(BentoCard.FREQUENT))?.let { showMenu(it) }
            BentoCard.ALL_APPS -> shown.getOrNull(innerIdx(BentoCard.ALL_APPS))?.let { showMenu(it) }
            BentoCard.MEDIA -> Unit
        }
    }

    private fun handleBack() {
        when {
            activeMenuDialog?.isShowing == true -> {
                activeMenuDialog?.dismiss()
                activeMenuDialog = null
                menuShowing = false
            }
            imeActive || imeUp -> dismissIme()
            selectedCard == BentoCard.ALL_APPS && search.text.isNotEmpty() -> search.text.clear()
            navLevel == NavLevel.INSIDE -> {
                navLevel = NavLevel.CARDS
                updateSelectionVisuals(scrollToActive = true)
            }
        }
    }

    private fun onPrompt(glyph: PromptGlyph) {
        userInteractedSinceResume = true
        when (glyph) {
            PromptGlyph.A -> {
                if (navLevel == NavLevel.CARDS) {
                    if (cardItemCount(selectedCard) > 0 || selectedCard == BentoCard.ALL_APPS) {
                        navLevel = NavLevel.INSIDE
                        updateSelectionVisuals(scrollToActive = true)
                    }
                } else {
                    triggerCurrentItem()
                }
            }
            PromptGlyph.B -> handleBack()
            PromptGlyph.X -> {
                if (navLevel == NavLevel.CARDS) triggerCardQuickX()
                else triggerCurrentOptions()
            }
            PromptGlyph.Y -> {
                if (imeActive) {
                    if (hasSearchQuery()) {
                        search.text.clear()
                    }
                    dismissIme()
                } else {
                    enterSearchWithIme()
                }
            }
            PromptGlyph.L1R1 -> {
                if (imeActive || imeUp) dismissIme()
                selectedCard = LauncherNav.stepPane(selectedCard, 1, availableCards())
                navLevel = NavLevel.CARDS
                updateSelectionVisuals(scrollToActive = true)
            }
            PromptGlyph.L2L3 -> triggerQuickFavOrLock()
            PromptGlyph.R2R3 -> if (isMediaActive()) toggleGlobalMediaPlayPause()
            PromptGlyph.START -> {
                if (navLevel == NavLevel.CARDS) showHomeMenu()
                else triggerQuickOtherScreen()
            }
            PromptGlyph.SELECT -> {
                if (LauncherNav.selectAction(navLevel) == HomeSelectAction.APP_INFO) {
                    triggerQuickAppInfo()
                }
            }
            PromptGlyph.DPAD, PromptGlyph.VOL -> Unit
        }
    }

    private fun showMenu(a: LauncherApp) {
        val fav = LauncherStore.isFavorite(this, a.pkg)
        val other = if (display == AynActions.BOTTOM) "Top" else "Bottom"
        val otherDisplay = if (display == AynActions.BOTTOM) AynActions.TOP else AynActions.BOTTOM
        val items = ArrayList<PmdMenuItem>()
        items.add(PmdMenuItem("Launch on $other") {
            launchApp(a, otherDisplay)
        })
        items.add(PmdMenuItem(if (fav) "Unfavorite" else "Favorite") {
            LauncherActions.toggleFavorite(this, a.pkg)
            applyFilter()
        })
        if (fav) {
            val favIdx = favApps.indexOfFirst { it.pkg == a.pkg }
            if (favIdx > 0) {
                items.add(PmdMenuItem("Move earlier") {
                    LauncherStore.moveFavorite(this, a.pkg, -1)
                    applyFilter()
                    val i = favApps.indexOfFirst { it.pkg == a.pkg }
                    if (i >= 0) {
                        setInnerIdx(BentoCard.FAVORITES, i)
                        updateSelectionVisuals(scrollToActive = true)
                    }
                })
            }
            if (favIdx in 0 until favApps.lastIndex) {
                items.add(PmdMenuItem("Move later") {
                    LauncherStore.moveFavorite(this, a.pkg, 1)
                    applyFilter()
                    val i = favApps.indexOfFirst { it.pkg == a.pkg }
                    if (i >= 0) {
                        setInnerIdx(BentoCard.FAVORITES, i)
                        updateSelectionVisuals(scrollToActive = true)
                    }
                })
            }
        }
        items.add(PmdMenuItem("App info") {
            LauncherActions.appInfo(this, a.pkg)
        })
        items.add(PmdMenuItem("Uninstall", danger = true) {
            LauncherActions.uninstall(
                act = this,
                pkg = a.pkg,
                onPrivilegedFallback = { confirmUninstall ->
                    showPmdMenu(
                        title = "Uninstall ${a.label}?",
                        items = listOf(
                            PmdMenuItem("Cancel") {},
                            PmdMenuItem("Uninstall", danger = true) { confirmUninstall() },
                        ),
                    )
                },
                onPrivilegedDone = { refreshAppsAndTasks() },
            )
        })
        showPmdMenu(title = a.label, items = items)
    }

    private fun stepInside(dir: NavDir, wrap: Boolean = true) {
        val cur = innerIdx(selectedCard)
        val next = when (selectedCard) {
            BentoCard.MEDIA -> when (dir) {
                NavDir.LEFT -> LauncherNav.stepLinear(cur, cardItemCount(BentoCard.MEDIA), -1, wrap = wrap)
                NavDir.RIGHT -> LauncherNav.stepLinear(cur, cardItemCount(BentoCard.MEDIA), 1, wrap = wrap)
                NavDir.UP, NavDir.DOWN -> cur
            }
            BentoCard.RUNNING -> when (dir) {
                NavDir.UP -> LauncherNav.stepLinear(cur, visibleTasks.size, -1, wrap = wrap)
                NavDir.DOWN -> LauncherNav.stepLinear(cur, visibleTasks.size, 1, wrap = wrap)
                NavDir.LEFT, NavDir.RIGHT -> cur
            }
            BentoCard.FAVORITES -> LauncherNav.stepGrid(cur, favApps.size, favCols(), dir, wrap = wrap)
            BentoCard.FREQUENT -> LauncherNav.stepGrid(cur, freqApps.size, favCols(), dir, wrap = wrap)
            BentoCard.ALL_APPS -> LauncherNav.stepGrid(cur, shown.size, appsCols.coerceAtLeast(1), dir, wrap = wrap)
        }
        if (next != cur) {
            setInnerIdx(selectedCard, next)
            updateSelectionVisuals(scrollToActive = true)
        }
    }

    private fun stepImeMatch(delta: Int, wrap: Boolean) {
        if (shown.isEmpty()) return
        val cur = innerIdx(BentoCard.ALL_APPS)
        val next = LauncherNav.stepLinear(cur, shown.size, delta, wrap = wrap)
        if (next != cur) {
            setInnerIdx(BentoCard.ALL_APPS, next)
            updateSelectionVisuals(scrollToActive = true)
        }
    }

    private fun performDirNav(dir: NavDir, wrap: Boolean) {
        userInteractedSinceResume = true
        if (imeActive) {
            when (dir) {
                NavDir.UP -> stepImeMatch(-1, wrap = wrap)
                NavDir.DOWN -> stepImeMatch(1, wrap = wrap)
                else -> Unit
            }
        } else if (navLevel == NavLevel.CARDS) {
            val next = LauncherNav.stepCard(selectedCard, dir, availableCards(), wrap = wrap)
            if (next != selectedCard) {
                selectedCard = next
                updateSelectionVisuals(scrollToActive = true)
            }
        } else {
            stepInside(dir, wrap = wrap)
        }
    }

    private fun startKeyRepeat(code: Int, dir: NavDir) {
        stopKeyRepeat()
        keyRepeatCode = code
        val r = object : Runnable {
            override fun run() {
                if (keyRepeatCode != code) return stopKeyRepeat()
                performDirNav(dir, wrap = false)
                mediaHandler.postDelayed(this, REPEAT_MS)
            }
        }
        keyRepeatTask = r
        mediaHandler.postDelayed(r, REPEAT_DELAY_MS)
    }

    private fun stopKeyRepeat() {
        keyRepeatTask?.let { mediaHandler.removeCallbacks(it) }
        keyRepeatTask = null
        keyRepeatCode = 0
    }

    private fun startStickRepeat(dir: NavDir) {
        stopStickRepeat()
        val r = object : Runnable {
            override fun run() {
                if (stickDir != dir) return stopStickRepeat()
                performDirNav(dir, wrap = false)
                mediaHandler.postDelayed(this, REPEAT_MS)
            }
        }
        stickRepeatTask = r
        mediaHandler.postDelayed(r, REPEAT_DELAY_MS)
    }

    private fun stopStickRepeat() {
        stickRepeatTask?.let { mediaHandler.removeCallbacks(it) }
        stickRepeatTask = null
    }

    private fun updateRightStickScroll(rx: Float, ry: Float) {
        rightStickX = if (abs(rx) >= RIGHT_STICK_DEADZONE) rx else 0f
        rightStickY = if (abs(ry) >= RIGHT_STICK_DEADZONE) ry else 0f
        if (rightStickX == 0f && rightStickY == 0f) {
            stopRightStickScroll()
            return
        }
        if (rightStickTickTask != null) return
        val r = object : Runnable {
            override fun run() {
                val x = rightStickX
                val y = rightStickY
                if (menuShowing || !hasWindowFocus() || (x == 0f && y == 0f)) {
                    stopRightStickScroll()
                    return
                }
                userInteractedSinceResume = true
                if (abs(x) > abs(y)) {
                    stripScrollAnim?.cancel()
                    val step = (x * abs(x) * dp(24)).toInt().let { if (it == 0) if (x > 0f) 1 else -1 else it }
                    stripScroll.scrollBy(step, 0)
                } else {
                    val step = (y * abs(y) * dp(22)).toInt().let { if (it == 0) if (y > 0f) 1 else -1 else it }
                    when (selectedCard.col) {
                        0 -> {
                            vertScrollAnim?.cancel()
                            leftPane.scrollBy(0, step)
                        }
                        1 -> {
                            vertScrollAnim?.cancel()
                            midPane.scrollBy(0, step)
                        }
                        else -> {
                            appsScrollAnim?.cancel()
                            appsScroll.scrollBy(0, step)
                        }
                    }
                }
                mediaHandler.postDelayed(this, RIGHT_STICK_TICK_MS)
            }
        }
        rightStickTickTask = r
        mediaHandler.post(r)
    }

    private fun stopRightStickScroll() {
        rightStickTickTask?.let { mediaHandler.removeCallbacks(it) }
        rightStickTickTask = null
        rightStickX = 0f
        rightStickY = 0f
    }

    private fun toNavDir(code: Int): NavDir? = when (code) {
        KeyEvent.KEYCODE_DPAD_UP -> NavDir.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> NavDir.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> NavDir.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> NavDir.RIGHT
        else -> null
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

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if ((e.source and InputDevice.SOURCE_CLASS_JOYSTICK) != 0 && e.action == MotionEvent.ACTION_MOVE) {
            val hatX = e.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hatY = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
            val sx = e.getAxisValue(MotionEvent.AXIS_X)
            val sy = e.getAxisValue(MotionEvent.AXIS_Y)
            val dir = LauncherNav.resolveStickDir(hatX, hatY, sx, sy, stickDir)
            if (dir != stickDir) {
                stopStickRepeat()
                stickDir = dir
                if (dir != null) {
                    performDirNav(dir, wrap = true)
                    startStickRepeat(dir)
                }
            }
            val rx = e.getAxisValue(MotionEvent.AXIS_Z)
            val ry = e.getAxisValue(MotionEvent.AXIS_RZ)
            updateRightStickScroll(rx, ry)

            val l2 = max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))
            if (!l2AnalogDown && l2 >= TRIGGER_ENTER) {
                l2AnalogDown = true
                if (!l2DigitalDown) fireL2()
            } else if (l2AnalogDown && l2 <= TRIGGER_EXIT) {
                l2AnalogDown = false
            }

            val r2 = max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))
            if (!r2AnalogDown && r2 >= TRIGGER_ENTER) {
                r2AnalogDown = true
                if (!r2DigitalDown) fireR2()
            } else if (r2AnalogDown && r2 <= TRIGGER_EXIT) {
                r2AnalogDown = false
            }
            return true
        }
        return super.onGenericMotionEvent(e)
    }

    private fun hasBackWork(): Boolean =
        menuShowing || imeActive || imeUp || navLevel == NavLevel.INSIDE ||
            (selectedCard == BentoCard.ALL_APPS && hasSearchQuery())

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val code = e.keyCode
        // While IME is open, let text editing keys flow to EditText; still intercept gamepad controls & Back.
        if (imeActive) {
            if (e.action == KeyEvent.ACTION_UP) {
                if (code == keyRepeatCode) stopKeyRepeat()
                if (code == KeyEvent.KEYCODE_BUTTON_L2) l2DigitalDown = false
                if (code == KeyEvent.KEYCODE_BUTTON_R2) r2DigitalDown = false
                if (code == KeyEvent.KEYCODE_BACK && consumedBackDown) {
                    consumedBackDown = false
                    return true
                }
                if (code == KeyEvent.KEYCODE_BUTTON_B ||
                    code == KeyEvent.KEYCODE_BACK ||
                    code == KeyEvent.KEYCODE_ESCAPE ||
                    code == KeyEvent.KEYCODE_BUTTON_Y ||
                    code == KeyEvent.KEYCODE_SEARCH ||
                    code == KeyEvent.KEYCODE_BUTTON_X ||
                    code == KeyEvent.KEYCODE_BUTTON_START ||
                    code == KeyEvent.KEYCODE_BUTTON_SELECT ||
                    code == KeyEvent.KEYCODE_BUTTON_L2 ||
                    code == KeyEvent.KEYCODE_BUTTON_THUMBL ||
                    code == KeyEvent.KEYCODE_DPAD_UP ||
                    code == KeyEvent.KEYCODE_DPAD_DOWN ||
                    code == KeyEvent.KEYCODE_BUTTON_A ||
                    code == KeyEvent.KEYCODE_DPAD_CENTER ||
                    code == KeyEvent.KEYCODE_ENTER ||
                    code == KeyEvent.KEYCODE_NUMPAD_ENTER ||
                    code == KeyEvent.KEYCODE_BUTTON_L1 ||
                    code == KeyEvent.KEYCODE_BUTTON_R1 ||
                    code == KeyEvent.KEYCODE_BUTTON_R2 ||
                    code == KeyEvent.KEYCODE_BUTTON_THUMBR
                ) return true
                return super.dispatchKeyEvent(e)
            }
            if (e.action == KeyEvent.ACTION_DOWN) {
                when (code) {
                    KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                        if (code == KeyEvent.KEYCODE_BACK) consumedBackDown = true
                        if (e.repeatCount == 0) {
                            userInteractedSinceResume = true
                            dismissIme()
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_SEARCH -> {
                        if (e.repeatCount == 0) {
                            userInteractedSinceResume = true
                            if (hasSearchQuery()) search.text.clear()
                            dismissIme()
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_X -> {
                        if (e.repeatCount == 0) {
                            userInteractedSinceResume = true
                            stopKeyRepeat()
                            stopStickRepeat()
                            if (shown.isNotEmpty()) {
                                dismissIme()
                                triggerCurrentOptions()
                            }
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_START -> {
                        if (e.repeatCount == 0) {
                            userInteractedSinceResume = true
                            stopKeyRepeat()
                            stopStickRepeat()
                            triggerQuickOtherScreen()
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_SELECT -> {
                        if (e.repeatCount == 0) {
                            userInteractedSinceResume = true
                            stopKeyRepeat()
                            stopStickRepeat()
                            triggerQuickAppInfo()
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_L2 -> {
                        if (e.repeatCount == 0) {
                            l2DigitalDown = true
                            if (!l2AnalogDown) fireL2()
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_THUMBL -> {
                        if (e.repeatCount == 0) fireL2()
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> {
                        if (e.repeatCount == 0) {
                            userInteractedSinceResume = true
                            stopKeyRepeat()
                            stopStickRepeat()
                            dismissIme()
                            val delta = if (code == KeyEvent.KEYCODE_BUTTON_L1) -1 else 1
                            selectedCard = LauncherNav.stepPane(selectedCard, delta, availableCards())
                            navLevel = NavLevel.CARDS
                            updateSelectionVisuals(scrollToActive = true)
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_R2 -> {
                        if (e.repeatCount == 0) {
                            r2DigitalDown = true
                            if (!r2AnalogDown) fireR2()
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_THUMBR -> {
                        if (e.repeatCount == 0) fireR2()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (e.repeatCount == 0) {
                            toNavDir(code)?.let { dir ->
                                performDirNav(dir, wrap = true)
                                startKeyRepeat(code, dir)
                            }
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_A,
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER,
                    -> {
                        if (e.repeatCount == 0) {
                            userInteractedSinceResume = true
                            if (shown.isNotEmpty()) triggerCurrentItem() else dismissIme()
                        }
                        return true
                    }
                }
            }
            return super.dispatchKeyEvent(e)
        }

        if (e.action == KeyEvent.ACTION_UP) {
            if (code == keyRepeatCode) stopKeyRepeat()
            if (code == KeyEvent.KEYCODE_BUTTON_L2) l2DigitalDown = false
            if (code == KeyEvent.KEYCODE_BUTTON_R2) r2DigitalDown = false
            if (code == KeyEvent.KEYCODE_BACK && consumedBackDown) {
                consumedBackDown = false
                return true
            }
            if (isConsumedNavKey(code)) return true
            return super.dispatchKeyEvent(e)
        }
        if (e.action == KeyEvent.ACTION_DOWN && handleKeyDown(code, e)) {
            if (e.repeatCount == 0) {
                DiagLog.log(
                    "home",
                    DiagDomain.INPUT,
                    "key_down",
                    mapOf(
                        "disp" to display,
                        "key" to KeyEvent.keyCodeToString(code),
                        "nav" to navLevel.name,
                        "card" to selectedCard.name,
                        "idx" to innerIdx(selectedCard),
                        "imeActive" to imeActive,
                        "menu" to menuShowing,
                    ),
                )
            }
            return true
        }
        return super.dispatchKeyEvent(e)
    }

    private fun isConsumedNavKey(code: Int): Boolean = when (code) {
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_BUTTON_L1,
        KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_BUTTON_L2,
        KeyEvent.KEYCODE_BUTTON_R2,
        KeyEvent.KEYCODE_BUTTON_THUMBL,
        KeyEvent.KEYCODE_BUTTON_THUMBR,
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_BUTTON_B,
        KeyEvent.KEYCODE_ESCAPE,
        KeyEvent.KEYCODE_BUTTON_X,
        KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_BUTTON_SELECT,
        KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_SEARCH -> true
        else -> false
    }

    private fun handleKeyDown(code: Int, e: KeyEvent): Boolean {
        // Direct hardware/BT typing auto-stratifies into ALL_APPS without opening soft IME.
        if (e.isCtrlPressed && (code == KeyEvent.KEYCODE_U || code == KeyEvent.KEYCODE_W)) {
            userInteractedSinceResume = true
            search.text.clear()
            return true
        }
        if (code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_FORWARD_DEL) {
            val cur = search.text
            if (cur.isNotEmpty()) {
                userInteractedSinceResume = true
                cur.delete(cur.length - 1, cur.length)
            }
            return true
        }
        if (isPrintableKey(e)) {
            userInteractedSinceResume = true
            selectedCard = BentoCard.ALL_APPS
            navLevel = NavLevel.INSIDE
            search.append(String(Character.toChars(e.unicodeChar)))
            return true
        }

        if (code == KeyEvent.KEYCODE_BUTTON_L1 || code == KeyEvent.KEYCODE_BUTTON_R1) {
            if (e.repeatCount == 0) {
                userInteractedSinceResume = true
                stopKeyRepeat()
                stopStickRepeat()
                val delta = if (code == KeyEvent.KEYCODE_BUTTON_L1) -1 else 1
                selectedCard = LauncherNav.stepPane(selectedCard, delta, availableCards())
                navLevel = NavLevel.CARDS
                updateSelectionVisuals(scrollToActive = true)
            }
            return true
        }

        val dir = toNavDir(code)
        if (dir != null) {
            if (e.repeatCount == 0) {
                performDirNav(dir, wrap = true)
                startKeyRepeat(code, dir)
            }
            return true
        }

        return when (code) {
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (e.repeatCount == 0) {
                    userInteractedSinceResume = true
                    stopKeyRepeat()
                    stopStickRepeat()
                    when (navLevel) {
                        NavLevel.CARDS -> {
                            if (cardItemCount(selectedCard) > 0 || selectedCard == BentoCard.ALL_APPS) {
                                navLevel = NavLevel.INSIDE
                                updateSelectionVisuals(scrollToActive = true)
                            }
                        }
                        NavLevel.INSIDE -> triggerCurrentItem()
                    }
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE -> {
                if (e.repeatCount == 0) {
                    userInteractedSinceResume = true
                    stopKeyRepeat()
                    stopStickRepeat()
                    handleBack()
                }
                true
            }
            KeyEvent.KEYCODE_BACK -> {
                if (!hasBackWork()) return false
                consumedBackDown = true
                if (e.repeatCount == 0) {
                    userInteractedSinceResume = true
                    stopKeyRepeat()
                    stopStickRepeat()
                    handleBack()
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_X -> {
                if (e.repeatCount == 0) {
                    userInteractedSinceResume = true
                    stopKeyRepeat()
                    stopStickRepeat()
                    if (navLevel == NavLevel.INSIDE) triggerCurrentOptions()
                    else triggerCardQuickX()
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_START -> {
                if (e.repeatCount == 0) {
                    userInteractedSinceResume = true
                    stopKeyRepeat()
                    stopStickRepeat()
                    if (navLevel == NavLevel.INSIDE) triggerQuickOtherScreen()
                    else showHomeMenu()
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_SELECT -> {
                if (e.repeatCount == 0 && LauncherNav.selectAction(navLevel) == HomeSelectAction.APP_INFO) {
                    userInteractedSinceResume = true
                    stopKeyRepeat()
                    stopStickRepeat()
                    triggerQuickAppInfo()
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_L2 -> {
                if (e.repeatCount == 0) {
                    l2DigitalDown = true
                    if (!l2AnalogDown) fireL2()
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_THUMBL -> {
                if (e.repeatCount == 0) fireL2()
                true
            }
            KeyEvent.KEYCODE_BUTTON_R2 -> {
                if (e.repeatCount == 0) {
                    r2DigitalDown = true
                    if (!r2AnalogDown) fireR2()
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_THUMBR -> {
                if (e.repeatCount == 0) fireR2()
                true
            }
            KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_SEARCH -> {
                if (e.repeatCount == 0) {
                    userInteractedSinceResume = true
                    stopKeyRepeat()
                    stopStickRepeat()
                    enterSearchWithIme()
                }
                true
            }
            else -> false
        }
    }
}
