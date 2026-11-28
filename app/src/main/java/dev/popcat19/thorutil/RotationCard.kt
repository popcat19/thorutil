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
fun RotationCard(epoch: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember(epoch) { mutableStateOf(Prefs.rotation(ctx)) }
    var overlay by remember { mutableStateOf(Rotation.canOverlay(ctx)) }
    var hint by remember(epoch) { mutableStateOf(Prefs.rotationHint(ctx)) }
    var bottom by remember(epoch) { mutableStateOf(Prefs.rotationBottom(ctx)) }
    var revCycle by remember(epoch) { mutableStateOf(Prefs.rotationReverseInCycle(ctx)) }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            Text("Display rotation", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            PmdBadge(mode.shortLabel)
        }
        PmdSegmentedRow(
            items = RotationMode.entries.map { it.shortLabel },
            selectedIndex = RotationMode.entries.indexOf(mode).coerceAtLeast(0),
            enabled = overlay,
            onSelect = { idx ->
                val m = RotationMode.entries[idx]
                mode = m
                Prefs.setRotation(ctx, m)
                KeeperService.sync(ctx.applicationContext)
            },
        )
        SwitchRow("Rotate hint when held the other way", hint, enabled = overlay) {
            hint = it
            Prefs.setRotationHint(ctx, it)
            KeeperService.sync(ctx.applicationContext)
        }
        SwitchRow("Bottom screen follows", bottom, enabled = overlay) {
            bottom = it
            Prefs.setRotationBottom(ctx, it)
            KeeperService.sync(ctx.applicationContext)
        }
        SwitchRow("Include Reverse Portrait in tile & hint", revCycle, enabled = overlay) {
            revCycle = it
            Prefs.setRotationReverseInCycle(ctx, it)
        }
        if (!overlay) {
            PmdButton("Grant overlay", onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { Rotation.grantOverlay(ctx) }
                    overlay = Rotation.canOverlay(ctx)
                }
            })
        }
    }
}
