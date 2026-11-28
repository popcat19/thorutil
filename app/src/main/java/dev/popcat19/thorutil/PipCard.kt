package dev.popcat19.thorutil

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdSegmentedRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PipCard(epoch: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember(epoch) { mutableStateOf(Prefs.pipFixMode(ctx)) }
    var overlay by remember { mutableStateOf(Rotation.canOverlay(ctx)) }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            Text("Bottom screen PiP", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            PmdBadge(mode.shortLabel)
        }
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
                Prefs.setPipFixMode(ctx, m)
                if (m == PipFixMode.OVERLAY && !overlay) {
                    scope.launch {
                        withContext(Dispatchers.IO) { Rotation.grantOverlay(ctx) }
                        overlay = Rotation.canOverlay(ctx)
                        KeeperService.sync(ctx.applicationContext)
                    }
                } else {
                    KeeperService.sync(ctx.applicationContext)
                }
            },
        )
        if (mode == PipFixMode.OVERLAY && !overlay) {
            PmdButton("Grant overlay", onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { Rotation.grantOverlay(ctx) }
                    overlay = Rotation.canOverlay(ctx)
                    KeeperService.sync(ctx.applicationContext)
                }
            })
        }
    }
}
