package dev.popcat19.thorutil.launcher

import android.animation.ObjectAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.pmd.PmdColor
import dev.popcat19.thorutil.pmd.PmdPalette
import dev.popcat19.thorutil.recents.ActionPrompt
import dev.popcat19.thorutil.recents.PromptFlowLayout
import dev.popcat19.thorutil.recents.PromptGlyph
import dev.popcat19.thorutil.recents.RecentsPrompts
import dev.popcat19.thorutil.recents.RecentsSearch
import dev.popcat19.thorutil.recents.RecentsTask
import dev.popcat19.thorutil.recents.RecentsTasks
import java.util.EnumMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.max

open class LauncherActivity : Activity() {
    private var all: List<LauncherApp> = emptyList()
    private var shown: List<LauncherApp> = emptyList()
    private var usageScores: Map<String, Double> = emptyMap()
    private var favApps: List<LauncherApp> = emptyList()
    private var freqApps: List<LauncherApp> = emptyList()
    private var visibleTasks: List<RecentsTask> = emptyList()
    private var display = 0

    @Volatile private var imeUp = false
    @Volatile private var imeActive = false
    private var imeWasVisible = false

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
    private lateinit var grid: GridView
    private lateinit var searchPrompt: TextView
    private lateinit var search: EditText
    private lateinit var searchBox: LinearLayout
    private lateinit var searchClearBtn: ImageButton
    private lateinit var footer: PromptFlowLayout
    private lateinit var pmd: PmdPalette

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

    private var mediaOk = false
    private var mediaPlaying = false
    private var mediaHoldUntil = 0L
    private var stickDir: NavDir? = null
    private var stickRepeatTask: Runnable? = null
    private var keyRepeatCode = 0
    private var keyRepeatTask: Runnable? = null
    private var stripScrollAnim: ObjectAnimator? = null
    private var stripScrollTargetX: Int? = null
    private var vertScrollAnim: ObjectAnimator? = null
    private var vertScrollTargetY: Int? = null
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
        private const val REPEAT_DELAY_MS = 280L
        private const val REPEAT_MS = 90L
        private const val COL_GAP_DP = 12
        private const val CARD_RADIUS_DP = 16
        private const val ITEM_RADIUS_DP = 12
        private const val STROKE_DP = 2

        // Consumes pad Back when IME is open, search has text, or navigation is stratified inside a card.
        fun consumeBack(display: Int): Boolean {
            val a = live[display] ?: return false
            val hasWork = a.imeUp || a.imeActive || a.navLevel == NavLevel.INSIDE || a.hasSearchQuery()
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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun favCols(): Int = if (display == AynActions.BOTTOM) 3 else 4

    private fun allowMotion(): Boolean = runCatching {
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }.getOrDefault(true)

    private fun View.noFocus() {
        isFocusable = false
        isFocusableInTouchMode = false
        defaultFocusHighlightEnabled = false
    }

    // PMD bento container: flat base01 fill, 16dp outer radius, resting borderless; 2dp focus border only when active/selected.
    private fun cardBg(
        bg: Int = pmd.base01Argb,
        stroke: Int? = null,
        radiusDp: Int = CARD_RADIUS_DP,
    ) = GradientDrawable().apply {
        setColor(bg)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(max(1, dp(STROKE_DP)), stroke)
    }

    // PMD flat interactive surface: base02 on card (base01), 2dp base06 focus ring when selected.
    private fun itemBg(
        selected: Boolean,
        restingBg: Int = pmd.base02Argb,
        radiusDp: Int = ITEM_RADIUS_DP,
    ) = GradientDrawable().apply {
        setColor(if (selected) pmd.base02Argb else restingBg)
        cornerRadius = dp(radiusDp).toFloat()
        if (selected) setStroke(max(1, dp(STROKE_DP)), pmd.base06Argb)
    }

    private fun sectionLabel(title: String): TextView = TextView(this).apply {
        text = title.uppercase()
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTextColor(pmd.base04Argb)
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.08f
        noFocus()
        setPadding(dp(2), 0, 0, dp(6))
    }

    private fun bentoCard(bottomMarginDp: Int = 0): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = cardBg()
        noFocus()
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            if (bottomMarginDp > 0) bottomMargin = dp(bottomMarginDp)
        }
    }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, p: ViewGroup): View {
            val row = (v as? LinearLayout) ?: LinearLayout(this@LauncherActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                noFocus()
                setPadding(dp(4), dp(6), dp(4), dp(6))
                addView(ImageView(context).apply {
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply { bottomMargin = dp(4) }
                })
                addView(TextView(context).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setTextColor(Color.WHITE)
                    noFocus()
                })
            }
            val a = shown[i]
            val q = search.text.toString()
            val match = if (q.isNotBlank()) LauncherApps.matchApp(a.label, a.pkg, q) else null
            (row.getChildAt(0) as ImageView).setImageDrawable(a.icon)
            val labelView = row.getChildAt(1) as TextView
            labelView.setTextColor(pmd.base05Argb)
            labelView.text = if (match != null && match.indices.isNotEmpty()) {
                RecentsSearch.highlightLabel(a.label, match.indices, pmd.base07Argb)
            } else {
                a.label
            }
            val isSelected = navLevel == NavLevel.INSIDE &&
                selectedCard == BentoCard.ALL_APPS &&
                innerIdx(BentoCard.ALL_APPS) == i
            row.background = itemBg(selected = isSelected, restingBg = Color.TRANSPARENT)
            return row
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        @Suppress("DEPRECATION")
        display = windowManager.defaultDisplay.displayId
        pmd = PmdColor.resolve(this)

        val dm = resources.displayMetrics
        val padH = dp(16)
        val availW = (dm.widthPixels - padH * 2).coerceAtLeast(dp(360))
        val colGap = dp(COL_GAP_DP)
        // Niri-style 2-pane viewport with horizontal scrolling strip:
        // Left (Clock+Media+Running) + Mid (Favorites+Frequent) fill the first viewport with a subtle
        // edge peek of Right (Search+All Apps).
        val leftColW = (availW * 0.39f).toInt().coerceIn(dp(230), dp(410))
        val midColW = (availW - leftColW - colGap - dp(20)).coerceIn(dp(260), dp(530))
        val rightColW = (availW * 0.56f).toInt().coerceIn(dp(340), dp(620))

        rootView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pmd.base00Argb)
            setPadding(padH, dp(12), padH, dp(8))
            isFocusable = true
            isFocusableInTouchMode = true
            defaultFocusHighlightEnabled = false
        }

        // Column 0: Clock + Media + Running Tasks.
        val leftInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
        }
        clockTime = TextClock(this).apply {
            format12Hour = "h:mm"
            format24Hour = "H:mm"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 38f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pmd.base06Argb)
            noFocus()
        }
        clockDate = TextClock(this).apply {
            format12Hour = "EEEE, MMM d"
            format24Hour = "EEEE, MMM d"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(pmd.base04Argb)
            noFocus()
        }
        clockCard = bentoCard(bottomMarginDp = 12).apply {
            addView(clockTime)
            addView(clockDate)
        }
        leftInner.addView(clockCard)

        mediaHeader = sectionLabel("Media")
        mediaTitle = TextView(this).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(pmd.base06Argb)
            noFocus()
            setPadding(dp(6), dp(4), dp(6), dp(4))
            setOnClickListener {
                selectCardAndEnter(BentoCard.MEDIA, 0)
                if (!mediaOk) LauncherMedia.openListenerSettings(this@LauncherActivity) else mediaAct(true) { LauncherMedia.playPause(it) }
            }
        }
        mediaBtns = listOf(
            mediaBtn(0, R.drawable.ic_media_prev) { LauncherMedia.previous(it) },
            mediaBtn(1, R.drawable.ic_media_play, true) { LauncherMedia.playPause(it) },
            mediaBtn(2, R.drawable.ic_media_next) { LauncherMedia.next(it) },
        )
        mediaCard = bentoCard(bottomMarginDp = 12).apply {
            visibility = View.GONE
            setOnClickListener { selectCardAndEnter(BentoCard.MEDIA) }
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
        tasksList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
        }
        tasksCard = bentoCard().apply {
            setOnClickListener { if (visibleTasks.isNotEmpty()) selectCardAndEnter(BentoCard.RUNNING) }
            addView(tasksHeader)
            addView(tasksList)
        }
        leftInner.addView(tasksCard)

        leftPane = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            noFocus()
            addView(leftInner)
            layoutParams = LinearLayout.LayoutParams(leftColW, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                marginEnd = colGap
            }
        }

        // Column 1: Favorites + Frequent bento cards.
        val midInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
        }
        favHeader = sectionLabel("Favorites")
        favGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
        }
        favCard = bentoCard(bottomMarginDp = 12).apply {
            visibility = View.GONE
            setOnClickListener { if (favApps.isNotEmpty()) selectCardAndEnter(BentoCard.FAVORITES) }
            addView(favHeader)
            addView(favGrid)
        }
        midInner.addView(favCard)

        freqHeader = sectionLabel("Frequent")
        freqGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
        }
        freqCard = bentoCard().apply {
            visibility = View.GONE
            setOnClickListener { if (freqApps.isNotEmpty()) selectCardAndEnter(BentoCard.FREQUENT) }
            addView(freqHeader)
            addView(freqGrid)
        }
        midInner.addView(freqCard)

        midPane = ScrollView(this).apply {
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
            setOnClickListener { selectCardAndEnter(BentoCard.ALL_APPS) }
            layoutParams = LinearLayout.LayoutParams(rightColW, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        searchBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            noFocus()
            setPadding(dp(10), dp(7), dp(6), dp(7))
            setOnClickListener { enterSearchWithIme() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) }
        }
        searchPrompt = TextView(this).apply {
            text = ">"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(pmd.base06Argb)
            typeface = Typeface.MONOSPACE
            noFocus()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = dp(7) }
        }
        searchBox.addView(searchPrompt)
        search = object : EditText(this) {
            override fun onKeyPreIme(keyCode: Int, event: KeyEvent?): Boolean {
                if (keyCode == KeyEvent.KEYCODE_BACK && event?.action == KeyEvent.ACTION_UP && (imeActive || imeUp)) {
                    dismissIme()
                    return true
                }
                return super.onKeyPreIme(keyCode, event)
            }
        }.apply {
            hint = "Search apps (Y / type)"
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(pmd.base06Argb)
            setHintTextColor(pmd.base04Argb)
            background = null
            setPadding(0, 0, 0, 0)
            noFocus()
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setOnClickListener { enterSearchWithIme() }
            doAfterTextChanged { ed ->
                val q = ed?.toString() ?: ""
                searchClearBtn.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
                innerIndex[BentoCard.ALL_APPS] = 0
                applyFilter()
                if (q.isNotEmpty()) {
                    selectedCard = BentoCard.ALL_APPS
                    navLevel = NavLevel.INSIDE
                    updateSelectionVisuals(scrollToActive = true)
                }
            }
            setOnEditorActionListener { _, _, _ ->
                shown.getOrNull(innerIdx(BentoCard.ALL_APPS))?.let { launchApp(it) }
                true
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        searchBox.addView(search)
        searchClearBtn = ImageButton(this).apply {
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

        grid = GridView(this).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = dp(88)
            verticalSpacing = dp(4)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            noFocus()
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            adapter = this@LauncherActivity.adapter
            setOnItemClickListener { _, _, i, _ ->
                selectCardAndEnter(BentoCard.ALL_APPS, i)
                shown.getOrNull(i)?.let { launchApp(it) }
            }
            setOnItemLongClickListener { _, _, i, _ ->
                selectCardAndEnter(BentoCard.ALL_APPS, i)
                shown.getOrNull(i)?.let { showMenu(it) }
                true
            }
            setOnTouchListener { _, ev ->
                if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                    if (imeActive || imeUp) dismissIme()
                    if (this@LauncherActivity.display == AynActions.BOTTOM) LauncherIme.dismissOther(this@LauncherActivity)
                }
                false
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        rightCard.addView(grid)

        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            noFocus()
            addView(leftPane)
            addView(midPane)
            addView(rightCard)
        }
        stripScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            isFillViewport = true
            noFocus()
            addView(strip)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        rootView.addView(stripScroll)

        footer = PromptFlowLayout(this, dp(12), dp(4)).apply {
            setPadding(0, dp(6), 0, 0)
            noFocus()
        }
        rootView.addView(footer)
        setContentView(rootView)

        rootView.setOnClickListener { if (imeActive || imeUp) dismissIme() }
        rootView.setOnApplyWindowInsetsListener { v, insets ->
            val vis = insets.isVisible(android.view.WindowInsets.Type.ime())
            imeUp = vis
            if (vis) {
                imeWasVisible = true
            } else if (imeWasVisible && imeActive) {
                imeWasVisible = false
                dismissIme()
            }
            v.onApplyWindowInsets(insets)
        }
        rootView.requestFocus()
        updateFooter()
    }

    override fun onResume() {
        super.onResume()
        live[display] = this
        applyPmdTheme()
        if (search.text.isNotEmpty()) search.text.clear()
        dismissIme()
        navLevel = NavLevel.CARDS
        mediaHandler.removeCallbacks(mediaPoll)
        mediaHandler.post(mediaPoll)
        Bg.post {
            val list = LauncherApps.load(applicationContext)
            val scores = LauncherUsage.scores(applicationContext)
            val tasks = RecentsTasks.query(applicationContext)
            runOnUiThread {
                all = list
                usageScores = scores
                renderTasks(tasks)
                applyFilter()
                selectedCard = LauncherNav.initialCard(availableCards())
                navLevel = NavLevel.CARDS
                updateSelectionVisuals(scrollToActive = true)
            }
        }
    }

    private fun applyPmdTheme() {
        pmd = PmdColor.resolve(this)
        window.statusBarColor = pmd.base00Argb
        window.navigationBarColor = pmd.base00Argb
        window.insetsController?.let { ic ->
            val lightFlag = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            ic.setSystemBarsAppearance(if (pmd.dark) 0 else lightFlag, lightFlag)
        }
        rootView.setBackgroundColor(pmd.base00Argb)
        clockCard.background = cardBg()
        clockTime.setTextColor(pmd.base06Argb)
        clockDate.setTextColor(pmd.base04Argb)
        mediaTitle.setTextColor(pmd.base06Argb)
        for (b in mediaBtns) {
            b.imageTintList = ColorStateList.valueOf(pmd.base06Argb)
        }
        searchPrompt.setTextColor(pmd.base06Argb)
        search.setTextColor(pmd.base06Argb)
        search.setHintTextColor(pmd.base04Argb)
        searchClearBtn.imageTintList = ColorStateList.valueOf(pmd.base05Argb)
        searchClearBtn.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(pmd.base02Argb)
        }
        updateSearchStyle()
        if (all.isNotEmpty()) applyFilter()
        renderTasks(visibleTasks)
        updateSelectionVisuals(scrollToActive = false)
    }

    override fun onPause() {
        if (live[display] === this) live.remove(display)
        imeUp = false
        imeActive = false
        stopKeyRepeat()
        stopStickRepeat()
        stripScrollAnim?.cancel()
        vertScrollAnim?.cancel()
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

    private fun selectCardAndEnter(card: BentoCard, idx: Int? = null) {
        if (card !in availableCards()) return
        selectedCard = card
        if (idx != null) setInnerIdx(card, idx)
        navLevel = NavLevel.INSIDE
        updateSelectionVisuals(scrollToActive = true)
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
            val refX = if (stripScrollAnim?.isRunning == true) (stripScrollTargetX ?: stripScroll.scrollX) else stripScroll.scrollX
            val margin = dp(6)
            val targetX = when {
                col.left < refX -> (col.left - margin).coerceIn(0, maxScroll)
                col.right > refX + viewW -> (col.right - viewW + margin).coerceIn(0, maxScroll)
                else -> return@post
            }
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
            val refY = if (vertScrollAnim?.isRunning == true && vertScrollAnim?.target === scroller) {
                vertScrollTargetY ?: scroller.scrollY
            } else {
                scroller.scrollY
            }
            val pad = dp(8)
            val targetY = when {
                rect.top < refY + pad -> (rect.top - pad).coerceIn(0, maxScroll)
                rect.bottom > refY + h - pad -> (rect.bottom - h + pad).coerceIn(0, maxScroll)
                else -> return@post
            }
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

    private fun updateSelectionVisuals(scrollToActive: Boolean = false) {
        ensureValidSelection()

        for (card in BentoCard.entries) {
            val view = cardView(card)
            val header = cardHeader(card)
            val isTarget = card == selectedCard
            when {
                isTarget && navLevel == NavLevel.CARDS -> {
                    view.background = cardBg(bg = pmd.base01Argb, stroke = pmd.base06Argb)
                    header.setTextColor(pmd.base06Argb)
                }
                isTarget && navLevel == NavLevel.INSIDE -> {
                    view.background = cardBg(bg = pmd.base01Argb, stroke = pmd.base05Argb)
                    header.setTextColor(pmd.base07Argb)
                }
                else -> {
                    view.background = cardBg(bg = pmd.base01Argb, stroke = null)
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

        val runInside = navLevel == NavLevel.INSIDE && selectedCard == BentoCard.RUNNING
        val runSel = innerIdx(BentoCard.RUNNING)
        taskRows.forEachIndexed { idx, row ->
            row.background = itemBg(selected = runInside && idx == runSel, restingBg = pmd.base02Argb)
        }

        val favInside = navLevel == NavLevel.INSIDE && selectedCard == BentoCard.FAVORITES
        val favSel = innerIdx(BentoCard.FAVORITES)
        favCells.forEachIndexed { idx, cell ->
            cell.background = itemBg(selected = favInside && idx == favSel, restingBg = pmd.base02Argb)
        }

        val freqInside = navLevel == NavLevel.INSIDE && selectedCard == BentoCard.FREQUENT
        val freqSel = innerIdx(BentoCard.FREQUENT)
        freqCells.forEachIndexed { idx, cell ->
            cell.background = itemBg(selected = freqInside && idx == freqSel, restingBg = pmd.base02Argb)
        }

        adapter.notifyDataSetChanged()
        if (scrollToActive) {
            scrollColumnIntoView()
            if (selectedCard == BentoCard.ALL_APPS && navLevel == NavLevel.INSIDE && shown.isNotEmpty()) {
                val idx = innerIdx(BentoCard.ALL_APPS)
                grid.post {
                    if (allowMotion()) {
                        grid.smoothScrollToPositionFromTop(idx, (grid.height / 3).coerceAtLeast(0), 180)
                    } else {
                        grid.setSelection(idx)
                    }
                }
            } else {
                scrollCardVerticallyIfNeeded()
            }
        }
        updateFooter()
    }

    private fun updateFooter() {
        footer.removeAllViews()
        val prompts = when (navLevel) {
            NavLevel.CARDS -> listOf(
                ActionPrompt(PromptGlyph.A, "Enter"),
                ActionPrompt(PromptGlyph.L1R1, "Pane"),
                ActionPrompt(PromptGlyph.Y, "Search"),
            )
            NavLevel.INSIDE -> buildList {
                val primary = if (selectedCard == BentoCard.MEDIA) "Trigger" else "Open"
                add(ActionPrompt(PromptGlyph.A, primary))
                if (selectedCard != BentoCard.MEDIA) {
                    add(ActionPrompt(PromptGlyph.X, "Options"))
                }
                add(ActionPrompt(PromptGlyph.L1R1, "Pane"))
                add(ActionPrompt(PromptGlyph.Y, if (imeActive) "Hide KB" else "Search"))
                val backLabel = when {
                    imeActive || imeUp -> "Hide KB"
                    selectedCard == BentoCard.ALL_APPS && search.text.isNotEmpty() -> "Clear"
                    else -> "Cards"
                }
                add(ActionPrompt(PromptGlyph.B, backLabel))
            }
        }
        for (p in prompts) {
            footer.addView(
                RecentsPrompts.buildPromptChip(this, p, palette = pmd).apply {
                    noFocus()
                    setPadding(dp(6), dp(4), dp(6), dp(4))
                    setOnClickListener { onPrompt(p.label) }
                },
            )
        }
    }

    // PMD text field: base00 fill, 2dp base02 rest, 2dp base06 focus when IME active.
    private fun updateSearchStyle() {
        searchBox.background = GradientDrawable().apply {
            setColor(pmd.base00Argb)
            cornerRadius = dp(8).toFloat()
            setStroke(max(1, dp(STROKE_DP)), if (imeActive) pmd.base06Argb else pmd.base02Argb)
        }
    }

    private fun applyFilter() {
        val q = search.text.toString()
        val list = LauncherApps.filter(all, q, usageScores)
        if (q.isBlank()) {
            val fav = LauncherStore.favorites(this)
            val favSet = fav.toHashSet()
            favApps = fav.mapNotNull { p -> all.firstOrNull { it.pkg == p } }
            freqApps = LauncherUsage.topFrequent(this, all, usageScores, exclude = favSet, limit = 8)
            shown = list
            appsHeader.text = "ALL APPS (${shown.size})"
        } else {
            shown = list
            appsHeader.text = "MATCHES (${shown.size})"
        }
        val cols = favCols()
        favCells = renderBentoGrid(favGrid, favCard, BentoCard.FAVORITES, favApps, cols)
        freqCells = renderBentoGrid(freqGrid, freqCard, BentoCard.FREQUENT, freqApps, cols)
        updateSelectionVisuals(scrollToActive = false)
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
            val row = LinearLayout(this).apply {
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
                    row.addView(View(this).apply {
                        noFocus()
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                    })
                    continue
                }
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    noFocus()
                    setPadding(dp(4), dp(7), dp(4), dp(7))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (c > 0) marginStart = dp(4)
                    }
                    addView(ImageView(context).apply {
                        noFocus()
                        setImageDrawable(a.icon)
                        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { bottomMargin = dp(4) }
                    })
                    addView(TextView(context).apply {
                        text = a.label
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                        gravity = Gravity.CENTER
                        setTextColor(pmd.base05Argb)
                        noFocus()
                    })
                    setOnClickListener {
                        selectCardAndEnter(cardId, idx)
                        launchApp(a)
                    }
                    setOnLongClickListener {
                        selectCardAndEnter(cardId, idx)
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

    private fun renderTasks(tasks: List<RecentsTask>) {
        tasksList.removeAllViews()
        visibleTasks = tasks.sortedWith(
            compareByDescending<RecentsTask> { it.display == display }
                .thenByDescending { it.visible },
        ).take(6)
        if (visibleTasks.isEmpty()) {
            taskRows = emptyList()
            tasksList.addView(TextView(this).apply {
                text = "No running apps"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(pmd.base04Argb)
                noFocus()
                setPadding(dp(4), dp(6), dp(4), dp(6))
            })
            updateSelectionVisuals(scrollToActive = false)
            return
        }
        val rows = ArrayList<View>(visibleTasks.size)
        visibleTasks.forEachIndexed { idx, task ->
            val row = LinearLayout(this).apply {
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
                    if (task.icon != null) setImageDrawable(task.icon)
                    else setImageResource(android.R.drawable.sym_def_app_icon)
                    layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(8) }
                })
                addView(TextView(context).apply {
                    text = task.label
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(pmd.base05Argb)
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(TextView(context).apply {
                    text = if (task.display == AynActions.BOTTOM) "BOT" else "TOP"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    typeface = Typeface.MONOSPACE
                    setTextColor(if (task.visible) pmd.base00Argb else pmd.base05Argb)
                    noFocus()
                    setPadding(dp(7), dp(2), dp(7), dp(2))
                    background = GradientDrawable().apply {
                        setColor(if (task.visible) pmd.base06Argb else pmd.base01Argb)
                        cornerRadius = dp(40).toFloat()
                    }
                })
                setOnClickListener {
                    selectCardAndEnter(BentoCard.RUNNING, idx)
                    Bg.post { RecentsTasks.open(applicationContext, task) }
                }
                setOnLongClickListener {
                    selectCardAndEnter(BentoCard.RUNNING, idx)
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

    private fun showTaskMenu(task: RecentsTask) {
        val other = if (task.display == AynActions.BOTTOM) "Top" else "Bottom"
        val items = arrayOf("Switch to ${task.label}", "Move to $other", "Close", "App info")
        AlertDialog.Builder(this).setTitle(task.label).setItems(items) { _, which ->
            when (which) {
                0 -> Bg.post { RecentsTasks.open(applicationContext, task) }
                1 -> Bg.post {
                    if (RecentsTasks.move(applicationContext, task) != null) {
                        val updated = RecentsTasks.query(applicationContext)
                        refreshTasksIfLive(updated)
                    }
                }
                2 -> {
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
                }
                3 -> LauncherActions.appInfo(this, task.pkg)
            }
        }.show()
    }

    private fun launchApp(a: LauncherApp) {
        if (imeActive || imeUp) dismissIme()
        if (display == AynActions.BOTTOM) LauncherIme.dismissOther(this)
        LauncherApps.launch(a, display, applicationContext)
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
        ImageView(this).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(pmd.base06Argb)
            noFocus()
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(34)).apply { marginEnd = dp(6) }
            setOnClickListener {
                selectCardAndEnter(BentoCard.MEDIA, idx)
                mediaAct(toggle, action)
            }
        }

    private fun renderMedia(ok: Boolean, info: MediaInfo?) {
        val wasVisible = mediaCard.visibility == View.VISIBLE
        mediaOk = ok
        if (!ok) {
            mediaCard.visibility = View.VISIBLE
            mediaTitle.text = "Enable media access"
            for (b in mediaBtns) b.visibility = View.GONE
            if (!wasVisible) updateSelectionVisuals(scrollToActive = false)
            return
        }
        if (info == null) {
            mediaCard.visibility = View.GONE
            if (wasVisible) updateSelectionVisuals(scrollToActive = false)
            return
        }
        mediaCard.visibility = View.VISIBLE
        mediaTitle.text = if (info.artist.isBlank()) info.title else "${info.title} \u00B7 ${info.artist}"
        for (b in mediaBtns) b.visibility = View.VISIBLE
        if (android.os.SystemClock.uptimeMillis() >= mediaHoldUntil) {
            mediaPlaying = info.playing
            mediaBtns[1].setImageResource(if (info.playing) R.drawable.ic_media_pause else R.drawable.ic_media_play)
        }
        if (!wasVisible) updateSelectionVisuals(scrollToActive = false)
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
        search.isFocusable = true
        search.isFocusableInTouchMode = true
        search.requestFocus()
        search.setSelection(search.text.length)
        updateSearchStyle()
        updateFooter()
        search.post {
            ime().restartInput(search)
            ime().showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
            search.windowInsetsController?.show(android.view.WindowInsets.Type.ime())
        }
    }

    private fun dismissIme() {
        imeActive = false
        imeWasVisible = false
        ime().hideSoftInputFromWindow(search.windowToken, 0)
        search.clearFocus()
        search.noFocus()
        rootView.requestFocus()
        updateSearchStyle()
        updateFooter()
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
            imeActive || imeUp -> dismissIme()
            selectedCard == BentoCard.ALL_APPS && search.text.isNotEmpty() -> search.text.clear()
            navLevel == NavLevel.INSIDE -> {
                navLevel = NavLevel.CARDS
                updateSelectionVisuals(scrollToActive = true)
            }
        }
    }

    private fun onPrompt(label: String) {
        when (label) {
            "Enter" -> {
                navLevel = NavLevel.INSIDE
                updateSelectionVisuals(scrollToActive = true)
            }
            "Open", "Trigger" -> triggerCurrentItem()
            "Pane" -> {
                selectedCard = LauncherNav.stepPane(selectedCard, 1, availableCards())
                navLevel = NavLevel.CARDS
                updateSelectionVisuals(scrollToActive = true)
            }
            "Options" -> triggerCurrentOptions()
            "Search" -> enterSearchWithIme()
            "Hide KB" -> dismissIme()
            "Clear" -> {
                search.text.clear()
                dismissIme()
            }
            "Cards" -> {
                navLevel = NavLevel.CARDS
                updateSelectionVisuals(scrollToActive = true)
            }
        }
    }

    private fun showMenu(a: LauncherApp) {
        val fav = LauncherStore.isFavorite(this, a.pkg)
        val other = if (display == AynActions.BOTTOM) "Top" else "Bottom"
        val otherDisplay = if (display == AynActions.BOTTOM) AynActions.TOP else AynActions.BOTTOM
        val items = ArrayList<String>()
        items.add("Launch on $other")
        items.add(if (fav) "Unfavorite" else "Favorite")
        if (fav) {
            items.add("Move earlier")
            items.add("Move later")
        }
        items.add("App info")
        items.add("Uninstall")
        AlertDialog.Builder(this).setTitle(a.label).setItems(items.toTypedArray()) { _, which ->
            when (items[which]) {
                "Launch on $other" -> LauncherApps.launch(a, otherDisplay, applicationContext)
                "Favorite", "Unfavorite" -> {
                    LauncherActions.toggleFavorite(this, a.pkg)
                    applyFilter()
                }
                "Move earlier", "Move later" -> {
                    LauncherStore.moveFavorite(this, a.pkg, if (items[which] == "Move earlier") -1 else 1)
                    applyFilter()
                    val i = favApps.indexOfFirst { it.pkg == a.pkg }
                    if (i >= 0) {
                        setInnerIdx(BentoCard.FAVORITES, i)
                        updateSelectionVisuals(scrollToActive = true)
                    }
                }
                "App info" -> LauncherActions.appInfo(this, a.pkg)
                "Uninstall" -> LauncherActions.uninstall(this, a.pkg)
            }
        }.show()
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
            BentoCard.ALL_APPS -> LauncherNav.stepGrid(cur, shown.size, grid.numColumns.coerceAtLeast(1), dir, wrap = wrap)
        }
        if (next != cur) {
            setInnerIdx(selectedCard, next)
            updateSelectionVisuals(scrollToActive = true)
        }
    }

    private fun performDirNav(dir: NavDir, wrap: Boolean) {
        if (imeActive) {
            if (dir == NavDir.UP || dir == NavDir.DOWN) stepInside(dir, wrap = wrap)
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
            val dir = resolveStickDir(hatX, hatY, sx, sy, stickDir)
            if (dir != stickDir) {
                stopStickRepeat()
                stickDir = dir
                if (dir != null) {
                    performDirNav(dir, wrap = true)
                    startStickRepeat(dir)
                }
            }
            return true
        }
        return super.onGenericMotionEvent(e)
    }

    private fun resolveStickDir(hatX: Float, hatY: Float, sx: Float, sy: Float, prev: NavDir?): NavDir? {
        val ahx = kotlin.math.abs(hatX)
        val ahy = kotlin.math.abs(hatY)
        if (ahy >= 0.5f || ahx >= 0.5f) {
            return if (ahy >= ahx) {
                if (hatY < 0f) NavDir.UP else NavDir.DOWN
            } else {
                if (hatX < 0f) NavDir.LEFT else NavDir.RIGHT
            }
        }
        val ax = kotlin.math.abs(sx)
        val ay = kotlin.math.abs(sy)
        when (prev) {
            NavDir.UP -> if (sy <= -0.30f && ay >= ax * 0.7f) return NavDir.UP
            NavDir.DOWN -> if (sy >= 0.30f && ay >= ax * 0.7f) return NavDir.DOWN
            NavDir.LEFT -> if (sx <= -0.30f && ax >= ay * 0.7f) return NavDir.LEFT
            NavDir.RIGHT -> if (sx >= 0.30f && ax >= ay * 0.7f) return NavDir.RIGHT
            null -> Unit
        }
        if (ax < 0.55f && ay < 0.55f) return null
        return if (ay >= ax) {
            if (sy < 0f) NavDir.UP else NavDir.DOWN
        } else {
            if (sx < 0f) NavDir.LEFT else NavDir.RIGHT
        }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val code = e.keyCode
        // While IME is open, let text editing keys flow to EditText; still intercept gamepad controls & Back.
        if (imeActive) {
            if (e.action == KeyEvent.ACTION_UP) {
                if (code == keyRepeatCode) stopKeyRepeat()
                if (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BUTTON_Y) return true
                return super.dispatchKeyEvent(e)
            }
            if (e.action == KeyEvent.ACTION_DOWN) {
                when (code) {
                    KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE -> {
                        dismissIme()
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_SEARCH -> {
                        dismissIme()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (e.repeatCount == 0) {
                            toNavDir(code)?.let { dir ->
                                stepInside(dir, wrap = true)
                                startKeyRepeat(code, dir)
                            }
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_BUTTON_A -> {
                        if (e.repeatCount == 0) triggerCurrentItem()
                        return true
                    }
                }
            }
            return super.dispatchKeyEvent(e)
        }

        if (e.action == KeyEvent.ACTION_UP) {
            if (code == keyRepeatCode) stopKeyRepeat()
            if (isConsumedNavKey(code)) return true
            return super.dispatchKeyEvent(e)
        }
        if (e.action == KeyEvent.ACTION_DOWN && handleKeyDown(code, e)) return true
        return super.dispatchKeyEvent(e)
    }

    private fun isConsumedNavKey(code: Int): Boolean = when (code) {
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_BUTTON_L1,
        KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_BUTTON_B,
        KeyEvent.KEYCODE_ESCAPE,
        KeyEvent.KEYCODE_BUTTON_X,
        KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_SEARCH -> true
        else -> false
    }

    private fun handleKeyDown(code: Int, e: KeyEvent): Boolean {
        // Direct hardware/BT typing auto-stratifies into ALL_APPS without opening soft IME.
        if (e.isCtrlPressed && (code == KeyEvent.KEYCODE_U || code == KeyEvent.KEYCODE_W)) {
            search.text.clear()
            return true
        }
        if (code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_FORWARD_DEL) {
            val cur = search.text
            if (cur.isNotEmpty()) cur.delete(cur.length - 1, cur.length)
            return true
        }
        if (isPrintableKey(e)) {
            selectedCard = BentoCard.ALL_APPS
            navLevel = NavLevel.INSIDE
            search.append(String(Character.toChars(e.unicodeChar)))
            return true
        }

        if (code == KeyEvent.KEYCODE_BUTTON_L1 || code == KeyEvent.KEYCODE_BUTTON_R1) {
            val delta = if (code == KeyEvent.KEYCODE_BUTTON_L1) -1 else 1
            selectedCard = LauncherNav.stepPane(selectedCard, delta, availableCards())
            navLevel = NavLevel.CARDS
            updateSelectionVisuals(scrollToActive = true)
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
                when (navLevel) {
                    NavLevel.CARDS -> {
                        if (cardItemCount(selectedCard) > 0 || selectedCard == BentoCard.ALL_APPS) {
                            navLevel = NavLevel.INSIDE
                            updateSelectionVisuals(scrollToActive = true)
                        }
                    }
                    NavLevel.INSIDE -> triggerCurrentItem()
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE -> {
                handleBack()
                true
            }
            KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_START -> {
                if (navLevel == NavLevel.INSIDE) triggerCurrentOptions()
                true
            }
            KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_SEARCH -> {
                enterSearchWithIme()
                true
            }
            else -> false
        }
    }
}
