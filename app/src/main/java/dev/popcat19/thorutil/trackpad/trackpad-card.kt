package dev.popcat19.thorutil.trackpad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.NumberSetting
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrackpadCard(epoch: Int, onShortcutChange: () -> Unit) {
    val ctx = LocalContext.current
    val palette = LocalPmdPalette.current
    val active = TrackpadSession.active
    val starting = TrackpadSession.starting
    val body = MaterialTheme.typography.bodySmall
    var shortcut by remember(ctx, epoch) { mutableStateOf(Prefs.aynTrackpadShortcut(ctx)) }
    var opacity by remember(ctx) { mutableIntStateOf(Prefs.trackpadAltOpacity(ctx)) }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader("Trackpad")
        PmdButton(
            text = when {
                active -> "Stop trackpad"
                starting -> "Starting trackpad…"
                else -> "Start trackpad"
            },
            style = PmdButtonStyle.CTA,
            enabled = !starting,
            onClick = { if (active) TrackpadSession.stop() else TrackpadSession.start(ctx, palette) },
        )
        TrackpadSession.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = body) }
        Text("Swipe on the bottom screen to move the top pointer. Tap with 1, 2, or 3 fingers for left, right, or middle click. Swipe with 2 fingers to scroll. Use Back and Forward in the top app or browser.", style = body)

        SwitchRow(
            title = "AYN + A shortcut",
            subtitle = "Starts or stops Trackpad. Requires the AYN combos service.",
            checked = shortcut,
        ) {
            Prefs.setAynTrackpadShortcut(ctx, it)
            shortcut = it
            onShortcutChange()
        }

        if (!active && !starting) {
            PmdDivider()
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
            ) {
                PmdButton("Start standard pointer", onClick = { TrackpadSession.start(ctx, palette, flat = false) })
                PmdButton("Start absolute aim", onClick = { TrackpadSession.startAbsolute(ctx, palette) })
            }
            Text("Standard pointer acts like a physical mouse. Absolute aim maps touch directly to the top screen. Use physical buttons to click in aim mode.", style = body)
        }

        PmdDivider()
        NumberSetting("Starting opacity", opacity.toFloat(), 0f..100f, 1f, 0, "%") {
            val percent = it.roundToInt()
            if (percent != opacity) {
                opacity = percent
                Prefs.setTrackpadAltOpacity(ctx, percent)
            }
        }
        Text("Trackpad opens at this opacity. Use the header button to switch between this value and 100%. At 0%, the invisible surface still receives touch.", style = body)
        Text("With IME Pin set to Bottom, tap KB to make room for the top app’s keyboard. Tap Resume trackpad to return.", style = body)
    }
}
