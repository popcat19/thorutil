package dev.popcat19.thorutil.display_chrome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.PmdDimen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Purpose: Choose whether ThorUtil keeps the lower gesture bar hidden and show its live state.
@Composable
internal fun GesturePillCard(prefsEpoch: Int, uiActive: Boolean, onChanged: () -> Unit) {
    val supported = GesturePillKeeper.supported
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hidden = remember(prefsEpoch) { Prefs.gesturePillHidden(ctx) }
    var bar by remember { mutableStateOf<GesturePill.Bar?>(null) }
    var busy by remember { mutableStateOf(true) }

    LaunchedEffect(uiActive, supported) {
        if (supported && uiActive) {
            bar = withContext(Dispatchers.IO) { GesturePill().bar() }
            busy = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        SwitchRow(
            title = "Keep gesture pill hidden",
            checked = hidden,
            subtitle = "Lower screen only. Hides it again after boot, wake or unlock. Edge gestures stay on.",
            enabled = supported && !busy,
        ) { on ->
            busy = true
            Prefs.setGesturePillHidden(ctx, on)
            onChanged()
            KeeperService.sync(ctx)
            scope.launch {
                try {
                    bar = withContext(Dispatchers.IO) { GesturePill().run { if (on) hide() else bar() } }
                } finally {
                    busy = false
                }
            }
        }
        val status = when {
            !supported -> "Available on AYN Thor firmware with Android 13."
            busy -> "Checking the lower screen…"
            bar == null -> "Could not read the lower bar. Needs Shizuku or root."
            bar == GesturePill.Bar.UNSUPPORTED -> "Turn on gesture navigation to use this."
            bar == GesturePill.Bar.SHOWN -> if (hidden) "Still shown. This firmware may not support hiding it." else "Shown now."
            hidden -> "Hidden now."
            else -> "Hidden now. It returns the next time Android shows it."
        }
        Text(status, style = MaterialTheme.typography.bodySmall)
    }
}
