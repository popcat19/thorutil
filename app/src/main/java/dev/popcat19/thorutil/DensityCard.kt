package dev.popcat19.thorutil

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.Density.Panel
import dev.popcat19.thorutil.pmd.LocalPmdCardRefocus
import dev.popcat19.thorutil.pmd.LocalPmdQuickActions
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PmdTextField
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.pmd.PromptGlyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class DensityPresetRow(val preset: Density.Preset)

@Composable
fun DensityCard(epoch: Int = 0) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val info = remember { mutableStateMapOf<Panel, Density.Info>() }
    val draft = remember { mutableStateMapOf<Panel, Float>() }
    var presets by remember(epoch) { mutableStateOf(Density.presets(ctx).map(::DensityPresetRow)) }
    fun savePresets() = Density.savePresets(ctx, presets.map { it.preset })
    var name by remember { mutableStateOf("") }

    suspend fun refresh() {
        val loaded = withContext(Dispatchers.IO) {
            Panel.entries.mapNotNull { p -> Density.read(p)?.let { p to it } }.toMap()
        }
        loaded.forEach { (p, d) ->
            info[p] = d
            draft[p] = d.effective.toFloat()
        }
    }
    LaunchedEffect(Unit) { refresh() }
    fun act(block: () -> Unit) = scope.launch { withContext(Dispatchers.IO) { block() }; refresh() }
    fun applyDraft() {
        val changes = Panel.entries.mapNotNull { p ->
            val target = draft[p]?.toInt() ?: return@mapNotNull null
            if (target != info[p]?.effective) p to target else null
        }
        if (changes.isNotEmpty()) {
            act { changes.forEach { (p, dpi) -> Density.set(p, dpi) } }
        }
    }
    fun resetBoth() = act { Panel.entries.forEach { Density.reset(it) } }

    val quickActions = LocalPmdQuickActions.current
    val cardRefocus = LocalPmdCardRefocus.current
    val presetNameRequester = remember { FocusRequester() }
    val hasInfo = info.isNotEmpty()
    val hasDraftChanges = Panel.entries.any { p ->
        val d = draft[p]?.toInt()
        val cur = info[p]?.effective
        d != null && cur != null && d != cur
    }
    LaunchedEffect(hasInfo) {
        if (hasInfo) cardRefocus?.invoke()
    }
    DisposableEffect(quickActions, hasInfo, hasDraftChanges) {
        if (hasInfo) {
            quickActions?.set(
                SettingsCardId.DENSITY,
                listOf(
                    PmdQuickAction(PromptGlyph.Y, "Reset both") { resetBoth() },
                    PmdQuickAction(
                        glyph = PromptGlyph.START,
                        label = "Apply",
                        enabled = hasDraftChanges,
                        style = PmdButtonStyle.CTA,
                    ) { applyDraft() },
                ),
            )
        } else {
            quickActions?.clear(SettingsCardId.DENSITY)
        }
        onDispose { quickActions?.clear(SettingsCardId.DENSITY) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader("Display density")
        if (info.isEmpty()) {
            Text("Needs Shizuku or root.", style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        Panel.entries.forEach { p ->
            val i = info[p] ?: return@forEach
            key(p) {
                NumberSetting(
                    "${p.label}: ${i.effective} dpi (phys ${i.physical})",
                    draft[p] ?: i.effective.toFloat(),
                    Density.MIN.toFloat()..Density.MAX.toFloat(), 10f, 0, slider = false,
                ) { draft[p] = it }
            }
        }

        PmdDivider()
        Text("Presets", style = MaterialTheme.typography.titleSmall)
        presets.forEach { row ->
            val pr = row.preset
            key(row) {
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
                        presets = presets - row
                        savePresets()
                        cardRefocus?.invoke()
                    })
                }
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
                modifier = Modifier.weight(1f).focusRequester(presetNameRequester),
            )
            PmdButton("Save", enabled = name.isNotBlank(), onClick = {
                val t = draft[Panel.TOP]?.toInt() ?: return@PmdButton
                val b = draft[Panel.BOTTOM]?.toInt() ?: return@PmdButton
                val presetName = name.trim()
                presets = presets.filter { it.preset.name != presetName } + DensityPresetRow(Density.Preset(presetName, t, b))
                savePresets()
                name = ""
                runCatching { presetNameRequester.requestFocus() }
            })
        }
    }
}
