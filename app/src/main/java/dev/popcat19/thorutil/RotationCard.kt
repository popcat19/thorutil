package dev.popcat19.thorutil

import dev.popcat19.thorutil.settings_actions.RotationActions
import dev.popcat19.thorutil.settings_actions.OverlayAccess
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
fun RotationCard(epoch: Int) {
    val ctx = LocalContext.current
    var mode by remember(epoch) { mutableStateOf(Prefs.rotation(ctx)) }
    var overlay by remember { mutableStateOf(Rotation.canOverlay(ctx)) }
    var hint by remember(epoch) { mutableStateOf(Prefs.rotationHint(ctx)) }
    var bottom by remember(epoch) { mutableStateOf(Prefs.rotationBottom(ctx)) }
    var lockLand by remember(epoch) { mutableStateOf(Prefs.rotationLockscreenLandscape(ctx)) }
    var revCycle by remember(epoch) { mutableStateOf(Prefs.rotationReverseInCycle(ctx)) }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdSegmentedRow(
            items = RotationMode.entries.map { it.shortLabel },
            selectedIndex = RotationMode.entries.indexOf(mode).coerceAtLeast(0),
            enabled = overlay,
            onSelect = { idx ->
                val m = RotationMode.entries[idx]
                mode = m
                RotationActions.setMode(ctx, m)
            },
        )
        SwitchRow("Rotate hint when held the other way", hint, enabled = overlay) {
            hint = it
            RotationActions.setHint(ctx, it)
        }
        SwitchRow("Bottom screen follows", bottom, enabled = overlay) {
            bottom = it
            RotationActions.setBottomFollows(ctx, it)
        }
        SwitchRow("Force landscape on lockscreen", lockLand) {
            lockLand = it
            RotationActions.setLockscreenLandscape(ctx, it)
        }
        SwitchRow("Include Reverse Portrait in tile & hint", revCycle, enabled = overlay) {
            revCycle = it
            RotationActions.setReverseInCycle(ctx, it)
        }
        if (!overlay) {
            PmdActionRow {
                PmdButton("Grant overlay", onClick = { OverlayAccess.grant(ctx) { overlay = it } })
            }
        }
    }
}
