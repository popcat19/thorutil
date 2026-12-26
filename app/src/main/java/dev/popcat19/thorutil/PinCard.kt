package dev.popcat19.thorutil

import dev.popcat19.thorutil.settings_actions.PinActions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.pmd.LocalPmdQuickActions
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PmdSegmentedRow
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.pmd.PromptGlyph
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PinCard(epoch: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var managed by remember(epoch) { mutableStateOf(Prefs.pinManaged(ctx)) }
    var mode by remember(epoch) { mutableStateOf(Prefs.pinMode(ctx)) }
    var rebindFix by remember(epoch) { mutableStateOf(Prefs.imeRebindFix(ctx)) }
    var live by remember(epoch) { mutableStateOf(PinMode.current(ctx)) }

    fun commit(newManaged: Boolean, newMode: PinMode) {
        managed = newManaged
        mode = newMode
        PinActions.set(ctx, newManaged, newMode) {
            scope.launch {
                delay(300)
                live = PinMode.current(ctx)
            }
        }
    }

    fun rebindNow() = PinActions.rebind(ctx) { live = PinMode.current(ctx) }

    val quickActions = LocalPmdQuickActions.current
    DisposableEffect(quickActions, managed, mode) {
        quickActions?.set(
            SettingsCardId.PIN,
            listOf(
                PmdQuickAction(PromptGlyph.X, if (managed) "Pin off" else "Pin on") {
                    commit(!managed, mode)
                },
                PmdQuickAction(PromptGlyph.Y, "Rebind IME") { rebindNow() },
            ),
        )
        onDispose { quickActions?.clear(SettingsCardId.PIN) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        SwitchRow("Manage IME pinning", managed) { commit(it, mode) }
        val choices = listOf(PinMode.TOP, PinMode.BOTTOM)
        PmdSegmentedRow(
            items = choices.map { it.label },
            selectedIndex = choices.indexOf(mode).coerceAtLeast(0),
            onSelect = { commit(managed, choices[it]) },
        )
        SwitchRow(
            title = "Auto-rebind IME target",
            subtitle = "Fixes missing keyboard after rotation, unlock, or bottom-screen use",
            checked = rebindFix,
        ) {
            rebindFix = it
            PinActions.setAutoRebind(ctx, it)
        }
        Text("System: ${live.label}", style = MaterialTheme.typography.bodySmall)
    }
}
