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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.Density.Panel
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DensityCard(epoch: Int = 0) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val info = remember { mutableStateMapOf<Panel, Density.Info>() }
    val draft = remember { mutableStateMapOf<Panel, Float>() }
    var presets by remember(epoch) { mutableStateOf(Density.presets(ctx)) }
    var name by remember { mutableStateOf("") }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        Panel.entries.forEach { p -> Density.read(p)?.let { info[p] = it; draft[p] = it.effective.toFloat() } }
    }
    LaunchedEffect(Unit) { refresh() }
    fun act(block: () -> Unit) = scope.launch { withContext(Dispatchers.IO) { block() }; refresh() }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        Text("Display density", style = MaterialTheme.typography.titleMedium)
        if (info.isEmpty()) {
            Text("Needs Shizuku or root.", style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        Panel.entries.forEach { p ->
            val i = info[p] ?: return@forEach
            NumberSetting(
                "${p.label}: ${i.effective} dpi (phys ${i.physical})",
                draft[p] ?: i.effective.toFloat(),
                Density.MIN.toFloat()..Density.MAX.toFloat(), 10f, 0, slider = false,
            ) { draft[p] = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
            PmdButton(
                "Apply",
                style = PmdButtonStyle.CTA,
                onClick = {
                    act { Panel.entries.forEach { p -> draft[p]?.let { if (it.toInt() != info[p]?.effective) Density.set(p, it.toInt()) } } }
                },
            )
            PmdButton("Reset both", onClick = { act { Panel.entries.forEach { Density.reset(it) } } })
        }

        PmdDivider()
        Text("Presets", style = MaterialTheme.typography.titleSmall)
        presets.forEach { pr ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
            ) {
                Text("${pr.name}: ${pr.top} / ${pr.bottom}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                PmdButton("Apply", onClick = {
                    act { Density.set(Panel.TOP, pr.top); Density.set(Panel.BOTTOM, pr.bottom) }
                })
                PmdButton("Delete", style = PmdButtonStyle.DANGER, onClick = {
                    presets = presets - pr
                    Density.savePresets(ctx, presets)
                })
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            PmdTextField(
                value = name,
                onValueChange = { name = it.take(24) },
                placeholder = "Preset name",
                modifier = Modifier.weight(1f),
            )
            PmdButton("Save", enabled = name.isNotBlank(), onClick = {
                val t = draft[Panel.TOP]?.toInt() ?: return@PmdButton
                val b = draft[Panel.BOTTOM]?.toInt() ?: return@PmdButton
                presets = presets.filter { it.name != name.trim() } + Density.Preset(name.trim(), t, b)
                Density.savePresets(ctx, presets)
                name = ""
            })
        }
    }
}
