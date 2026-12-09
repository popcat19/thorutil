package dev.popcat19.thorutil.trackpad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDimen

@Composable
internal fun TrackpadCard() {
    val ctx = LocalContext.current
    val active = TrackpadSession.active
    val starting = TrackpadSession.starting
    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader("Trackpad prototype")
        Text("Use the bottom screen to move the top pointer. Tap to click.", style = MaterialTheme.typography.bodySmall)
        Text("Requires root and overlay permission. Turn off Mouse Emu first.", style = MaterialTheme.typography.bodySmall)
        TrackpadSession.error?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        PmdButton(
            text = if (active) "Stop trackpad" else if (starting) "Starting" else "Start trackpad",
            enabled = !starting,
            onClick = { if (active) TrackpadSession.stop() else TrackpadSession.start(ctx) },
        )
    }
}
