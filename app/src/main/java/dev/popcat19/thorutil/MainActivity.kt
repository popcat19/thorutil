package dev.popcat19.thorutil

import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.ayn.AynCard
import dev.popcat19.thorutil.diag.DiagCard
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.feedback.FeedbackCard
import dev.popcat19.thorutil.launcher.LauncherActivity
import dev.popcat19.thorutil.launcher.LauncherCard
import dev.popcat19.thorutil.pmd.LocalPmdAllowFocus
import dev.popcat19.thorutil.pmd.LocalPmdCardRefocus
import dev.popcat19.thorutil.pmd.LocalPmdControlTarget
import dev.popcat19.thorutil.pmd.LocalPmdFocusedControl
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.LocalPmdQuickActions
import dev.popcat19.thorutil.pmd.LocalPmdSubBack
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdBentoCard
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardFocus
import dev.popcat19.thorutil.pmd.PmdCollapsedCardBody
import dev.popcat19.thorutil.pmd.PmdColor
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdControlAction
import dev.popcat19.thorutil.pmd.PmdControlActivation
import dev.popcat19.thorutil.pmd.PmdDockEntry
import dev.popcat19.thorutil.pmd.PmdDisplayScale
import dev.popcat19.thorutil.pmd.PmdFocusedControl
import dev.popcat19.thorutil.pmd.PmdPromptBar
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PmdQuickActionRegistry
import dev.popcat19.thorutil.pmd.PmdScroll
import dev.popcat19.thorutil.pmd.PmdSubBackRegistry
import dev.popcat19.thorutil.pmd.PmdTheme
import dev.popcat19.thorutil.pmd.PmdThemeCard
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.pmd.SettingsCardSummaries
import dev.popcat19.thorutil.pmd.SettingsDockAction
import dev.popcat19.thorutil.pmd.SettingsNav
import dev.popcat19.thorutil.pmd.SettingsNavDir
import dev.popcat19.thorutil.pmd.SettingsNavLevel
import dev.popcat19.thorutil.pmd.SettingsPane
import dev.popcat19.thorutil.pmd.SettingsSummaryDeps
import dev.popcat19.thorutil.recents.RecentsCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import dev.popcat19.thorutil.pmd.pmdControlTargetSize
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    private val openChangelogSignal = mutableIntStateOf(0)
    private val uiActive = mutableStateOf(false)

    // Stratified gamepad navigation state shared between hardware key/stick callbacks and Compose UI.
    private val navLevel = mutableStateOf(SettingsNavLevel.CARDS)
    private val selectedCard = mutableStateOf(SettingsCardId.PRIVILEGE)
    private val enterCardSignal = mutableIntStateOf(0)
    private val exitCardSignal = mutableIntStateOf(0)
    private val subBackRegistry = PmdSubBackRegistry()
    private val quickActionRegistry = PmdQuickActionRegistry()
    private val focusedControl = PmdFocusedControl()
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

    private var visibleCards: Set<SettingsCardId> = SettingsNav.visibleCards(false)

    companion object {
        private const val REPEAT_DELAY_MS = 280L
        private const val REPEAT_MS = 90L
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
            focusedControl.resetPress()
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
        focusedControl.resetPress()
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
        enableEdgeToEdge()
        KeeperService.sync(applicationContext)
        if (intent?.getBooleanExtra(Changelog.EXTRA_OPEN_CHANGELOG, false) == true) {
            openChangelogSignal.intValue++
        }
        val m3SeedHue = PmdColor.m3SeedHue(this) ?: runCatching {
            val primary = dynamicDarkColorScheme(this).primary
            PmdColor.argbToOklchHue(primary.toArgb())
        }.getOrNull()

        visibleCards = SettingsNav.visibleCards(Prefs.experimentalShell(this))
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
            val activeCards = remember(experimentalShell) { SettingsNav.visibleCards(experimentalShell) }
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
                    BackHandler(enabled = navLevel.value == SettingsNavLevel.INSIDE) {
                        focusedControl.cancelPress()
                        if (!subBackRegistry.consume()) {
                            navLevel.value = SettingsNavLevel.CARDS
                            exitCardSignal.intValue++
                        }
                    }
                    SettingsBentoScreen(
                    openChangelogSignal = openChangelogSignal.intValue,
                    uiActive = uiActive.value,
                    navLevel = navLevel.value,
                    selectedCard = selectedCard.value,
                    visibleCards = activeCards,
                    experimentalShell = experimentalShell,
                    enterCardSignal = enterCardSignal.intValue,
                    exitCardSignal = exitCardSignal.intValue,
                    subBackActive = subBackRegistry.hasActive,
                    inDialog = subBackRegistry.inDialog,
                    quickActionRegistry = quickActionRegistry,
                    focusedControl = focusedControl,
                    onActivateControl = ::activateSettingsControl,
                    inheritM3 = inheritM3,
                    m3SeedHue = m3SeedHue,
                    manualHue = manualHue,
                    dark = dark,
                    onSelectCard = { card, enter ->
                        val prevCard = selectedCard.value
                        val prevNav = navLevel.value
                        selectedCard.value = card
                        if (enter) {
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
                    onBackAction = {
                        if (navLevel.value == SettingsNavLevel.INSIDE) {
                            focusedControl.cancelPress()
                            if (!subBackRegistry.consume()) {
                                navLevel.value = SettingsNavLevel.CARDS
                                exitCardSignal.intValue++
                            }
                        }
                    },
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
                        LauncherActivity.refreshThemeIfLive()
                    },
                    onManualHueChange = { h ->
                        manualHue = h
                        Prefs.setPmdHueDeg(ctx, h)
                        LauncherActivity.refreshThemeIfLive()
                    },
                    onDarkChange = { d ->
                        dark = d
                        Prefs.setPmdDark(ctx, d)
                        LauncherActivity.refreshThemeIfLive()
                    },
                    onReloadTheme = {
                        inheritM3 = Prefs.pmdInheritM3Hue(ctx)
                        manualHue = Prefs.pmdHueDeg(ctx)
                        dark = Prefs.pmdDark(ctx)
                        LauncherActivity.refreshThemeIfLive()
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
                selectedCard.value = SettingsNav.stepCard(selectedCard.value, dir, visibleCards, wrap = false)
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
        val code = when (dir) {
            SettingsNavDir.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
            SettingsNavDir.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
            SettingsNavDir.UP -> KeyEvent.KEYCODE_DPAD_UP
            SettingsNavDir.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
        }
        super.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        super.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun startStickRepeat(dir: SettingsNavDir) {
        stopStickRepeat()
        val r = object : Runnable {
            override fun run() {
                if (stickHeldDir != dir) return stopStickRepeat()
                if (navLevel.value == SettingsNavLevel.CARDS) {
                    selectedCard.value = SettingsNav.stepCard(selectedCard.value, dir, visibleCards, wrap = false)
                } else {
                    dispatchStickDpad(dir)
                }
                repeatHandler.postDelayed(this, REPEAT_MS)
            }
        }
        stickRepeatTask = r
        repeatHandler.postDelayed(r, REPEAT_DELAY_MS)
    }

    private fun drainSubBack() {
        focusedControl.cancelPress()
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

    private fun activateSettingsControl(target: PmdControlActivation) {
        if (navLevel.value == SettingsNavLevel.INSIDE && !subBackRegistry.inDialog && hasWindowFocus()) {
            focusedControl.activate(target)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val isUp = event.action == KeyEvent.ACTION_UP

        if (isUp && code == keyRepeatCode) stopKeyRepeat()
        if (isUp && code == swallowedUpKeyCode && swallowedUpKeyCode != 0) {
            swallowedUpKeyCode = 0
            return true
        }

        if (code == KeyEvent.KEYCODE_BUTTON_A) {
            val inside = navLevel.value == SettingsNavLevel.INSIDE && !subBackRegistry.inDialog
            val deviceId = event.deviceId
            if (isDown && inside && event.repeatCount == 0) focusedControl.press(deviceId)
            if (inside || (focusedControl.capturesKeyFrom(deviceId) && (isUp || event.repeatCount > 0))) {
                if (isUp) focusedControl.release(deviceId, event.isCanceled)?.let(::activateSettingsControl)
                return true
            }
        }

        // Let modal dialogs (ChangelogDialog, AutoLaunch picker) handle keys unobstructed.
        if (subBackRegistry.inDialog) {
            return super.dispatchKeyEvent(event)
        }

        // L1 / R1 always jump panes and return to parent card level.
        if (code == KeyEvent.KEYCODE_BUTTON_L1 || code == KeyEvent.KEYCODE_BUTTON_R1) {
            if (isDown && event.repeatCount == 0) {
                stopKeyRepeat()
                stopStickRepeat()
                drainSubBack()
                val delta = if (code == KeyEvent.KEYCODE_BUTTON_L1) -1 else 1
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
        if (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_ESCAPE) {
            if (navLevel.value == SettingsNavLevel.INSIDE) {
                if (isDown && event.repeatCount == 0) {
                    stopKeyRepeat()
                    stopStickRepeat()
                    focusedControl.cancelPress()
                    val consumedSub = subBackRegistry.consume()
                    if (!consumedSub) {
                        navLevel.value = SettingsNavLevel.CARDS
                        exitCardSignal.intValue++
                    }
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

        // Focused-card quick actions (X / Y / Start) & global Select dispatch directly without leaking unbalanced UP/DOWN events.
        if (!subBackRegistry.hasActive) {
            val quickGlyph = when (code) {
                KeyEvent.KEYCODE_BUTTON_X -> PromptGlyph.X
                KeyEvent.KEYCODE_BUTTON_Y -> PromptGlyph.Y
                KeyEvent.KEYCODE_BUTTON_START -> PromptGlyph.START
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
            val dir = when (code) {
                KeyEvent.KEYCODE_DPAD_LEFT -> SettingsNavDir.LEFT
                KeyEvent.KEYCODE_DPAD_RIGHT -> SettingsNavDir.RIGHT
                KeyEvent.KEYCODE_DPAD_UP -> SettingsNavDir.UP
                KeyEvent.KEYCODE_DPAD_DOWN -> SettingsNavDir.DOWN
                else -> null
            }
            if (dir != null) {
                if (isDown && event.repeatCount == 0) {
                    val prev = selectedCard.value
                    val next = SettingsNav.stepCard(prev, dir, visibleCards, wrap = true)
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
            if (code == KeyEvent.KEYCODE_BUTTON_A ||
                code == KeyEvent.KEYCODE_DPAD_CENTER ||
                code == KeyEvent.KEYCODE_ENTER ||
                code == KeyEvent.KEYCODE_NUMPAD_ENTER
            ) {
                if (isDown && event.repeatCount == 0) {
                    stopKeyRepeat()
                    stopStickRepeat()
                    navLevel.value = SettingsNavLevel.INSIDE
                    enterCardSignal.intValue++
                    if (code == KeyEvent.KEYCODE_BUTTON_A) {
                        focusedControl.press(event.deviceId, canActivate = false)
                    } else {
                        swallowedUpKeyCode = code
                    }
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

        return super.dispatchKeyEvent(event)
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
                selectedCard.value = SettingsNav.stepCard(selectedCard.value, dir, visibleCards, wrap = true)
            } else {
                dispatchStickDpad(dir)
            }
            startStickRepeat(dir)
        }
        return true
    }
}

private data class SettingsStripDrag(val page: Int, val card: SettingsCardId, val level: SettingsNavLevel)

private data class SettingsBrowseAnchor(val card: SettingsCardId, val offset: Int)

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
    exitCardSignal: Int,
    subBackActive: Boolean,
    inDialog: Boolean,
    quickActionRegistry: PmdQuickActionRegistry,
    focusedControl: PmdFocusedControl,
    onActivateControl: (PmdControlActivation) -> Unit,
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
) = BoxWithConstraints(
    Modifier.fillMaxSize().background(LocalPmdPalette.current.base00).windowInsetsPadding(WindowInsets.safeDrawing),
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val p = LocalPmdPalette.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val viewportWidthDp = maxWidth.value
    val viewportHeightDp = maxHeight.value
    val hasTouchscreen = remember(ctx) { ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) }
    val requestedSplitDetail = SettingsNav.usesDetailPane(viewportWidthDp, viewportHeightDp, hasTouchscreen, navLevel)
    var previousSplitDetail by remember(selectedCard) { mutableStateOf(requestedSplitDetail) }
    val splitDetail = SettingsNav.detailPlacement(
        requestedSplitDetail,
        previousSplitDetail,
        subBackActive && navLevel == SettingsNavLevel.INSIDE,
    )
    SideEffect { previousSplitDetail = splitDetail }
    val compactDock = SettingsNav.isCompactDock(viewportWidthDp, splitDetail)
    val stripScroll = rememberScrollState()
    val detailScroll = key(selectedCard) { rememberScrollState() }
    val rootFocusRequester = remember { FocusRequester() }

    var backend by remember { mutableStateOf(Priv.Backend.NONE) }
    var tick by remember { mutableIntStateOf(0) }
    var prefsEpoch by remember { mutableIntStateOf(0) }
    var showChangelog by remember { mutableStateOf(false) }
    var showAllChangelog by remember { mutableStateOf(false) }
    var cardHasFocus by remember { mutableStateOf(false) }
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
    val panes = remember(visibleCards) { SettingsNav.availablePanes(visibleCards) }
    val paneOffsets = remember { mutableStateMapOf<SettingsPane, Int>() }
    var pointerBrowseAnchor by remember(viewportWidthDp) { mutableStateOf<SettingsBrowseAnchor?>(null) }
    SideEffect {
        if (navLevel != SettingsNavLevel.CARDS || pointerBrowseAnchor?.card != selectedCard) pointerBrowseAnchor = null
    }
    val visiblePane by remember(panes, selectedCard.pane, compactDock) {
        derivedStateOf {
            val anchor = pointerBrowseAnchor
            val starts = panes.mapNotNull(paneOffsets::get)
            when {
                compactDock && anchor?.offset == stripScroll.value && anchor.card.pane in panes -> anchor.card.pane
                starts.size == panes.size -> panes.getOrNull(SettingsNav.visiblePage(starts, stripScroll.value, stripScroll.maxValue))
                else -> selectedCard.pane
            }
        }
    }
    var pointerClosePane by remember(selectedCard, enterCardSignal) { mutableStateOf<SettingsPane?>(null) }
    var paneTabSignal by remember { mutableIntStateOf(0) }
    val paneWidths = remember { mutableMapOf<SettingsPane, Int>() }
    var stripViewportWidth by remember { mutableIntStateOf(0) }
    val browseViewportWidth = with(density) {
        maxWidth.roundToPx() - 2 * PmdDimen.space0md.roundToPx()
    }
    fun closeCardFromPointer(close: () -> Unit) {
        val pane = visiblePane ?: selectedCard.pane
        if (splitDetail) {
            pointerClosePane = pane
            close()
        } else {
            val target = if (compactDock) SettingsNav.cardOnBrowsePane(selectedCard, pane, visibleCards) else selectedCard
            pointerBrowseAnchor = SettingsBrowseAnchor(target, stripScroll.value)
            close()
            if (target != selectedCard) onSelectCard(target, false)
        }
    }
    val paneScrolls = remember { SettingsPane.entries.associateWith { androidx.compose.foundation.ScrollState(0) } }
    val paneViewportHeights = remember { mutableMapOf<SettingsPane, Int>() }
    val cardOffsets = remember { mutableMapOf<SettingsCardId, Int>() }
    val cardHeights = remember { mutableMapOf<SettingsCardId, Int>() }
    val cardRequesters = remember { SettingsCardId.entries.associateWith { FocusRequester() } }
    val lookaheadPadPx = with(density) { PmdDimen.space0md.toPx() }
    val noOpBringIntoViewSpec = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
        }
    }
    val lookaheadBringIntoViewSpec = remember(lookaheadPadPx) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                if (containerSize <= 0f) return 0f
                val itemEnd = offset + size
                if (size >= containerSize - 2f * lookaheadPadPx) {
                    return offset - lookaheadPadPx
                }
                val rawPeek = containerSize * PmdScroll.DEFAULT_LOOKAHEAD_FRACTION
                val maxSym = ((containerSize - size) * 0.5f).coerceAtLeast(lookaheadPadPx)
                val peek = minOf(rawPeek, maxSym).coerceAtLeast(lookaheadPadPx)
                return when {
                    offset < peek -> offset - peek
                    itemEnd > containerSize - peek -> itemEnd - (containerSize - peek)
                    else -> 0f
                }
            }
        }
    }

    val summaryDeps = remember(
        backend,
        pending.size,
        inheritM3,
        m3SeedHue,
        manualHue,
        dark,
        prefsEpoch,
    ) {
        SettingsSummaryDeps(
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
    val focusedQuickActions: List<PmdQuickAction> = remember(selectedCard, navLevel, liveCardActions, summaryDeps, prefsEpoch) {
        liveCardActions.ifEmpty { SettingsCardSummaries.quickActions(ctx, selectedCard, summaryDeps) }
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
            scrollWithStick@{ rx, rz ->
                fun stickDeltaPx(axis: Float): Int {
                    val mag = ((abs(axis) - 0.25f) / 0.75f).coerceIn(0f, 1f)
                    if (mag <= 0f) return 0
                    val sign = if (axis < 0f) -1f else 1f
                    val raw = (sign * mag * mag * 20f * density.density).toInt()
                    return if (raw == 0) (if (axis < 0f) -1 else 1) else raw
                }
                if (abs(rx) > abs(rz)) {
                    // The split strip is touch-scrollable; the detail is the only controller focus group.
                    if (splitDetail) return@scrollWithStick
                    val delta = stickDeltaPx(rx)
                    if (delta != 0) {
                        val target = (stripScroll.value + delta).coerceIn(0, stripScroll.maxValue)
                        if (target != stripScroll.value) {
                            scope.launch { stripScroll.scrollTo(target) }
                        }
                    }
                } else {
                    val paneScroll = if (splitDetail) detailScroll else paneScrolls[selectedCard.pane]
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
        backend = withContext(Dispatchers.IO) { Priv.backend() }
    }

    // Large viewport/scroll transitions animate smoothly for spatial continuity when OS animations are enabled;
    // micro-interactions (hover, focus, press, toggles, theme) stay immediate.
    // Separate horizontal (pane) and vertical (card) effects so quick presses never block or cancel the other axis.
    val allowMotion = remember(uiActive) {
        runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
    }
    val defaultFling = ScrollableDefaults.flingBehavior()
    val currentCard by rememberUpdatedState(selectedCard)
    val currentLevel by rememberUpdatedState(navLevel)
    val onBrowsePaneSettled by rememberUpdatedState<(SettingsPane) -> Unit> { pane ->
        val target = SettingsNav.cardOnBrowsePane(selectedCard, pane, visibleCards)
        if (target != selectedCard) {
            pointerBrowseAnchor = SettingsBrowseAnchor(target, stripScroll.value)
            onSelectCard(target, false)
        }
    }
    var dragStart by remember { mutableStateOf<SettingsStripDrag?>(null) }
    LaunchedEffect(panes, splitDetail, compactDock) {
        dragStart = null
        stripScroll.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                pointerBrowseAnchor = null
                val starts = panes.mapNotNull(paneOffsets::get)
                dragStart = if (starts.isNotEmpty() && starts.size == panes.size) {
                    SettingsStripDrag(
                        SettingsNav.visiblePage(starts, stripScroll.value, stripScroll.maxValue),
                        currentCard,
                        currentLevel,
                    )
                } else {
                    null
                }
            }
        }
    }
    val stripFling = remember(defaultFling, panes, splitDetail, compactDock, allowMotion) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                val start = dragStart
                dragStart = null
                val starts = panes.mapNotNull(paneOffsets::get)
                if (starts.isEmpty() || starts.size != panes.size) {
                    return with(defaultFling) { performFling(initialVelocity) }
                }
                if (start != null && (start.card != currentCard || start.level != currentLevel)) return initialVelocity
                if (splitDetail) {
                    val page = if (start != null) {
                        SettingsNav.splitFlingPage(starts, start.page, stripScroll.value, initialVelocity)
                    } else {
                        SettingsNav.visiblePage(starts, stripScroll.value, stripScroll.maxValue)
                    }
                    val target = starts[page].coerceIn(0, stripScroll.maxValue)
                    if (allowMotion && target != stripScroll.value) {
                        animate(stripScroll.value.toFloat(), target.toFloat(), animationSpec = tween(180)) { value, _ ->
                            scrollBy(value - stripScroll.value)
                        }
                    }
                    scrollBy((target - stripScroll.value).toFloat())
                    return 0f
                }
                val remaining = with(defaultFling) { performFling(initialVelocity) }
                if (compactDock && start?.card == currentCard && currentLevel == SettingsNavLevel.CARDS) {
                    val page = SettingsNav.visiblePage(starts, stripScroll.value, stripScroll.maxValue)
                    onBrowsePaneSettled(panes[page])
                }
                return remaining
            }
        }
    }
    LaunchedEffect(selectedCard, enterCardSignal, paneTabSignal, splitDetail, stripScroll.maxValue, stripViewportWidth) {
        withFrameNanos {}
        val preservedPane = pointerClosePane.takeUnless { splitDetail }
        if (preservedPane != null) {
            // A split offset is not a valid offset in the wider browse strip.
            if (stripViewportWidth != browseViewportWidth) return@LaunchedEffect
            val colX = paneOffsets[preservedPane] ?: return@LaunchedEffect
            val targetX = colX.coerceIn(0, stripScroll.maxValue)
            if (stripScroll.value != targetX) stripScroll.scrollTo(targetX)
            val target = SettingsNav.cardOnBrowsePane(selectedCard, preservedPane, visibleCards)
            pointerBrowseAnchor = SettingsBrowseAnchor(target, stripScroll.value)
            pointerClosePane = null
            if (target != selectedCard) onSelectCard(target, false)
            return@LaunchedEffect
        }
        if (!splitDetail && pointerBrowseAnchor?.card == selectedCard) return@LaunchedEffect
        val pane = selectedCard.pane
        val idx = panes.indexOf(pane).coerceAtLeast(0)
        val colX = paneOffsets[pane] ?: return@LaunchedEffect
        val colW = paneWidths[pane] ?: 0
        val targetX = if (splitDetail) {
            colX.coerceIn(0, stripScroll.maxValue)
        } else PmdScroll.lookaheadTarget(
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
                "pane" to pane.name,
                "from" to stripScroll.value,
                "to" to targetX,
                "max" to stripScroll.maxValue,
                "vp" to stripViewportWidth,
            ),
        )
        if (allowMotion) stripScroll.animateScrollTo(targetX, tween(durationMillis = 180))
        else stripScroll.scrollTo(targetX)
    }
    LaunchedEffect(selectedCard, navLevel, exitCardSignal, visibleCards, splitDetail) {
        // Wait one frame after expand/collapse so cardOffsets, cardHeights, and paneScroll.maxValue settle.
        withFrameNanos {}
        if (navLevel == SettingsNavLevel.CARDS && (pointerClosePane != null || pointerBrowseAnchor?.card == selectedCard)) return@LaunchedEffect
        val paneScroll = paneScrolls[selectedCard.pane] ?: return@LaunchedEffect
        val paneCards = SettingsNav.cardsInPane(selectedCard.pane, visibleCards)
        val idx = paneCards.indexOf(selectedCard).coerceAtLeast(0)
        val cardY = cardOffsets[selectedCard] ?: 0
        val cardH = cardHeights[selectedCard] ?: 0
        val viewportH = paneViewportHeights[selectedCard.pane] ?: 0
        val targetY = PmdScroll.lookaheadTarget(
            index = idx,
            count = paneCards.size,
            itemStart = cardY,
            itemSize = cardH,
            viewportSize = viewportH,
            currentScroll = paneScroll.value,
            maxScroll = paneScroll.maxValue,
            margin = lookaheadPadPx.toInt(),
        )
        if (paneScroll.value == targetY) return@LaunchedEffect
        DiagLog.log(
            "settings",
            DiagDomain.LAYOUT,
            "pane_scroll",
            mapOf(
                "card" to selectedCard.name,
                "nav" to navLevel.name,
                "from" to paneScroll.value,
                "to" to targetY,
                "max" to paneScroll.maxValue,
                "cardY" to cardY,
                "cardH" to cardH,
                "vpH" to viewportH,
            ),
        )
        if (allowMotion) paneScroll.animateScrollTo(targetY, tween(durationMillis = 160))
        else paneScroll.scrollTo(targetY)
    }

    // Entering a card or recovering after a focused child disables/unmounts/loads asynchronously:
    // waits one frame for controls to settle, then places focus on the first focusable child inside the card.
    LaunchedEffect(enterCardSignal, cardRefocusSignal, navLevel, selectedCard, cardHasFocus, subBackActive, inDialog, splitDetail) {
        if (navLevel != SettingsNavLevel.INSIDE || subBackActive || inDialog) return@LaunchedEffect
        if (!cardHasFocus || enterCardSignal > 0 || cardRefocusSignal > 0) {
            withFrameNanos {}
            if (navLevel == SettingsNavLevel.INSIDE && !cardHasFocus && !subBackActive && !inDialog) {
                // The non-focusable card group delegates this request to a descendant.
                runCatching { cardRequesters[selectedCard]?.requestFocus() }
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

    val liveCard = remember {
        movableContentOf<@Composable () -> Unit> { content -> content() }
    }
    val renderLiveCard: @Composable () -> Unit = {
        CompositionLocalProvider(LocalPmdFocusedControl provides focusedControl) {
            key(selectedCard) {
                CardSlot(
                    cardId = selectedCard,
                    backend = backend,
                    pendingCount = pending.size,
                    prefsEpoch = prefsEpoch,
                    uiActive = uiActive,
                    inheritM3 = inheritM3,
                    m3SeedHue = m3SeedHue,
                    manualHue = manualHue,
                    dark = dark,
                    experimentalShell = experimentalShell,
                    exportPicked = exportPicked,
                    onRequestShizuku = summaryDeps.onRequestShizuku,
                    onRecheckPriv = summaryDeps.onRecheckPriv,
                    onOpenChangelog = summaryDeps.onOpenChangelog,
                    onDismissPending = summaryDeps.onDismissPending,
                    onExperimentalShellChange = onExperimentalShellChange,
                    onImported = {
                        prefsEpoch++
                        onSyncExperimentalShell()
                        onReloadTheme()
                    },
                    onBumpPrefs = { prefsEpoch++ },
                    onInheritM3Change = onInheritM3Change,
                    onManualHueChange = onManualHueChange,
                    onDarkChange = onDarkChange,
                )
            }
        }
    }
    fun Modifier.settingsCardFocus(cardId: SettingsCardId, active: Boolean): Modifier = this
        .focusRequester(cardRequesters.getValue(cardId))
        .onFocusChanged { if (active) cardHasFocus = it.hasFocus }
        .focusProperties {
            enter = { if (active) FocusRequester.Default else FocusRequester.Cancel }
            exit = { if (active) FocusRequester.Cancel else FocusRequester.Default }
        }
        .focusGroup()

    val touchTargetDp = pmdControlTargetSize(viewportWidthDp, hasTouchscreen)
    val scrollableWorkspaceHeight = SettingsNav.scrollableWorkspaceHeight(viewportHeightDp, touchTargetDp)
    val scrollChrome = scrollableWorkspaceHeight != null
    val chromeScroll = rememberScrollState()
    var navbarHeight by remember { mutableIntStateOf(0) }
    val topInset = with(density) { PmdDimen.space0md.roundToPx() }
    LaunchedEffect(scrollChrome) {
        if (scrollChrome) {
            val headerHeight = snapshotFlow { navbarHeight }.first { it > 0 }
            chromeScroll.scrollTo(headerHeight + 2 * topInset)
        }
    }
    CompositionLocalProvider(LocalPmdControlTarget provides touchTargetDp.dp) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(rootFocusRequester)
                .focusable()
                .clickable(
                    enabled = navLevel == SettingsNavLevel.INSIDE,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { closeCardFromPointer(onExitToCards) },
                )
                .then(if (scrollChrome) Modifier.verticalScroll(chromeScroll) else Modifier)
                .padding(PmdDimen.space0md),
            verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            // Top PMD flat navbar: title, surfaceless priv status (critical border only when missing), pane pills, surfaceless hue readout.
            val navScroll = rememberScrollState()
            val navTabOffsets = remember { mutableMapOf<SettingsPane, Int>() }
            val navTabWidths = remember { mutableMapOf<SettingsPane, Int>() }
            var navViewportW by remember { mutableIntStateOf(0) }
            var navTabsX by remember { mutableIntStateOf(0) }
            LaunchedEffect(selectedCard.pane, navScroll.maxValue, navViewportW, navTabsX, scrollChrome) {
                withFrameNanos {}
                val panes = SettingsPane.entries
                val idx = panes.indexOf(selectedCard.pane).coerceAtLeast(0)
                val tabX = (navTabOffsets[selectedCard.pane] ?: 0) + if (scrollChrome) navTabsX else 0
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
                    .onSizeChanged { navbarHeight = it.height }
                    .clip(RoundedCornerShape(PmdDimen.radius0xl))
                    .background(p.base01)
                    .padding(PmdDimen.space0md)
                    .then(if (scrollChrome) Modifier.onSizeChanged { navViewportW = it.width }.horizontalScroll(navScroll) else Modifier),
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
                    modifier = if (scrollChrome) {
                        Modifier.onGloballyPositioned { navTabsX = it.positionInParent().x.toInt() }
                    } else {
                        Modifier.weight(1f).onSizeChanged { navViewportW = it.width }.horizontalScroll(navScroll)
                    },
                    horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsPane.entries.forEach { pane ->
                        PmdButton(
                            text = pane.title,
                            selected = selectedCard.pane == pane,
                            modifier = Modifier
                                .focusProperties { canFocus = false }
                                .onGloballyPositioned { coords ->
                                    navTabOffsets[pane] = coords.positionInParent().x.toInt()
                                    navTabWidths[pane] = coords.size.width
                                },
                            onClick = {
                                pointerBrowseAnchor = null
                                pointerClosePane = null
                                paneTabSignal++
                                onSelectPane(pane)
                            },
                        )
                    }
                }
                PmdBadge(text = "${p.hue}°", surface = false)
            }

            CompositionLocalProvider(LocalBringIntoViewSpec provides noOpBringIntoViewSpec) {
                val workspaceHeight = if (scrollableWorkspaceHeight != null) {
                    Modifier.height(scrollableWorkspaceHeight.dp)
                } else {
                    Modifier.weight(1f)
                }
                BoxWithConstraints(modifier = workspaceHeight.fillMaxWidth()) {
                    val workspaceWidth = maxWidth
                    val stripWidth = if (splitDetail) minOf(workspaceWidth * 0.38f, 360.dp) else workspaceWidth
                    val stripMaxWidthDp = stripWidth.value
                    Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
                        Row(
                            modifier = Modifier
                                .width(stripWidth)
                                .fillMaxHeight()
                                .onSizeChanged { stripViewportWidth = it.width }
                                .horizontalScroll(stripScroll, flingBehavior = stripFling),
                            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0lg),
                        ) {
                            panes.forEach { pane ->
                                val paneWidth = if (splitDetail) stripWidth else SettingsNav.resolvePaneWidth(pane, stripMaxWidthDp).dp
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

                                    CompositionLocalProvider(LocalBringIntoViewSpec provides lookaheadBringIntoViewSpec) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                                .onSizeChanged { paneViewportHeights[pane] = it.height }
                                                .verticalScroll(vScroll),
                                            verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                                        ) {
                                            paneCards.forEach { cardId ->
                                                val isSelected = selectedCard == cardId
                                                val cardFocus = when {
                                                    isSelected && navLevel == SettingsNavLevel.INSIDE -> PmdCardFocus.CARD_ACTIVE
                                                    isSelected -> PmdCardFocus.CARD_SELECTED
                                                    else -> PmdCardFocus.NONE
                                                }
                                                val allowInnerFocus = navLevel == SettingsNavLevel.INSIDE && isSelected && !splitDetail
                                                val dimSibling = navLevel == SettingsNavLevel.INSIDE && !isSelected

                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .onGloballyPositioned { coords ->
                                                            cardOffsets[cardId] = coords.positionInParent().y.toInt()
                                                            cardHeights[cardId] = coords.size.height
                                                        }
                                                        .then(
                                                            if (splitDetail) Modifier else Modifier.settingsCardFocus(cardId, allowInnerFocus),
                                                        ),
                                                ) {
                                                    CompositionLocalProvider(
                                                        LocalPmdAllowFocus provides allowInnerFocus,
                                                        LocalPmdCardRefocus provides { cardRefocusSignal++ },
                                                    ) {
                                                        PmdBentoCard(
                                                            focusState = cardFocus,
                                                            dimmed = dimSibling,
                                                            onSelectCard = {
                                                                if (isSelected && navLevel == SettingsNavLevel.INSIDE) {
                                                                    closeCardFromPointer(onExitToCards)
                                                                } else {
                                                                    onSelectCard(cardId, true)
                                                                }
                                                            },
                                                        ) {
                                                            if (allowInnerFocus) {
                                                                liveCard(renderLiveCard)
                                                            } else {
                                                                PmdCollapsedCardBody(
                                                                    wrapBadges = splitDetail,
                                                                    summary = remember(cardId, summaryDeps, prefsEpoch) {
                                                                        SettingsCardSummaries.summary(ctx, cardId, summaryDeps)
                                                                    },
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
                        if (splitDetail) {
                            CompositionLocalProvider(LocalBringIntoViewSpec provides lookaheadBringIntoViewSpec) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(PmdDimen.radius0xl))
                                        .background(p.base01)
                                        .verticalScroll(detailScroll)
                                        .settingsCardFocus(selectedCard, active = true),
                                ) {
                                    CompositionLocalProvider(
                                        LocalPmdAllowFocus provides true,
                                        LocalPmdCardRefocus provides { cardRefocusSignal++ },
                                    ) {
                                        PmdBentoCard(focusState = PmdCardFocus.CARD_ACTIVE) {
                                            liveCard(renderLiveCard)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val exitAction = SettingsNav.primaryDockAction(navLevel, subBackActive)
            val activation = focusedControl.currentActivation()?.takeIf { navLevel == SettingsNavLevel.INSIDE && !inDialog }
            val activateAction = activation?.let { target ->
                PmdDockEntry(target, PmdQuickAction(PromptGlyph.A, target.action.label, style = PmdButtonStyle.CTA) {
                    onActivateControl(target)
                })
            }
            val cardCtaIndex = if (activateAction == null) SettingsNav.dockCardCtaIndex(exitAction, focusedQuickActions) else null
            val railBack = activation?.action == PmdControlAction.EDIT_VALUE
            val navigationAction = if (activation?.action == PmdControlAction.DONE) null else PmdDockEntry(
                Triple(selectedCard, exitAction, railBack),
                PmdQuickAction(
                    exitAction.glyph,
                    if (railBack) "Back" else exitAction.label,
                    style = if (activateAction == null && exitAction != SettingsDockAction.CLOSE) {
                        PmdButtonStyle.CTA
                    } else {
                        PmdButtonStyle.STANDARD
                    },
                ) {
                    when (exitAction) {
                        SettingsDockAction.ENTER -> onSelectCard(selectedCard, true)
                        SettingsDockAction.CLOSE -> closeCardFromPointer(onBackAction)
                        SettingsDockAction.DONE -> onBackAction()
                    }
                },
            )
            PmdPromptBar(
                focusTitle = selectedCard.title,
                compact = compactDock,
                pageLabel = "${panes.indexOf(visiblePane) + 1}/${panes.size}",
                wrapActions = SettingsNav.wrapDockActions(viewportHeightDp),
                focusedActions = listOfNotNull(activateAction, navigationAction) + focusedQuickActions.mapIndexed { index, action ->
                    val styled = if (action.style == PmdButtonStyle.CTA && index != cardCtaIndex) {
                        action.copy(style = PmdButtonStyle.STANDARD)
                    } else {
                        action
                    }
                    PmdDockEntry(Triple(selectedCard, liveCardActions.isNotEmpty(), action.glyph to action.label), styled)
                },
                globalAction = PmdQuickAction(PromptGlyph.SELECT, if (pending.isNotEmpty()) "${pending.size} new" else "Changes") {
                    showAllChangelog = pending.isEmpty()
                    showChangelog = true
                },
                columnAction = PmdQuickAction(PromptGlyph.L1R1, "Pane") { onStepPane(1) },
            )
        }

        if (showChangelog) {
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
}

@Composable
private fun CardSlot(
    cardId: SettingsCardId,
    backend: Priv.Backend,
    pendingCount: Int,
    prefsEpoch: Int,
    uiActive: Boolean,
    inheritM3: Boolean,
    m3SeedHue: Int?,
    manualHue: Int,
    dark: Boolean,
    experimentalShell: Boolean,
    exportPicked: MutableList<Export.Section>,
    onRequestShizuku: () -> Unit,
    onRecheckPriv: () -> Unit,
    onOpenChangelog: (Boolean) -> Unit,
    onDismissPending: () -> Unit,
    onExperimentalShellChange: (Boolean) -> Unit,
    onImported: () -> Unit,
    onBumpPrefs: () -> Unit,
    onInheritM3Change: (Boolean) -> Unit,
    onManualHueChange: (Int) -> Unit,
    onDarkChange: (Boolean) -> Unit,
) {
    when (cardId) {
        SettingsCardId.PRIVILEGE -> {
            Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
                PmdCardHeader(
                    title = "Privilege",
                    trailing = {
                        PmdBadge(
                            text = when (backend) {
                                Priv.Backend.SHIZUKU -> "✓ SHIZUKU"
                                Priv.Backend.ROOT -> "✓ ROOT"
                                Priv.Backend.NONE -> "✗ NONE"
                            },
                            critical = backend == Priv.Backend.NONE,
                        )
                    },
                )
                Text(
                    when (backend) {
                        Priv.Backend.SHIZUKU -> "Persistent Shizuku shell active."
                        Priv.Backend.ROOT -> "Root shell active."
                        Priv.Backend.NONE -> "Start Shizuku and grant access, or grant root."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
                    PmdButton("Request Shizuku", onClick = onRequestShizuku)
                    PmdButton("Recheck", onClick = onRecheckPriv)
                }
            }
        }
        SettingsCardId.THEME -> PmdThemeCard(
            inheritM3 = inheritM3,
            m3Hue = m3SeedHue,
            manualHue = manualHue,
            dark = dark,
            onInheritM3Change = onInheritM3Change,
            onManualHueChange = onManualHueChange,
            onDarkChange = onDarkChange,
        )
        SettingsCardId.CHANGELOG -> {
            Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
                PmdCardHeader(
                    title = "Preference changelog",
                    trailing = if (pendingCount > 0) {
                        { PmdBadge("$pendingCount NEW") }
                    } else null,
                )
                Text(
                    if (pendingCount > 0) {
                        "Legacy defaults stay intact until opted in. Review and cherry-pick any new behaviors."
                    } else {
                        "Review all opt-in preference changes or re-apply defaults at any time."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
                    PmdButton(
                        text = if (pendingCount > 0) "Review changes" else "Open changelog",
                        style = if (pendingCount > 0) PmdButtonStyle.CTA else PmdButtonStyle.STANDARD,
                        onClick = { onOpenChangelog(pendingCount == 0) },
                    )
                    if (pendingCount > 0) {
                        PmdButton("Dismiss", onClick = onDismissPending)
                    }
                }
            }
        }
        SettingsCardId.PIN -> PinCard(prefsEpoch)
        SettingsCardId.ROTATION -> RotationCard(prefsEpoch)
        SettingsCardId.PIP -> PipCard(prefsEpoch)
        SettingsCardId.DENSITY -> DensityCard(prefsEpoch)
        SettingsCardId.VOLUME -> VolumeCard(prefsEpoch, uiActive)
        SettingsCardId.AYN -> AynCard(prefsEpoch, uiActive)
        SettingsCardId.MOUSE -> MouseCard(prefsEpoch, uiActive)
        SettingsCardId.MOUSE_MAP -> {
            Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
                PmdCardHeader("Mouse mapping")
                Text("Left stick → pointer, right stick → scroll", style = MaterialTheme.typography.bodySmall)
                Text("A → left, X → right, R3 → middle, B → back, Y → forward", style = MaterialTheme.typography.bodySmall)
                Text("Hold R3 + left stick → middle-drag pan", style = MaterialTheme.typography.bodySmall)
                Text("Double-press Select → toggle mouse mode", style = MaterialTheme.typography.bodySmall)
                Text("Disable Odin mapping's own mouse mode while this runs.", style = MaterialTheme.typography.bodySmall)
                OdinShortcutRow()
            }
        }
        SettingsCardId.FAN -> FanCard(prefsEpoch, uiActive)
        SettingsCardId.PERF -> PerfCard(prefsEpoch, uiActive)
        SettingsCardId.EXPERIMENTAL -> {
            val ctx = LocalContext.current
            val activeHome = remember(prefsEpoch) { Prefs.launcherHome(ctx) }
            val activeRecents = remember(prefsEpoch) { Prefs.recentsOverlay(ctx) }
            Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
                PmdCardHeader(
                    title = "Experimental shell",
                    trailing = { PmdBadge("WIP") },
                )
                SwitchRow(
                    title = "Show WIP Home & Recents",
                    subtitle = "Unlocks the experimental Gamepad Home screen and per-screen Recents overlay cards below. Both are still work-in-progress; hiding them keeps any saved preferences intact.",
                    checked = experimentalShell,
                    onCheckedChange = onExperimentalShellChange,
                )
                if (!experimentalShell && (activeHome || activeRecents)) {
                    val active = buildList {
                        if (activeRecents) add("Custom recents")
                        if (activeHome) add("Gamepad home")
                    }.joinToString(" and ")
                    Text(
                        "$active still active from saved preferences.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        SettingsCardId.RECENTS -> RecentsCard(prefsEpoch, uiActive)
        SettingsCardId.LAUNCHER -> LauncherCard(prefsEpoch)
        SettingsCardId.FEEDBACK -> FeedbackCard(prefsEpoch)
        SettingsCardId.AUTOLAUNCH -> AutoLaunchCard(prefsEpoch)
        SettingsCardId.EXPORT -> ExportCard(picked = exportPicked, onImported = onImported)
        SettingsCardId.DIAG -> DiagCard(prefsEpoch = prefsEpoch, uiActive = uiActive, onBumpPrefs = onBumpPrefs)
    }
}
