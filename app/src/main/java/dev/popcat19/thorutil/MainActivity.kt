package dev.popcat19.thorutil

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.features.assembly
import dev.popcat19.thorutil.features.settingsRegistry
import dev.popcat19.thorutil.pmd.CardActivation
import dev.popcat19.thorutil.pmd.CardNavigation
import dev.popcat19.thorutil.pmd.LocalPmdQuickActions
import dev.popcat19.thorutil.pmd.LocalPmdSubBack
import dev.popcat19.thorutil.pmd.LocalPromptPress
import dev.popcat19.thorutil.pmd.NavAction
import dev.popcat19.thorutil.pmd.NavIntent
import dev.popcat19.thorutil.pmd.NavPolicy
import dev.popcat19.thorutil.pmd.NavScope
import dev.popcat19.thorutil.pmd.PmdColor
import dev.popcat19.thorutil.pmd.PmdDisplayScale
import dev.popcat19.thorutil.pmd.PmdQuickActionRegistry
import dev.popcat19.thorutil.pmd.PmdSubBackRegistry
import dev.popcat19.thorutil.pmd.PmdTheme
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.pmd.PromptPress
import dev.popcat19.thorutil.pmd.SettingsNav
import dev.popcat19.thorutil.pmd.SettingsNavDir
import dev.popcat19.thorutil.pmd.SettingsNavLevel
import dev.popcat19.thorutil.pmd.Stratified
import dev.popcat19.thorutil.pmd.WatchPromptWindow
import dev.popcat19.thorutil.pmd.action
import dev.popcat19.thorutil.pmd.scope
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
    private var layout = settingsRegistry.visible(false)
    private val selectedCard = mutableStateOf(layout.first)
    private val hasSelection = mutableStateOf(false)
    private val enterCardSignal = mutableIntStateOf(0)
    private val touchEntry = mutableStateOf(false)
    private var activeNavigation: CardNavigation? = null
    private val cardActivation = CardActivation()
    private val promptPress = PromptPress()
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
        promptPress.clear()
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

        layout = settingsRegistry.visible(Prefs.experimentalShell(this))
        selectedCard.value = layout.first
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
            val active = settingsRegistry.visible(experimentalShell)
            val cursor = selectedCard.value.takeIf { it in active.cards } ?: active.first
            SideEffect {
                layout = active
                if (selectedCard.value != cursor) {
                    selectedCard.value = cursor
                    hasSelection.value = false
                    navLevel.value = SettingsNavLevel.CARDS
                }
            }

            val effectiveHue = if (inheritM3 && m3SeedHue != null) m3SeedHue else manualHue
            val palette = remember(effectiveHue, dark) { PmdColor.generate(effectiveHue, dark = dark) }

            CompositionLocalProvider(LocalDensity provides effectiveDensity) {
                PmdTheme(palette) {
                    WatchPromptWindow(promptPress)
                    CompositionLocalProvider(
                        LocalPmdSubBack provides subBackRegistry,
                        LocalPmdQuickActions provides quickActionRegistry,
                        LocalPromptPress provides promptPress,
                    ) {
                        BackHandler(enabled = navLevel.value == SettingsNavLevel.INSIDE) { backInSettings() }
                        SettingsBentoScreen(
                            openChangelogSignal = openChangelogSignal.intValue,
                            uiActive = uiActive.value,
                            navLevel = if (cursor == selectedCard.value) navLevel.value else SettingsNavLevel.CARDS,
                            selectedCard = cursor,
                            layout = active,
                            selected = hasSelection.value && cursor == selectedCard.value,
                            experimentalShell = experimentalShell,
                            enterCardSignal = enterCardSignal.intValue,
                            touchEntry = touchEntry.value,
                            onBindNavigation = { activeNavigation = it },
                            subBackActive = subBackRegistry.hasActive,
                            inDialog = subBackRegistry.inDialog,
                            quickActionRegistry = quickActionRegistry,
                            inheritM3 = inheritM3,
                            m3SeedHue = m3SeedHue,
                            manualHue = manualHue,
                            dark = dark,
                            onOpen = { card ->
                                drainSubBack()
                                val prevCard = selectedCard.value
                                val prevNav = navLevel.value
                                selectedCard.value = card
                                hasSelection.value = true
                                touchEntry.value = true
                                navLevel.value = SettingsNavLevel.INSIDE
                                enterCardSignal.intValue++
                                DiagLog.log(
                                    "settings",
                                    DiagDomain.INPUT,
                                    "select_card",
                                    mapOf(
                                        "from" to prevCard.name,
                                        "to" to card.name,
                                        "prevNav" to prevNav.name,
                                        "nav" to navLevel.value.name,
                                        "enter" to true,
                                    ),
                                )
                            },
                            onSelectPane = { pane ->
                                val first = active.section(pane).cards.first()
                                drainSubBack()
                                val prevCard = selectedCard.value
                                selectedCard.value = first
                                hasSelection.value = true
                                navLevel.value = SettingsNavLevel.CARDS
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
                                val nextCard = active.stepPane(prevCard, delta)
                                selectedCard.value = nextCard
                                hasSelection.value = true
                                if (navLevel.value == SettingsNavLevel.INSIDE) {
                                    navLevel.value = SettingsNavLevel.CARDS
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
                selectedCard.value = layout.stepCard(selectedCard.value, dir, wrap = NavPolicy.repeatWrap)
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
                    selectedCard.value = layout.stepCard(selectedCard.value, dir, wrap = NavPolicy.repeatWrap)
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
            NavAction.DESELECT -> {
                selectedCard.value = layout.section(selectedCard.value.pane).cards.first()
                hasSelection.value = false
                true
            }
            NavAction.CLOSE_CARD -> {
                navLevel.value = SettingsNavLevel.CARDS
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

        promptPress.observe(event)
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
                val nextCard = layout.stepPane(prevCard, delta)
                selectedCard.value = nextCard
                hasSelection.value = true
                if (navLevel.value == SettingsNavLevel.INSIDE) {
                    navLevel.value = SettingsNavLevel.CARDS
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
            if (navLevel.value == SettingsNavLevel.INSIDE || hasSelection.value) {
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
                    val next = layout.browse(prev, hasSelection.value, dir)
                    hasSelection.value = true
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
            if (NavScope.CARDS.action(intent, selectedCard.value in layout.cards) == NavAction.ENTER) {
                if (isDown && event.repeatCount == 0) {
                    stopKeyRepeat()
                    stopStickRepeat()
                    hasSelection.value = true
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
                selectedCard.value = layout.browse(selectedCard.value, hasSelection.value, dir)
                hasSelection.value = true
            } else {
                dispatchStickDpad(dir)
            }
            startStickRepeat(dir)
        }
        return true
    }
}
