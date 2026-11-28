package dev.popcat19.thorutil

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.pmd.PmdBadge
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            Text("Adaptive performance", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            live?.let {
                PmdBadge(if (it.running) PerfDaemon.modeName(it.mode) else "OFF")
            }
        }
        SwitchRow(
            title = "Adaptive Odin profile",
            subtitle = "Scales Odin performance_mode (Normal / Performance / High) from live CPU and GPU demand without throttling peak clocks",
            checked = enabled,
        ) {
            enabled = it
            Prefs.setPerfAdaptive(ctx, it)
            Bg.post {
                if (it) PerfDaemon.start(ctx) else PerfDaemon.stop(ctx)
                KeeperService.sync(ctx.applicationContext)
            }
        }
        live?.let {
            val status = if (!it.running) "Daemon not running"
            else "${PerfDaemon.modeName(it.mode)} · CPU ${it.cpuPct}% (peak ${it.corePct}%) · GPU ${it.gpuPct}%"
            Text(status, style = MaterialTheme.typography.bodySmall)
        }
    }
}
