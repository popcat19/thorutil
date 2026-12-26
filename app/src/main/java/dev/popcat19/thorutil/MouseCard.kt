package dev.popcat19.thorutil

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.pmd.LocalPmdQuickActions
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.pmd.controlNest
import dev.popcat19.thorutil.trackpad.TrackpadCard
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MouseCard(epoch: Int, uiActive: Boolean = true) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(Daemon.State(false, false)) }
    var onBoot by remember(epoch) { mutableStateOf(Prefs.daemonOnBoot(ctx)) }
    var lockOff by remember(epoch) { mutableStateOf(Prefs.lockSuspend(ctx)) }
    var rotDpad by remember(epoch) { mutableStateOf(Prefs.mouseRotateDpad(ctx)) }
    var ignoreTouch by remember(epoch) { mutableStateOf(Prefs.mouseIgnoreTouchFocus(ctx)) }
    var withTrackpad by remember(epoch) { mutableStateOf(Prefs.mouseWithTrackpad(ctx)) }
    var passFaceButtons by remember(epoch) { mutableStateOf(Prefs.mousePassFaceButtons(ctx)) }
    var idleHide by remember(epoch) { mutableStateOf(Prefs.mouseIdleHide(ctx)) }
    var idleSec by remember(epoch) { mutableFloatStateOf(Prefs.mouseIdleHideSec(ctx).toFloat()) }
    var dz by remember(epoch) { mutableFloatStateOf(Prefs.deadzone(ctx)) }
    var ptr by remember(epoch) { mutableFloatStateOf(Prefs.pointerSpeed(ctx)) }
    var scr by remember(epoch) { mutableFloatStateOf(Prefs.scrollSpeed(ctx)) }

    suspend fun refresh() {
        state = withContext(Dispatchers.IO) { Daemon.state() }
    }
    LaunchedEffect(uiActive) { while (uiActive) { refresh(); delay(2000) } }

    fun act(block: () -> Unit) = scope.launch {
        withContext(Dispatchers.IO) { block() }
        delay(300)
        refresh()
    }

    fun applyTuning() {
        Prefs.setTuning(ctx, dz, ptr, scr)
        Prefs.setMouseIdleHideSec(ctx, idleSec.roundToInt())
        act { if (Daemon.state().running) Daemon.restart(ctx) }
    }

    val quickActions = LocalPmdQuickActions.current
    DisposableEffect(quickActions, state) {
        quickActions?.set(
            SettingsCardId.MOUSE,
            listOf(
                if (state.running) {
                    PmdQuickAction(PromptGlyph.X, if (state.active) "Mouse off" else "Mouse on") {
                        act { Daemon.toggle() }
                    }
                } else {
                    PmdQuickAction(PromptGlyph.X, "Start daemon", style = PmdButtonStyle.CTA) {
                        act { Daemon.startManually(ctx) }
                    }
                },
                PmdQuickAction(
                    glyph = PromptGlyph.Y,
                    label = "Stop daemon",
                    enabled = state.running,
                    style = PmdButtonStyle.DANGER,
                ) {
                    act { Daemon.stopManually(ctx) }
                },
                PmdQuickAction(
                    glyph = PromptGlyph.START,
                    label = "Apply tuning",
                    style = PmdButtonStyle.CTA,
                ) { applyTuning() },
            ),
        )
        onDispose { quickActions?.clear(SettingsCardId.MOUSE) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader(
            title = "Daemon status",
            trailing = {
                PmdBadge(
                    when {
                        !state.running -> "STOPPED"
                        state.active -> "ACTIVE"
                        else -> "IDLE"
                    },
                )
            },
        )
        SwitchRow("Keep daemon running", onBoot) {
            onBoot = it
            Prefs.setDaemonOnBoot(ctx, it)
            KeeperService.sync(ctx.applicationContext)
        }
        SwitchRow("Off on lockscreen", lockOff) {
            lockOff = it
            Prefs.setLockSuspend(ctx, it)
            KeeperService.sync(ctx.applicationContext)
        }
        SwitchRow(
            title = "Rotate D-pad in portrait",
            subtitle = "Mouse mode only; games outside mouse mode stay untouched",
            checked = rotDpad,
        ) {
            rotDpad = it
            Prefs.setMouseRotateDpad(ctx, it)
            act { if (Daemon.state().running) Daemon.restart(ctx) }
        }
        SwitchRow(
            title = "Ignore touch focus",
            subtitle = "Start pointer on top; only L3 or AYN focus combos move it",
            checked = ignoreTouch,
        ) {
            ignoreTouch = it
            Prefs.setMouseIgnoreTouchFocus(ctx, it)
            act { if (Daemon.state().running) Daemon.restart(ctx) }
        }
        SwitchRow(
            title = "Convert D-pad to keyboard arrows",
            subtitle = "Send HID arrows in Mouse Emu and all Absolute aim modes. Restart Absolute aim after changing this setting.",
            checked = Prefs.mouseDpadArrows(ctx),
        ) {
            Prefs.setMouseDpadArrows(ctx, it)
            act { if (Daemon.state().running) Daemon.restart(ctx) }
        }
        SwitchRow(
            title = "Allow Mouse Emu with Trackpad",
            subtitle = "Use the controller pointer on the top display during mouse-based Trackpad sessions. Applies when Trackpad starts.",
            checked = withTrackpad,
        ) {
            withTrackpad = it
            Prefs.setMouseWithTrackpad(ctx, it)
        }
        SwitchRow(
            title = "Pass face buttons to apps",
            subtitle = "Keep A, B, X, and Y as gamepad buttons while the sticks move the mouse and scroll. R3 still middle-clicks.",
            checked = passFaceButtons,
        ) {
            passFaceButtons = it
            Prefs.setMousePassFaceButtons(ctx, it)
            act { Daemon.applyButtonMapping(ctx) }
        }
        SwitchRow(
            title = "Hide cursor when idle",
            subtitle = "Hides pointer after inactivity (useful during playback); returns on mouse input",
            checked = idleHide,
        ) {
            idleHide = it
            Prefs.setMouseIdleHide(ctx, it)
            act { if (Daemon.state().running) Daemon.restart(ctx) }
        }
        if (idleHide) {
            NumberSetting("Idle hide delay", idleSec, 1f..15f, 1f, 0, "s", inlineRail = true) { idleSec = it }
        }
        PmdDivider()
        NumberSetting("Deadzone", dz, 0f..0.4f, 0.01f, 2, inlineRail = true) { dz = it }
        val gain = Prefs.POINTER_GAIN
        NumberSetting("Pointer limit", ptr * gain, 200f * gain..4000f * gain, 50f * gain, 0, "px/s", inlineRail = true) {
            ptr = it / gain
        }
        NumberSetting("Scroll limit", scr, 0f..Prefs.SCROLL_MAX, 1f, 0, "notches/s", inlineRail = true) {
            scr = it.roundToInt().toFloat()
        }
        Text(
            "Hold either stick at 90% tilt for 0.77 s to reach its limit. Set scroll to 0 to disable it.",
            style = MaterialTheme.typography.bodySmall,
        )
        PmdDivider()
        MouseMapHelp()
        PmdDivider()
        TrackpadCard(epoch)
    }
}

@Composable
private fun MouseMapHelp() {
    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
        Text("Left stick → pointer, right stick → scroll", style = MaterialTheme.typography.bodySmall)
        Text("A → left, X → right, R3 → middle, B → back, Y → forward", style = MaterialTheme.typography.bodySmall)
        Text("Hold R3 + left stick → middle-drag pan", style = MaterialTheme.typography.bodySmall)
        Text("Double-press Select → toggle mouse mode", style = MaterialTheme.typography.bodySmall)
        Text("Disable Odin mapping's own mouse mode while this runs.", style = MaterialTheme.typography.bodySmall)
        OdinShortcutRow()
    }
}

@Composable
private fun OdinShortcutRow() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var keys by remember { mutableStateOf<OdinShortcut.Keys?>(null) }
    suspend fun refresh() {
        keys = withContext(Dispatchers.IO) { OdinShortcut.read(ctx) }
    }
    LaunchedEffect(Unit) { refresh() }
    fun act(block: () -> Unit) = scope.launch {
        withContext(Dispatchers.IO) { block() }
        refresh()
    }
    val k = keys ?: return
    Row(
        modifier = Modifier.fillMaxWidth().controlNest(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
    ) {
        Text("Odin mouse hotkey: ${k.label}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        val canRestore = k.cleared && Prefs.odinKeys(ctx) != null
        if (!k.cleared || canRestore) {
            PmdButton(
                text = if (!k.cleared) "Clear" else "Restore",
                onClick = { act { if (!k.cleared) OdinShortcut.clear(ctx) else OdinShortcut.restore(ctx) } },
            )
        }
    }
}
