package dev.popcat19.thorutil.trackpad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.NumberSetting
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDimen
import kotlin.math.roundToInt

@Composable
internal fun TrackpadCard() {
    val ctx = LocalContext.current
    val palette = LocalPmdPalette.current
    val active = TrackpadSession.active
    val starting = TrackpadSession.starting
    var opacity by remember(ctx) { mutableIntStateOf(Prefs.trackpadAltOpacity(ctx)) }
    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader("Trackpad prototype")
        Text("Slide to move the top pointer. Tap with one finger for left-click, two for right-click, or three for middle-click. Slide with two fingers to scroll.", style = MaterialTheme.typography.bodySmall)
        Text("Flat motion is used when ThorUtil accessibility is on. Use the standard pointer for apps that need a physical-style mouse.", style = MaterialTheme.typography.bodySmall)
        Text("Requires root and overlay permission. Turn off Mouse Emu first.", style = MaterialTheme.typography.bodySmall)
        TrackpadSession.error?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        NumberSetting("Alternate opacity", opacity.toFloat(), 0f..100f, 1f, 0, "%") {
            val percent = it.roundToInt()
            if (percent != opacity) {
                opacity = percent
                Prefs.setTrackpadAltOpacity(ctx, percent)
            }
        }
        Text("0% hides the touch surface. The header and Exit stay visible.", style = MaterialTheme.typography.bodySmall)
        Text("With IME pin set to Bottom, tap KB to uncover the keyboard requested by the top app.", style = MaterialTheme.typography.bodySmall)
        PmdButton(
            text = if (active) "Stop trackpad" else if (starting) "Starting" else "Start trackpad",
            enabled = !starting,
            onClick = { if (active) TrackpadSession.stop() else TrackpadSession.start(ctx, palette) },
        )
        if (!active && !starting) {
            PmdButton(text = "Start standard pointer", onClick = { TrackpadSession.start(ctx, palette, flat = false) })
            PmdButton(text = "Start absolute aim", onClick = { TrackpadSession.startAbsolute(ctx, palette) })
            Text("Absolute aim maps touch directly to the top screen. No touch clicks or shoulder remaps.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
