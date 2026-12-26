package dev.popcat19.thorutil

import dev.popcat19.thorutil.settings_actions.PerfActions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.pmd.PmdDimen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun PerfCard(epoch: Int = 0, uiActive: Boolean = true) {
    val ctx = LocalContext.current
    var enabled by remember(epoch) { mutableStateOf(Prefs.perfAdaptive(ctx)) }
    var live by remember { mutableStateOf<PerfDaemon.State?>(null) }

    LaunchedEffect(enabled, uiActive) {
        if (!enabled) {
            live = null
            return@LaunchedEffect
        }
        while (uiActive) {
            live = withContext(Dispatchers.IO) { PerfDaemon.state() }
            delay(2000)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        SwitchRow(
            title = "Adaptive Odin profile",
            subtitle = "Scales Odin performance_mode (Normal / Performance / High) from live CPU and GPU demand without throttling peak clocks",
            checked = enabled,
        ) {
            enabled = it
            PerfActions.setAdaptive(ctx, it)
        }
        live?.let {
            val status = if (!it.running) "Daemon not running"
            else "${PerfDaemon.modeName(it.mode)} · CPU ${it.cpuPct}% (peak ${it.corePct}%) · GPU ${it.gpuPct}%"
            Text(status, style = MaterialTheme.typography.bodySmall)
        }
    }
}
