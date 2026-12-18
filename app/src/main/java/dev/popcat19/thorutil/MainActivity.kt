package dev.popcat19.thorutil

import dev.popcat19.thorutil.features.assembly
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.onboarding.ProfileAction
import dev.popcat19.thorutil.onboarding.ProfileDialog
import dev.popcat19.thorutil.onboarding.ProfileState
import dev.popcat19.thorutil.pmd.NavAction
import dev.popcat19.thorutil.pmd.NavIntent
import dev.popcat19.thorutil.pmd.NavPolicy
import dev.popcat19.thorutil.pmd.NavScope
import dev.popcat19.thorutil.pmd.Stratified
import dev.popcat19.thorutil.pmd.action
import dev.popcat19.thorutil.pmd.scope
import dev.popcat19.thorutil.pmd.CardActivation
import dev.popcat19.thorutil.pmd.CardNavigation
import dev.popcat19.thorutil.pmd.LocalCardNavigation
import dev.popcat19.thorutil.pmd.RevealSettingsCard
import dev.popcat19.thorutil.pmd.LocalPmdAllowFocus
import dev.popcat19.thorutil.pmd.LocalPmdCardRefocus
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.LocalPmdQuickActions
import dev.popcat19.thorutil.pmd.LocalPmdSubBack
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdBentoCard
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardFocus
import dev.popcat19.thorutil.pmd.PmdCollapsedCardBody
import dev.popcat19.thorutil.pmd.PmdColor
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDisplayScale
import dev.popcat19.thorutil.pmd.PmdPromptBar
import dev.popcat19.thorutil.pmd.PmdPromptChip
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PmdQuickActionRegistry
import dev.popcat19.thorutil.pmd.PmdScroll
import dev.popcat19.thorutil.pmd.PmdSubBackRegistry
import dev.popcat19.thorutil.pmd.PmdTheme
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.features.settingsRegistry
import dev.popcat19.thorutil.pmd.SettingsNav
import dev.popcat19.thorutil.pmd.SettingsNavDir
import dev.popcat19.thorutil.pmd.SettingsNavLevel
import dev.popcat19.thorutil.pmd.SettingsPane
import dev.popcat19.thorutil.pmd.SliderLevel
import dev.popcat19.thorutil.pmd.SliderPrompts
import dev.popcat19.thorutil.features.SettingsHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import kotlin.math.abs

internal inline fun sendStickDpad(dir: SettingsNavDir, send: (action: Int, code: Int) -> Unit) {
    val code = when (dir) {
        SettingsNavDir.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
        SettingsNavDir.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
        SettingsNavDir.UP -> KeyEvent.KEYCODE_DPAD_UP
        SettingsNavDir.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
    }
    send(KeyEvent.ACTION_DOWN, code)
    send(KeyEvent.ACTION_UP, code)
}

class MainActivity : ComponentActivity() {
    private lateinit var originalCallback: Window.Callback
    private val openChangelogSignal = mutableIntStateOf(0)
    private val uiActive = mutableStateOf(false)

    // Stratified gamepad navigation state shared between hardware key/stick callbacks and Compose UI.
    private val navLevel = mutableStateOf(SettingsNavLevel.CARDS)
    private val selectedCard = mutableStateOf(SettingsNav.initialCard(settingsRegistry.visible(false)))
    private val enterCardSignal = mutableIntStateOf(0)
    private val touchEntry = mutableStateOf(false)
    private var activeNavigation: CardNavigation? = null
    private val cardActivation = CardActivation()
    private val exitCardSignal = mutableIntStateOf(0)
    private val subBackRegistry = PmdSubBackRegistry()
    private val quickActionRegistry = PmdQuickActionRegistry()
    private var quickActionDispatch: ((PromptGlyph) -> Boolean)? = null
    private var globalSelectDispatch: (() -> Boolean)? = null
    private var rStickScrollDispatch: ((Float, Float) -> Unit)? = null
    private val repeatHandler = Handler(Looper.getMainLooper())
    private var stickHeldDir: SettingsNavDir? = null
    private var stickRepeatTask: Runnable? = null
    private var rStickX = 0f
    private var rStickY = 0f
    private var rStickTask: Runnable? = null
    private var keyRepeatCode = 0
    private var keyRepeatTask: Runnable? = null
    private var swallowedUpKeyCode = 0

    private var visibleCards: Set<SettingsCardId> = settingsRegistry.visible(false)

    companion object {
        private const val REPEAT_DELAY_MS = NavPolicy.repeatDelayMs
        private const val REPEAT_MS = NavPolicy.repeatIntervalMs
        private const val RSTICK_DEADZONE = 0.25f
        private const val RSTICK_TICK_MS = 16L
    }

    override fun onStart() {
        super.onStart()
        uiActive.value = true
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        DiagLog.log(
            "settings",
            DiagDomain.LAYOUT,
            "window_focus",
            mapOf("hasFocus" to hasFocus, "nav" to navLevel.value.name, "card" to selectedCard.value.name),
        )
        if (!hasFocus) {
            stopKeyRepeat()
            stopStickRepeat()
            stopRStickScroll()
            stickHeldDir = null
            rStickX = 0f
            rStickY = 0f
        }
    }

    override fun onStop() {
        uiActive.value = false
        stopKeyRepeat()
        stopStickRepeat()
        stopRStickScroll()
        stickHeldDir = null
        rStickX = 0f
        rStickY = 0f
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Intercept before focused views without overriding AndroidX's restricted dispatcher.
        originalCallback = window.callback
        window.callback = object : Window.Callback by originalCallback {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean =
                handleSettingsKey(event) || originalCallback.dispatchKeyEvent(event)
        }
        enableEdgeToEdge()
        KeeperService.sync(applicationContext)
        if (intent?.getBooleanExtra(Changelog.EXTRA_OPEN_CHANGELOG, false) == true) {
            openChangelogSignal.intValue++
        }
        val m3SeedHue = PmdColor.m3SeedHue(this)

        visibleCards = settingsRegistry.visible(Prefs.experimentalShell(this))
        setContent {
            val ctx = LocalContext.current
            val baseDensity = LocalDensity.current
            val config = LocalConfiguration.current
            val view = LocalView.current
            val effectiveDensity = remember(baseDensity, config.screenWidthDp, config.screenHeightDp, config.densityDpi) {
                val bounds = runCatching { windowManager.currentWindowMetrics.bounds }.getOrNull()
                val dm = view.resources.displayMetrics
                val wPx = bounds?.width()?.takeIf { it > 0 } ?: dm.widthPixels
                val hPx = bounds?.height()?.takeIf { it > 0 } ?: dm.heightPixels
                val dpi = config.densityDpi.takeIf { it > 0 }
                    ?: dm.densityDpi.takeIf { it > 0 }
                    ?: (baseDensity.density * DisplayMetrics.DENSITY_DEFAULT).toInt()
                PmdDisplayScale.resolveComposeDensity(wPx, hPx, dpi, baseDensity)
            }
            var inheritM3 by remember { mutableStateOf(Prefs.pmdInheritM3Hue(ctx)) }
            var manualHue by remember { mutableIntStateOf(Prefs.pmdHueDeg(ctx)) }
            var dark by remember { mutableStateOf(Prefs.pmdDark(ctx)) }
            var experimentalShell by remember { mutableStateOf(Prefs.experimentalShell(ctx)) }
            val activeCards = remember(experimentalShell) { settingsRegistry.visible(experimentalShell) }
            SideEffect {
                visibleCards = activeCards
                if (selectedCard.value !in activeCards) {
                    selectedCard.value = SettingsNav.initialCard(activeCards)
                    navLevel.value = SettingsNavLevel.CARDS
                }
            }

            val effectiveHue = if (inheritM3 && m3SeedHue != null) m3SeedHue else manualHue
            val palette = remember(effectiveHue, dark) { PmdColor.generate(effectiveHue, dark = dark) }

            CompositionLocalProvider(LocalDensity provides effectiveDensity) {
            PmdTheme(palette) {
                CompositionLocalProvider(
                    LocalPmdSubBack provides subBackRegistry,
                    LocalPmdQuickActions provides quickActionRegistry,
                ) {
                    BackHandler(enabled = navLevel.value == SettingsNavLevel.INSIDE) { backInSettings() }
                    SettingsBentoScreen(
                    openChangelogSignal = openChangelogSignal.intValue,
                    uiActive = uiActive.value,
                    navLevel = navLevel.value,
                    selectedCard = selectedCard.value,
                    visibleCards = activeCards,
                    experimentalShell = experimentalShell,
                    enterCardSignal = enterCardSignal.intValue,
                    touchEntry = touchEntry.value,
                    onBindNavigation = { activeNavigation = it },
                    exitCardSignal = exitCardSignal.intValue,
                    subBackActive = subBackRegistry.hasActive,
                    inDialog = subBackRegistry.inDialog,
                    quickActionRegistry = quickActionRegistry,
                    inheritM3 = inheritM3,
                    m3SeedHue = m3SeedHue,
                    manualHue = manualHue,
                    dark = dark,
                    onSelectCard = { card, enter ->
                        val prevCard = selectedCard.value
                        val prevNav = navLevel.value
                        selectedCard.value = card
                        if (enter) {
                            touchEntry.value = true
                            navLevel.value = SettingsNavLevel.INSIDE
                            enterCardSignal.intValue++
                        } else {
                            navLevel.value = SettingsNavLevel.CARDS
                        }
                        DiagLog.log(
                            "settings",
                            DiagDomain.INPUT,
                            "select_card",
                            mapOf(
                                "from" to prevCard.name,
                                "to" to card.name,
                                "prevNav" to prevNav.name,
                                "nav" to navLevel.value.name,
                                "enter" to enter,
                            ),
                        )
                    },
                    onSelectPane = { pane ->
                        val first = SettingsNav.cardsInPane(pane, activeCards).firstOrNull() ?: return@SettingsBentoScreen
                        drainSubBack()
                        val prevCard = selectedCard.value
                        selectedCard.value = first
                        navLevel.value = SettingsNavLevel.CARDS
                        exitCardSignal.intValue++
                        DiagLog.log(
                            "settings",
                            DiagDomain.INPUT,
                            "select_pane",
                            mapOf("pane" to pane.name, "from" to prevCard.name, "to" to first.name),
                        )
                    },
                    onStepPane = { delta ->
                        drainSubBack()
                        val prevCard = selectedCard.value
                        val nextCard = SettingsNav.stepPane(prevCard, delta, activeCards)
                        selectedCard.value = nextCard
                        if (navLevel.value == SettingsNavLevel.INSIDE) {
                            navLevel.value = SettingsNavLevel.CARDS
                            exitCardSignal.intValue++
                        }
                        DiagLog.log(
                            "settings",
                            DiagDomain.INPUT,
                            "step_pane",
                            mapOf("delta" to delta, "from" to prevCard.name, "to" to nextCard.name),
                        )
                    },
                    onExperimentalShellChange = { enabled ->
                        experimentalShell = enabled
                        Prefs.setExperimentalShell(ctx, enabled)
                    },
                    onSyncExperimentalShell = {
                        experimentalShell = Prefs.experimentalShell(ctx)
                    },
                    onBackAction = { backInSettings() },
                    onExitToCards = {
                        if (navLevel.value == SettingsNavLevel.INSIDE) {
                            drainSubBack()
                            navLevel.value = SettingsNavLevel.CARDS
                            exitCardSignal.intValue++
                        }
                    },
                    onBindQuickDispatch = { focusedDispatch, selectDispatch, rStickDispatch ->
                        quickActionDispatch = focusedDispatch
                        globalSelectDispatch = selectDispatch
                        rStickScrollDispatch = rStickDispatch
                    },
                    onInheritM3Change = { v ->
                        inheritM3 = v
                        Prefs.setPmdInheritM3Hue(ctx, v)
                        assembly.home.refreshThemeIfLive()
                    },
                    onManualHueChange = { h ->
                        manualHue = h
                        Prefs.setPmdHueDeg(ctx, h)
                        assembly.home.refreshThemeIfLive()
                    },
                    onDarkChange = { d ->
                        dark = d
                        Prefs.setPmdDark(ctx, d)
                        assembly.home.refreshThemeIfLive()
                    },
                    onReloadTheme = {
                        inheritM3 = Prefs.pmdInheritM3Hue(ctx)
                        manualHue = Prefs.pmdHueDeg(ctx)
                        dark = Prefs.pmdDark(ctx)
                        assembly.home.refreshThemeIfLive()
                    },
                )
                }
            }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(Changelog.EXTRA_OPEN_CHANGELOG, false)) {
            openChangelogSignal.intValue++
        }
    }

    private fun startKeyRepeat(code: Int, dir: SettingsNavDir) {
        stopKeyRepeat()
        keyRepeatCode = code
        val r = object : Runnable {
            override fun run() {
                if (keyRepeatCode != code || navLevel.value != SettingsNavLevel.CARDS) return stopKeyRepeat()
                selectedCard.value = SettingsNav.stepCard(selectedCard.value, dir, visibleCards, wrap = NavPolicy.repeatWrap)
                repeatHandler.postDelayed(this, REPEAT_MS)
            }
        }
        keyRepeatTask = r
        repeatHandler.postDelayed(r, REPEAT_DELAY_MS)
    }

    private fun stopKeyRepeat() {
        keyRepeatTask?.let { repeatHandler.removeCallbacks(it) }
        keyRepeatTask = null
        keyRepeatCode = 0
    }

    private fun dispatchStickDpad(dir: SettingsNavDir) {
        // Synthetic pairs go straight to the focused control, never back through card navigation.
        sendStickDpad(dir) { action, code -> originalCallback.dispatchKeyEvent(KeyEvent(action, code)) }
    }

    private fun startStickRepeat(dir: SettingsNavDir) {
        stopStickRepeat()
        val r = object : Runnable {
            override fun run() {
                if (stickHeldDir != dir) return stopStickRepeat()
                if (navLevel.value == SettingsNavLevel.CARDS) {
                    selectedCard.value = SettingsNav.stepCard(selectedCard.value, dir, visibleCards, wrap = NavPolicy.repeatWrap)
                } else {
                    dispatchStickDpad(dir)
                }
                repeatHandler.postDelayed(this, REPEAT_MS)
            }
        }
        stickRepeatTask = r
        repeatHandler.postDelayed(r, REPEAT_DELAY_MS)
    }

    private fun backInSettings(): Boolean {
        val slider = activeNavigation?.focused?.slider
        val scope = when {
            slider?.open == true -> slider.level.scope
            subBackRegistry.hasActive -> NavScope.EDITOR
            else -> slider?.level?.scope ?: navLevel.value.scope
        }
        return when (scope.back) {
            NavAction.CLOSE_CARD -> {
                navLevel.value = SettingsNavLevel.CARDS
                exitCardSignal.intValue++
                false
            }
            NavAction.CLOSE_NUMBER, NavAction.CLOSE_SLIDER, NavAction.FINISH -> subBackRegistry.consume()
            else -> false
        }
    }

    private fun drainSubBack() {
        var count = 0
        while (subBackRegistry.consume()) {
            count++
        }
        if (count > 0) {
            DiagLog.log(
                "settings",
                DiagDomain.INPUT,
                "drain_sub_back",
                mapOf("count" to count, "card" to selectedCard.value.name),
            )
        }
    }

    private fun startRStickScroll() {
        if (rStickTask != null) return
        val r = object : Runnable {
            override fun run() {
                if (subBackRegistry.inDialog || !hasWindowFocus() ||
                    (abs(rStickX) < RSTICK_DEADZONE && abs(rStickY) < RSTICK_DEADZONE)
                ) {
                    rStickX = 0f
                    rStickY = 0f
                    stopRStickScroll()
                    return
                }
                rStickScrollDispatch?.invoke(rStickX, rStickY)
                repeatHandler.postDelayed(this, RSTICK_TICK_MS)
            }
        }
        rStickTask = r
        repeatHandler.post(r)
    }

    private fun stopRStickScroll() {
        rStickTask?.let { repeatHandler.removeCallbacks(it) }
        rStickTask = null
    }

    private fun stopStickRepeat() {
        stickRepeatTask?.let { repeatHandler.removeCallbacks(it) }
        stickRepeatTask = null
    }

    private fun handleSettingsKey(event: KeyEvent): Boolean {
        val code = event.keyCode
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val isUp = event.action == KeyEvent.ACTION_UP

        if (isUp && code == keyRepeatCode) stopKeyRepeat()
        if (code == swallowedUpKeyCode && swallowedUpKeyCode != 0) {
            if (isUp) swallowedUpKeyCode = 0
            if (isUp || event.repeatCount > 0) return true
        }

        // Let modal dialogs (ChangelogDialog, AutoLaunch picker) handle keys unobstructed.
        if (subBackRegistry.inDialog) return false

        val intent = Stratified.intent(code)
        if (intent == NavIntent.PREVIOUS || intent == NavIntent.NEXT) {
            if (isDown && event.repeatCount == 0) {
                stopKeyRepeat()
                stopStickRepeat()
                drainSubBack()
                val delta = if (intent == NavIntent.PREVIOUS) -1 else 1
                val prevCard = selectedCard.value
                val nextCard = SettingsNav.stepPane(prevCard, delta, visibleCards)
                selectedCard.value = nextCard
                if (navLevel.value == SettingsNavLevel.INSIDE) {
                    navLevel.value = SettingsNavLevel.CARDS
                    exitCardSignal.intValue++
                }
                DiagLog.log(
                    "settings",
                    DiagDomain.INPUT,
                    "key_pane",
                    mapOf("key" to KeyEvent.keyCodeToString(code), "from" to prevCard.name, "to" to nextCard.name),
                )
            }
            return true
        }

        // B / Escape first backs out of any active text field / numstep editor; only pops INSIDE -> CARDS when none is active.
        // In CARDS mode, consume B / Escape cleanly so an accidental double-B never exits ThorUtil (KEYCODE_BACK still exits).
        if (intent == NavIntent.BACK && code != KeyEvent.KEYCODE_BACK) {
            if (navLevel.value == SettingsNavLevel.INSIDE) {
                if (isDown && event.repeatCount == 0) {
                    stopKeyRepeat()
                    stopStickRepeat()
                    val consumedSub = backInSettings()
                    swallowedUpKeyCode = code
                    DiagLog.log(
                        "settings",
                        DiagDomain.INPUT,
                        "key_back",
                        mapOf(
                            "key" to KeyEvent.keyCodeToString(code),
                            "card" to selectedCard.value.name,
                            "subBack" to consumedSub,
                            "nav" to navLevel.value.name,
                        ),
                    )
                }
            }
            return true
        }

        if (intent == NavIntent.ACTIVATE && KeyEvent.isGamepadButton(code) && (isDown || isUp)) {
            if (cardActivation.handle(isDown, event.repeatCount, navLevel.value == SettingsNavLevel.INSIDE,
                    subBackRegistry.hasActive, activeNavigation)) return true
            if (subBackRegistry.hasActive && NavScope.EDITOR.activate == NavAction.FINISH) {
                if (isDown && event.repeatCount == 0) {
                    swallowedUpKeyCode = code
                    backInSettings()
                }
                return true
            }
        }

        // Focused-card quick actions (X / Y / Start) & global Select dispatch directly without leaking unbalanced UP/DOWN events.
        if (!subBackRegistry.hasActive) {
            val quickGlyph = when {
                intent == NavIntent.QUICK -> PromptGlyph.X
                intent == NavIntent.EXPAND -> PromptGlyph.Y
                code == KeyEvent.KEYCODE_BUTTON_START -> PromptGlyph.START
                else -> null
            }
            if (quickGlyph != null) {
                if (isDown && event.repeatCount == 0) {
                    val handled = quickActionDispatch?.invoke(quickGlyph) ?: false
                    DiagLog.log(
                        "settings",
                        DiagDomain.INPUT,
                        "quick_action",
                        mapOf(
                            "glyph" to quickGlyph.name,
                            "card" to selectedCard.value.name,
                            "nav" to navLevel.value.name,
                            "handled" to handled,
                        ),
                    )
                }
                return true
            }
            if (code == KeyEvent.KEYCODE_BUTTON_SELECT) {
                if (isDown && event.repeatCount == 0) {
                    val handled = globalSelectDispatch?.invoke() ?: false
                    DiagLog.log(
                        "settings",
                        DiagDomain.INPUT,
                        "global_select",
                        mapOf("card" to selectedCard.value.name, "handled" to handled),
                    )
                }
                return true
            }
        }

        if (navLevel.value == SettingsNavLevel.CARDS) {
            val dir = Stratified.direction(code)
            if (dir != null) {
                if (isDown && event.repeatCount == 0) {
                    val prev = selectedCard.value
                    val next = SettingsNav.stepCard(prev, dir, visibleCards)
                    selectedCard.value = next
                    startKeyRepeat(code, dir)
                    DiagLog.log(
                        "settings",
                        DiagDomain.INPUT,
                        "step_card",
                        mapOf("src" to "dpad", "dir" to dir.name, "from" to prev.name, "to" to next.name),
                    )
                }
                return true
            }
            if (NavScope.CARDS.action(intent, selectedCard.value in visibleCards) == NavAction.ENTER) {
                if (isDown && event.repeatCount == 0) {
                    stopKeyRepeat()
                    stopStickRepeat()
                    touchEntry.value = false
                    navLevel.value = SettingsNavLevel.INSIDE
                    enterCardSignal.intValue++
                    swallowedUpKeyCode = code
                    DiagLog.log(
                        "settings",
                        DiagDomain.INPUT,
                        "enter_card",
                        mapOf("key" to KeyEvent.keyCodeToString(code), "card" to selectedCard.value.name),
                    )
                }
                return true
            }
        }

        return false
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val isPad = (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            (event.source and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD
        if (!isPad || event.action != MotionEvent.ACTION_MOVE) {
            return super.onGenericMotionEvent(event)
        }
        if (subBackRegistry.inDialog) {
            stopRStickScroll()
            rStickX = 0f
            rStickY = 0f
            return super.onGenericMotionEvent(event)
        }

        // Right stick passively scrolls the active pane vertically (AXIS_RZ) or the pane strip horizontally (AXIS_Z)
        // without disturbing card or control focus.
        if ((event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
            val rx = event.getAxisValue(MotionEvent.AXIS_Z)
            val rz = event.getAxisValue(MotionEvent.AXIS_RZ)
            rStickX = if (abs(rx) >= RSTICK_DEADZONE) rx else 0f
            rStickY = if (abs(rz) >= RSTICK_DEADZONE) rz else 0f
            if (rStickX != 0f || rStickY != 0f) startRStickScroll() else stopRStickScroll()
        }

        val dir = SettingsNav.resolveStickDir(
            hx = event.getAxisValue(MotionEvent.AXIS_HAT_X),
            hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y),
            lx = event.getAxisValue(MotionEvent.AXIS_X),
            ly = event.getAxisValue(MotionEvent.AXIS_Y),
            prev = stickHeldDir,
        )
        if (dir == stickHeldDir) return true
        stopStickRepeat()
        stickHeldDir = dir
        if (dir != null) {
            if (navLevel.value == SettingsNavLevel.CARDS) {
                selectedCard.value = SettingsNav.stepCard(selectedCard.value, dir, visibleCards)
            } else {
                dispatchStickDpad(dir)
            }
            startStickRepeat(dir)
        }
        return true
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
private fun SettingsBentoScreen(
    openChangelogSignal: Int,
    uiActive: Boolean,
    navLevel: SettingsNavLevel,
    selectedCard: SettingsCardId,
    visibleCards: Set<SettingsCardId>,
    experimentalShell: Boolean,
    enterCardSignal: Int,
    touchEntry: Boolean,
    onBindNavigation: (CardNavigation?) -> Unit,
    exitCardSignal: Int,
    subBackActive: Boolean,
    inDialog: Boolean,
    quickActionRegistry: PmdQuickActionRegistry,
    inheritM3: Boolean,
    m3SeedHue: Int?,
    manualHue: Int,
    dark: Boolean,
    onSelectCard: (SettingsCardId, Boolean) -> Unit,
    onSelectPane: (SettingsPane) -> Unit,
    onStepPane: (Int) -> Unit,
    onExperimentalShellChange: (Boolean) -> Unit,
    onSyncExperimentalShell: () -> Unit,
    onBackAction: () -> Unit,
    onExitToCards: () -> Unit,
    onBindQuickDispatch: (((PromptGlyph) -> Boolean), (() -> Boolean), ((Float, Float) -> Unit)) -> Unit,
    onInheritM3Change: (Boolean) -> Unit,
    onManualHueChange: (Int) -> Unit,
    onDarkChange: (Boolean) -> Unit,
    onReloadTheme: () -> Unit,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val p = LocalPmdPalette.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val stripScroll = rememberScrollState()
    val rootFocusRequester = remember { FocusRequester() }

    var backend by remember { mutableStateOf(Priv.Backend.NONE) }
    var tick by remember { mutableIntStateOf(0) }
    var prefsEpoch by remember { mutableIntStateOf(0) }
    val profileState = remember(prefsEpoch) { Prefs.profileState(ctx) }
    var showProfile by remember { mutableStateOf(profileState == ProfileState.PENDING) }
    var showChangelog by remember { mutableStateOf(false) }
    var showAllChangelog by remember { mutableStateOf(false) }
    var cardHasFocus by remember(selectedCard, navLevel) { mutableStateOf(false) }
    var cardRefocusSignal by remember { mutableIntStateOf(0) }
    val exportPicked = remember { mutableStateListOf(*Export.Section.entries.toTypedArray()) }

    DisposableEffect(ctx) {
        val sp = Prefs.prefs(ctx)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            prefsEpoch++
            onSyncExperimentalShell()
        }
        sp.registerOnSharedPreferenceChangeListener(listener)
        onDispose { sp.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val pending = remember(prefsEpoch) { Changelog.pending(ctx) }
    val paneOffsets = remember { mutableMapOf<SettingsPane, Int>() }
    val paneWidths = remember { mutableMapOf<SettingsPane, Int>() }
    var stripViewportWidth by remember { mutableIntStateOf(0) }
    val panes = remember(visibleCards) { SettingsNav.availablePanes(visibleCards) }
    val paneScrolls = remember { SettingsNav.availablePanes(settingsRegistry.cards.toSet()).associateWith { androidx.compose.foundation.ScrollState(0) } }
    val inside = navLevel == SettingsNavLevel.INSIDE
    val navigation = remember(selectedCard, navLevel, enterCardSignal) { CardNavigation(touchEntry) }
    val slider = navigation.focused?.slider?.takeIf { inside && !inDialog && (!subBackActive || it.open) }
    SideEffect { onBindNavigation(navigation.takeIf { inside && !inDialog }) }
    val cardRequesters = remember { settingsRegistry.cards.associateWith { FocusRequester() } }
    val paneInset = NavPolicy.cardMargin.dp
    val paneInsetPx = with(density) { paneInset.roundToPx() }
    val lookaheadPadPx = with(density) { NavPolicy.focusMargin.dp.toPx() }
    val noOpBringIntoViewSpec = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
        }
    }

    val host = remember(
        ctx, backend, pending.size, inheritM3, m3SeedHue, manualHue, dark,
        prefsEpoch, uiActive, experimentalShell,
    ) {
        SettingsHost(
            services = assembly.host,
            context = ctx,
            prefsEpoch = prefsEpoch,
            uiActive = uiActive,
            experimentalShell = experimentalShell,
            exportPicked = exportPicked,
            onReviewProfile = { showProfile = true },
            onExperimentalShellChange = onExperimentalShellChange,
            onImported = {
                prefsEpoch++
                onSyncExperimentalShell()
                onReloadTheme()
            },
            backend = backend,
            pendingCount = pending.size,
            inheritM3 = inheritM3,
            m3SeedHue = m3SeedHue,
            manualHue = manualHue,
            dark = dark,
            onBumpPrefs = { prefsEpoch++ },
            onRequestShizuku = {
                runCatching { if (Shizuku.pingBinder()) Shizuku.requestPermission(1) }
                scope.launch { delay(1500); tick++ }
            },
            onRecheckPriv = { Priv.recheck(); tick++ },
            onOpenChangelog = { all ->
                showAllChangelog = all
                showChangelog = true
            },
            onDismissPending = {
                Changelog.markSeen(ctx, pending)
                prefsEpoch++
            },
            onInheritM3Change = onInheritM3Change,
            onManualHueChange = onManualHueChange,
            onDarkChange = onDarkChange,
        )
    }

    val liveCardActions = if (navLevel == SettingsNavLevel.INSIDE) {
        quickActionRegistry.forCard(selectedCard)
    } else {
        emptyList()
    }
    val focusedQuickActions: List<PmdQuickAction> = remember(selectedCard, navLevel, liveCardActions, host, prefsEpoch) {
        liveCardActions.ifEmpty { settingsRegistry[selectedCard].actions(host) }
    }

    SideEffect {
        onBindQuickDispatch(
            { glyph ->
                val action = focusedQuickActions.firstOrNull { it.glyph == glyph && it.enabled } ?: return@onBindQuickDispatch false
                action.onTrigger()
                true
            },
            {
                showAllChangelog = pending.isEmpty()
                showChangelog = true
                true
            },
            { rx, rz ->
                fun stickDeltaPx(axis: Float): Int {
                    val mag = ((abs(axis) - 0.25f) / 0.75f).coerceIn(0f, 1f)
                    if (mag <= 0f) return 0
                    val sign = if (axis < 0f) -1f else 1f
                    val raw = (sign * mag * mag * 20f * density.density).toInt()
                    return if (raw == 0) (if (axis < 0f) -1 else 1) else raw
                }
                if (abs(rx) > abs(rz)) {
                    val delta = stickDeltaPx(rx)
                    if (delta != 0) {
                        val target = (stripScroll.value + delta).coerceIn(0, stripScroll.maxValue)
                        if (target != stripScroll.value) {
                            scope.launch { stripScroll.scrollTo(target) }
                        }
                    }
                } else {
                    val paneScroll = paneScrolls[selectedCard.pane]
                    val delta = stickDeltaPx(rz)
                    if (paneScroll != null && delta != 0) {
                        val target = (paneScroll.value + delta).coerceIn(0, paneScroll.maxValue)
                        if (target != paneScroll.value) {
                            scope.launch { paneScroll.scrollTo(target) }
                        }
                    }
                }
            },
        )
    }

    LaunchedEffect(openChangelogSignal) {
        if (openChangelogSignal > 0) {
            showAllChangelog = pending.isEmpty()
            showChangelog = true
        }
    }

    LaunchedEffect(tick) {
        backend = withContext(Dispatchers.IO) {
            Priv.backend(probeRoot = tick > 0 || Prefs.legacyDefaults(ctx))
        }
    }

    // Large viewport/scroll transitions animate smoothly for spatial continuity when OS animations are enabled;
    // micro-interactions (hover, focus, press, toggles, theme) stay immediate.
    // Separate horizontal (pane) and vertical (card) effects so quick presses never block or cancel the other axis.
    val allowMotion = remember(uiActive) {
        runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
    }
    LaunchedEffect(panes, selectedCard.pane, stripScroll.maxValue, stripViewportWidth) {
        withFrameNanos {}
        val idx = panes.indexOf(selectedCard.pane).coerceAtLeast(0)
        val colX = paneOffsets[selectedCard.pane] ?: 0
        val colW = paneWidths[selectedCard.pane] ?: 0
        val targetX = PmdScroll.lookaheadTarget(
            index = idx,
            count = panes.size,
            itemStart = colX,
            itemSize = colW,
            viewportSize = stripViewportWidth,
            currentScroll = stripScroll.value,
            maxScroll = stripScroll.maxValue,
            margin = lookaheadPadPx.toInt(),
        )
        if (stripScroll.value == targetX) return@LaunchedEffect
        DiagLog.log(
            "settings",
            DiagDomain.LAYOUT,
            "strip_scroll",
            mapOf(
                "pane" to selectedCard.pane.name,
                "from" to stripScroll.value,
                "to" to targetX,
                "max" to stripScroll.maxValue,
                "vp" to stripViewportWidth,
            ),
        )
        if (allowMotion) stripScroll.animateScrollTo(targetX, tween(durationMillis = 180))
        else stripScroll.scrollTo(targetX)
    }
    val selectedPaneCards = SettingsNav.cardsInPane(selectedCard.pane, visibleCards)
    RevealSettingsCard(
        navigation, paneScrolls.getValue(selectedCard.pane), selectedPaneCards.indexOf(selectedCard),
        selectedPaneCards.size, inside, inDialog, allowMotion,
    )

    // Entering a card or recovering after a focused child disables/unmounts/loads asynchronously:
    // waits one frame for controls to settle, then places focus on the first focusable child inside the card.
    LaunchedEffect(enterCardSignal, cardRefocusSignal, navLevel, selectedCard, cardHasFocus, subBackActive, inDialog) {
        if (navLevel != SettingsNavLevel.INSIDE || subBackActive || inDialog) return@LaunchedEffect
        if (!cardHasFocus || enterCardSignal > 0 || cardRefocusSignal > 0) {
            withFrameNanos {}
            if (navLevel == SettingsNavLevel.INSIDE && !cardHasFocus && !subBackActive && !inDialog) {
                runCatching {
                    cardRequesters[selectedCard]?.requestFocus()
                    focusManager.moveFocus(FocusDirection.Enter)
                }
            }
        }
    }

    // Leaving a card (or starting in CARDS mode) parks focus on the non-visual root sink so Android
    // never bounces focus back to a nested card control in non-touch gamepad mode.
    LaunchedEffect(navLevel, exitCardSignal) {
        if (navLevel == SettingsNavLevel.CARDS) {
            cardHasFocus = false
            focusManager.clearFocus(force = true)
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.base00)
            .focusRequester(rootFocusRequester)
            .focusable()
            .clickable(
                enabled = navLevel == SettingsNavLevel.INSIDE,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onExitToCards,
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(PmdDimen.space0md),
        verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
    ) {
        // Top PMD flat navbar: title, surfaceless priv status (critical border only when missing), pane pills, surfaceless hue readout.
        val navScroll = rememberScrollState()
        val navTabOffsets = remember { mutableMapOf<SettingsPane, Int>() }
        val navTabWidths = remember { mutableMapOf<SettingsPane, Int>() }
        var navViewportW by remember { mutableIntStateOf(0) }
        LaunchedEffect(panes, selectedCard.pane, navScroll.maxValue, navViewportW) {
            withFrameNanos {}
            val idx = panes.indexOf(selectedCard.pane).coerceAtLeast(0)
            val tabX = navTabOffsets[selectedCard.pane] ?: 0
            val tabW = navTabWidths[selectedCard.pane] ?: 0
            val target = PmdScroll.lookaheadTarget(
                index = idx,
                count = panes.size,
                itemStart = tabX,
                itemSize = tabW,
                viewportSize = navViewportW,
                currentScroll = navScroll.value,
                maxScroll = navScroll.maxValue,
                margin = lookaheadPadPx.toInt(),
            )
            if (navScroll.value != target) {
                if (allowMotion) navScroll.animateScrollTo(target, tween(durationMillis = 150))
                else navScroll.scrollTo(target)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(PmdDimen.radius0xl))
                .background(p.base01)
                .padding(horizontal = PmdDimen.space0md, vertical = PmdDimen.space0sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            Text("ThorUtil", style = MaterialTheme.typography.titleMedium)
            PmdBadge(
                text = when (backend) {
                    Priv.Backend.SHIZUKU -> "SHIZUKU"
                    Priv.Backend.ROOT -> "ROOT"
                    Priv.Backend.NONE -> "NO PRIV"
                },
                critical = backend == Priv.Backend.NONE,
                surface = false,
            )
            if (pending.isNotEmpty()) {
                PmdButton(
                    text = "${pending.size} new",
                    style = PmdButtonStyle.CTA,
                    modifier = Modifier.focusProperties { canFocus = false },
                    onClick = {
                        showAllChangelog = false
                        showChangelog = true
                    },
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .onSizeChanged { navViewportW = it.width }
                    .horizontalScroll(navScroll),
                horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                panes.forEach { pane ->
                    PmdButton(
                        text = pane.title,
                        selected = selectedCard.pane == pane,
                        modifier = Modifier
                            .focusProperties { canFocus = false }
                            .onGloballyPositioned { coords ->
                                navTabOffsets[pane] = coords.positionInParent().x.toInt()
                                navTabWidths[pane] = coords.size.width
                            },
                        onClick = { onSelectPane(pane) },
                    )
                }
            }
            PmdBadge(text = "${p.hue}°", surface = false)
        }

        // Niri-style asymmetric horizontal bento strip: each column sizes to content density
        // (wide 408dp / medium 344dp / narrow 296dp on >= 960dp, collapsing cleanly on compact screens).
        // The strip and pane each own their scroll. Compose focus must not race either reveal.
        CompositionLocalProvider(LocalBringIntoViewSpec provides noOpBringIntoViewSpec) {
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val stripMaxWidthDp = maxWidth.value

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { stripViewportWidth = it.width }
                    .horizontalScroll(stripScroll),
                horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0lg),
            ) {
                panes.forEach { pane ->
                    val paneWidth = SettingsNav.resolvePaneWidth(pane, stripMaxWidthDp).dp
                    val vScroll = paneScrolls.getValue(pane)
                    Column(
                        modifier = Modifier
                            .width(paneWidth)
                            .fillMaxHeight()
                            .onGloballyPositioned { coords ->
                                paneOffsets[pane] = coords.positionInParent().x.toInt()
                                paneWidths[pane] = coords.size.width
                            },
                        verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                    ) {
                        val paneCards = SettingsNav.cardsInPane(pane, visibleCards)
                        val paneTotal = paneCards.size
                        val paneCurrent = if (selectedCard.pane == pane) {
                            (paneCards.indexOf(selectedCard).coerceAtLeast(0)) + 1
                        } else {
                            1
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = PmdDimen.space0sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                        ) {
                            Text(
                                pane.title.uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selectedCard.pane == pane) p.base06 else p.base04,
                                modifier = Modifier.weight(1f),
                            )
                            PmdBadge("$paneCurrent/$paneTotal")
                        }

                        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(vScroll)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = paneInset),
                            verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                        ) {
                            paneCards.forEach { cardId ->
                                val isSelected = selectedCard == cardId
                                val cardFocus = when {
                                    isSelected && navLevel == SettingsNavLevel.INSIDE -> PmdCardFocus.CARD_ACTIVE
                                    isSelected -> PmdCardFocus.CARD_SELECTED
                                    else -> PmdCardFocus.NONE
                                }
                                val allowInnerFocus = navLevel == SettingsNavLevel.INSIDE && isSelected
                                val requester = cardRequesters.getValue(cardId)

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (isSelected) Modifier.onGloballyPositioned {
                                            navigation.placeCard(it, paneInsetPx)
                                        } else Modifier)
                                        .focusRequester(requester)
                                        .onFocusChanged { state ->
                                            if (allowInnerFocus) cardHasFocus = state.hasFocus
                                        }
                                        .focusProperties {
                                            enter = { if (allowInnerFocus) FocusRequester.Default else FocusRequester.Cancel }
                                            exit = { if (allowInnerFocus) FocusRequester.Cancel else FocusRequester.Default }
                                        }
                                        .focusGroup(),
                                ) {
                                    CompositionLocalProvider(
                                        LocalPmdAllowFocus provides allowInnerFocus,
                                        LocalCardNavigation provides navigation.takeIf { allowInnerFocus },
                                        LocalPmdCardRefocus provides { cardRefocusSignal++ },
                                    ) {
                                        PmdBentoCard(
                                            focusState = cardFocus,
                                            onSelectCard = {
                                                if (isSelected && navLevel == SettingsNavLevel.INSIDE) {
                                                    onExitToCards()
                                                } else {
                                                    onSelectCard(cardId, true)
                                                }
                                            },
                                        ) {
                                            if (allowInnerFocus) {
                                                settingsRegistry[cardId].content(host)
                                            } else {
                                                PmdCollapsedCardBody(
                                                    summary = remember(cardId, host) {
                                                        androidx.compose.runtime.derivedStateOf { settingsRegistry[cardId].summary(host) }
                                                    }.value,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
        }

        // Unified bottom glyph bar: focused card title + nav/quick actions + right-aligned global navigation.
        PmdPromptBar(
            focusTitle = when (slider?.level) {
                SliderLevel.RAIL -> "Rail"
                SliderLevel.NUMBER -> "Number"
                else -> selectedCard.title
            },
            focusedNav = {
                if (navLevel == SettingsNavLevel.CARDS) {
                    PmdPromptChip(
                        glyph = Stratified.glyph(NavIntent.ACTIVATE),
                        label = NavScope.CARDS.activate.label,
                        enabled = NavScope.CARDS.action(NavIntent.ACTIVATE, selectedCard in visibleCards) == NavAction.ENTER,
                        onClick = { onSelectCard(selectedCard, true) },
                    )
                } else if (slider != null) {
                    SliderPrompts(slider, { navigation.select() }, onBackAction)
                } else {
                    PmdPromptChip(
                        glyph = Stratified.glyph(NavIntent.ACTIVATE),
                        label = if (subBackActive) NavScope.EDITOR.activate.label else NavScope.INSIDE.activate.label,
                        enabled = !inDialog && (subBackActive || navigation.focused?.select != null),
                        onClick = { if (subBackActive) onBackAction() else navigation.select() },
                    )
                    PmdPromptChip(
                        glyph = Stratified.glyph(NavIntent.BACK),
                        label = if (subBackActive) NavScope.EDITOR.back.label else NavScope.INSIDE.back.label,
                        onClick = onBackAction,
                    )
                }
            },
            focusedActions = if (slider?.open == true) emptyList() else focusedQuickActions,
            global = {
                PmdPromptChip(
                    glyph = PromptGlyph.L1R1,
                    label = "Pane",
                    onClick = { onStepPane(1) },
                )
                PmdPromptChip(
                    glyph = PromptGlyph.SELECT,
                    label = if (pending.isNotEmpty()) "${pending.size} new" else "Changes",
                    onClick = {
                        showAllChangelog = pending.isEmpty()
                        showChangelog = true
                    },
                )
            },
        )
    }

    if (showProfile) {
        ProfileDialog(
            state = profileState,
            onDismiss = {
                Prefs.updateProfile(ctx, ProfileAction.NOT_NOW)
                showProfile = false
            },
            onAction = { action ->
                Prefs.updateProfile(ctx, action)
                showProfile = false
            },
        )
    } else if (showChangelog) {
        val items = if (showAllChangelog || pending.isEmpty()) Changelog.changes else pending
        ChangelogDialog(
            ctx = ctx,
            items = items,
            title = if (showAllChangelog || pending.isEmpty()) "Preference changelog" else "New preference options",
            onDismiss = {
                showChangelog = false
                prefsEpoch++
            },
            onApplied = {
                showChangelog = false
                prefsEpoch++
            },
        )
    }
}
