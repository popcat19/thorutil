package dev.popcat19.thorutil

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdPillToggle
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PmdSegmentedRow
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.recents.PromptGlyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        Prefs.setPin(ctx, newManaged, newMode)
        scope.launch {
            withContext(Dispatchers.IO) {
                if (newManaged) PinMode.apply(newMode)
                KeeperService.sync(ctx.applicationContext)
            }
            delay(300)
            live = PinMode.current(ctx)
        }
    }

    fun rebindNow() {
        scope.launch {
            withContext(Dispatchers.IO) { PinMode.rebindIme(ctx) }
            live = PinMode.current(ctx)
        }
    }

    val quickActions = LocalPmdQuickActions.current
    DisposableEffect(quickActions) {
        quickActions?.set(
            SettingsCardId.PIN,
            listOf(PmdQuickAction(PromptGlyph.X, "Rebind IME") { rebindNow() }),
        )
        onDispose { quickActions?.clear(SettingsCardId.PIN) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            Text("Keep IME pin", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            PmdBadge(live.label)
            PmdPillToggle(checked = managed, onCheckedChange = { commit(it, mode) })
        }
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
            Prefs.setImeRebindFix(ctx, it)
            KeeperService.sync(ctx.applicationContext)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            Text("System: ${live.label}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            PmdButton("Rebind IME", onClick = { rebindNow() })
        }
    }
}
