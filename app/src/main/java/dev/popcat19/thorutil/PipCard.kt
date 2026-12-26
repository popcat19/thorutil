package dev.popcat19.thorutil

import dev.popcat19.thorutil.settings_actions.PipActions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.pmd.PmdActionRow
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdSegmentedRow

@Composable
fun PipCard(epoch: Int) {
    val ctx = LocalContext.current
    var mode by remember(epoch) { mutableStateOf(Prefs.pipFixMode(ctx)) }
    var overlay by remember { mutableStateOf(Rotation.canOverlay(ctx)) }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        Text(
            when (mode) {
                PipFixMode.OFF -> "Stock Android 13 ignores taps on bottom-screen PiP windows."
                PipFixMode.OVERLAY -> "Tap bottom PiP for play/pause, expand, move to top, or close. Double-tap expands."
                PipFixMode.MOVE_TOP -> "Moves bottom-screen PiP to the top screen so native drag, resize, and menu work."
            },
            style = MaterialTheme.typography.bodySmall,
        )
        PmdSegmentedRow(
            items = PipFixMode.entries.map { it.shortLabel },
            selectedIndex = PipFixMode.entries.indexOf(mode).coerceAtLeast(0),
            onSelect = { idx ->
                val m = PipFixMode.entries[idx]
                mode = m
                PipActions.setMode(ctx, m) { overlay = it }
            },
        )
        if (mode == PipFixMode.OVERLAY && !overlay) {
            PmdActionRow {
                PmdButton("Grant overlay", onClick = { PipActions.grantOverlay(ctx) { overlay = it } })
            }
        }
    }
}
