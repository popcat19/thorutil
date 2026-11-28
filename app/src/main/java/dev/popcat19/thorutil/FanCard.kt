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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.pmd.LocalPmdQuickActions
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.recents.PromptGlyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class Point(val temp: Float, val pct: Float)

private fun parse(s: String): List<Point> = s.split(",").mapNotNull { p ->
    val (t, v) = p.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
    Point(t.toFloatOrNull() ?: return@mapNotNull null, v.toFloatOrNull() ?: return@mapNotNull null)
}

private fun format(points: List<Point>) =
    points.sortedBy { it.temp }.joinToString(",") { "${it.temp.toInt()}:${it.pct.toInt()}" }

@Composable
fun FanCard(epoch: Int = 0, uiActive: Boolean = true) {
    val ctx = LocalContext.current
    var managed by remember(epoch) { mutableStateOf(Prefs.fanManaged(ctx)) }
    val points = remember(epoch) {
        mutableStateListOf(*parse(Prefs.fanCurve(ctx)).ifEmpty { parse(Prefs.FAN_CURVE_DEFAULT) }.toTypedArray())
    }
    var tau by remember(epoch) { mutableFloatStateOf(Prefs.fanTau(ctx)) }
    var hyst by remember(epoch) { mutableFloatStateOf(Prefs.fanHyst(ctx)) }
    var up by remember(epoch) { mutableFloatStateOf(Prefs.fanSlewUp(ctx)) }
    var down by remember(epoch) { mutableFloatStateOf(Prefs.fanSlewDown(ctx)) }
    var guardC by remember(epoch) { mutableFloatStateOf(Prefs.fanGuardC(ctx)) }
    var guardS by remember(epoch) { mutableFloatStateOf(Prefs.fanGuardS(ctx).toFloat()) }
    var zeroBat by remember(epoch) { mutableStateOf(Prefs.fanZeroBattery(ctx)) }
    var zeroOff by remember(epoch) { mutableFloatStateOf(Prefs.fanZeroOffC(ctx)) }
    var zeroOn by remember(epoch) { mutableFloatStateOf(Prefs.fanZeroOnC(ctx)) }
    var live by remember { mutableStateOf<FanDaemon.State?>(null) }
    var dirty by remember(epoch) { mutableStateOf(false) }

    LaunchedEffect(managed, uiActive) {
        if (!managed) {
            live = null
            return@LaunchedEffect
        }
        while (uiActive) {
            live = withContext(Dispatchers.IO) { FanDaemon.state(includeRpm = true) }
            delay(2000)
        }
    }

    val defaultsRequester = remember { FocusRequester() }
    var focusDefaultsSignal by remember { mutableStateOf(0) }
    LaunchedEffect(focusDefaultsSignal) {
        if (focusDefaultsSignal > 0) {
            androidx.compose.runtime.withFrameNanos {}
            runCatching { defaultsRequester.requestFocus() }
        }
    }

    fun apply() {
        // Snapshot Compose state on the main thread before posting daemon restart to Bg.
        val curve = format(points.toList())
        val curTau = tau
        val curHyst = hyst
        val curUp = up
        val curDown = down
        val curGuardC = guardC
        val curGuardS = guardS.toInt()
        val curZeroBat = zeroBat
        val curZeroOff = zeroOff
        val curZeroOn = zeroOn
        Prefs.setFanCurve(ctx, curve)
        Prefs.setFanTau(ctx, curTau)
        Prefs.setFanHyst(ctx, curHyst)
        Prefs.setFanSlewUp(ctx, curUp)
        Prefs.setFanSlewDown(ctx, curDown)
        Prefs.setFanGuardC(ctx, curGuardC)
        Prefs.setFanGuardS(ctx, curGuardS)
        Prefs.setFanZeroBattery(ctx, curZeroBat)
        Prefs.setFanZeroOffC(ctx, curZeroOff)
        Prefs.setFanZeroOnC(ctx, curZeroOn)
        val shouldRestart = Prefs.fanManaged(ctx)
        Bg.post {
            if (shouldRestart) FanDaemon.restart(ctx)
        }
    }

    fun resetDefaults() {
        points.clear(); points.addAll(parse(Prefs.FAN_CURVE_DEFAULT))
        tau = Prefs.FAN_TAU_DEFAULT
        hyst = Prefs.FAN_HYST_DEFAULT
        up = Prefs.FAN_SLEW_UP_DEFAULT
        down = Prefs.FAN_SLEW_DOWN_DEFAULT
        guardC = Prefs.FAN_GUARD_C_DEFAULT
        guardS = Prefs.FAN_GUARD_S_DEFAULT.toFloat()
        zeroOff = Prefs.FAN_ZERO_OFF_C_DEFAULT
        zeroOn = Prefs.FAN_ZERO_ON_C_DEFAULT
        dirty = true
    }

    val quickActions = LocalPmdQuickActions.current
    DisposableEffect(quickActions, dirty) {
        quickActions?.set(
            SettingsCardId.FAN,
            listOf(
                PmdQuickAction(PromptGlyph.X, "Apply", enabled = dirty) { apply(); dirty = false },
                PmdQuickAction(PromptGlyph.Y, "Defaults") { resetDefaults() },
            ),
        )
        onDispose { quickActions?.clear(SettingsCardId.FAN) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            Text("Fan curve", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            live?.let {
                PmdBadge(
                    text = if (it.running) "${it.pct}% · ${it.rpm}rpm" else "OFF",
                    critical = it.guarded,
                )
            }
        }
        SwitchRow(
            title = "Smoothed Smart curve",
            subtitle = "Drives fan from board soak (xo-therm) when Smart is active; Quiet/Sport/Off go to Odin",
            checked = managed,
        ) {
            managed = it
            Prefs.setFanManaged(ctx, it)
            Bg.post {
                if (it) FanDaemon.start(ctx, forceTakeover = true) else FanDaemon.stop(ctx)
                KeeperService.sync(ctx.applicationContext)
            }
        }
        live?.let {
            val status = when {
                it.yieldedMode != null -> "Yielded to Odin (${FanDaemon.modeName(it.yieldedMode)})"
                !it.running -> "Daemon not running"
                else -> buildString {
                    append("Soak %.1f °C · Junct %.1f °C → %d%% · %d rpm".format(it.soakC, it.junctC, it.pct, it.rpm))
                    if (it.zeroStopped) append(" · 0% battery")
                    if (it.guarded) append(" · GUARD")
                }
            }
            Text(status, style = MaterialTheme.typography.bodySmall)
        }
        PmdDivider()
        points.forEachIndexed { i, p ->
            Text("Point ${i + 1}", style = MaterialTheme.typography.labelLarge)
            NumberSetting("Board temp (xo-therm)", p.temp, 30f..80f, 1f, 0, "°C") {
                points[i] = p.copy(temp = it); dirty = true
            }
            NumberSetting("Speed", p.pct, 0f..100f, 1f, 0, "%") {
                points[i] = p.copy(pct = it); dirty = true
            }
        }
        PmdDivider()
        Text("Smoothing", style = MaterialTheme.typography.labelLarge)
        NumberSetting("Temperature averaging", tau, 1f..60f, 1f, 0, "s", slider = false) { tau = it; dirty = true }
        NumberSetting("Hysteresis", hyst, 0f..10f, 0.5f, 1, "°C", slider = false) { hyst = it; dirty = true }
        NumberSetting("Ramp up", up, 0.5f..20f, 0.5f, 1, "%/s", slider = false) { up = it; dirty = true }
        NumberSetting("Ramp down", down, 0.5f..20f, 0.5f, 1, "%/s", slider = false) { down = it; dirty = true }
        PmdDivider()
        Text("Junction guard", style = MaterialTheme.typography.labelLarge)
        NumberSetting("Override temp", guardC, 80f..105f, 1f, 0, "°C", slider = false) { guardC = it; dirty = true }
        NumberSetting("Hold time", guardS, 0f..60f, 1f, 0, "s", slider = false) { guardS = it; dirty = true }
        SwitchRow(
            title = "0% fan on battery when cool",
            subtitle = "Stops fan off charger below soak threshold; resumes immediately on plug-in or load",
            checked = zeroBat,
        ) {
            zeroBat = it
            Prefs.setFanZeroBattery(ctx, it)
            if (Prefs.fanManaged(ctx)) Bg.post { FanDaemon.restart(ctx) }
        }
        if (zeroBat) {
            NumberSetting("Stop below (soak)", zeroOff, 32f..55f, 1f, 0, "°C", slider = false) {
                zeroOff = it
                if (zeroOn <= it + 2f) zeroOn = it + 4f
                dirty = true
            }
            NumberSetting("Resume above (soak)", zeroOn, 36f..60f, 1f, 0, "°C", slider = false) {
                zeroOn = it.coerceAtLeast(zeroOff + 2f)
                dirty = true
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
            PmdButton("Apply", enabled = dirty, style = PmdButtonStyle.CTA, onClick = {
                apply()
                dirty = false
                focusDefaultsSignal++
            })
            PmdButton("Defaults", modifier = Modifier.focusRequester(defaultsRequester), onClick = { resetDefaults() })
        }
    }
}
