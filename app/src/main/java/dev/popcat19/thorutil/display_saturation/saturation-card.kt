package dev.popcat19.thorutil.display_saturation

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.NumberSetting
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.*
import kotlin.math.roundToInt

// Purpose: Adjust both panels with PMD presets, fine steps and momentary original-color comparison.
private class SaturationEditor(private val control: SaturationControl) {
    private val main = Handler(Looper.getMainLooper())
    private var revision = 0
    @Volatile private var latestDrag = 0
    var state by mutableStateOf<SaturationState?>(null)
    var message by mutableStateOf("")
    var comparing by mutableStateOf(false)
    var automatic by mutableStateOf(control.automatic)

    // The release must outlive the card. Queue it behind any pending preview, even on disposal.
    private fun submit(drag: Boolean = false, task: SaturationControl.() -> SaturationState) {
        val id = ++revision
        if (drag) latestDrag = id
        Bg.post {
            if (drag && id != latestDrag) return@post
            val result = runCatching { control.task() }
            main.post update@{
                if (id != revision) return@update
                automatic = control.automatic
                state = result.getOrNull()
                message = result.exceptionOrNull()?.message.orEmpty()
            }
        }
    }

    fun refresh() = submit { inspect() }

    fun change(level: Int) {
        if (comparing) return
        state = state?.copy(level = level)
        submit(drag = true) { apply(level) }
    }

    fun compare(held: Boolean) {
        if (held == comparing) return
        comparing = held
        submit { this.compare(held) }
    }

    fun restore() {
        if (!comparing) submit { this.restore() }
    }

    fun toggleAutomatic(enabled: Boolean) {
        if (!comparing) submit { auto(enabled) ?: inspect() }
    }
}

@Composable
internal fun SaturationCard(uiActive: Boolean) {
    val control = SaturationControl.get(LocalContext.current)
    val editor = remember(control) { SaturationEditor(control) }
    val current = editor.state
    val actions = LocalPmdQuickActions.current
    val refocus = LocalPmdCardRefocus.current
    val ready = current != null && uiActive
    LaunchedEffect(editor, uiActive) { if (uiActive) editor.refresh() }
    LaunchedEffect(ready, editor.message) { if (ready || editor.message.isNotEmpty()) refocus?.invoke() }
    DisposableEffect(actions, editor, ready) {
        if (ready) actions?.set(SettingsCardId.SATURATION, listOf(
            PmdQuickAction(PromptGlyph.Y, "Hold to compare", onHold = editor::compare) {},
        ))
        onDispose { actions?.clear(SettingsCardId.SATURATION) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        if (current == null) {
            Text(editor.message.ifEmpty { "Checking both screens…" }, style = MaterialTheme.typography.bodySmall)
            if (editor.message.isNotEmpty()) PmdActionRow { PmdButton("Check again", editor::refresh) }
        } else {
            val presets = listOf(SaturationControl.DEFAULT_LEVEL, 80, 90, 100)
            Text(
                if (editor.comparing) "Comparing original · ${current.original}%"
                else "Both screens · ${current.level}% · Original ${current.original}%",
                style = MaterialTheme.typography.bodySmall,
            )
            PmdSegmentedRow(presets.map { if (it == 100) "Stock" else "$it%" }, presets.indexOf(current.level),
                { editor.change(presets[it]) })
            NumberSetting("Saturation", current.level.coerceAtMost(100).toFloat(), 0f..100f, 1f, 0, "%") {
                editor.change(it.roundToInt())
            }
            PmdActionRow { PmdButton("Restore original", editor::restore) }
        }
        val subtitle = if (!editor.automatic && ready && current.level <= 100) {
            "Apply ${control.optInLevel(current.level)}% now, at boot and when Shizuku connects."
        } else "Reapply at boot or when Shizuku connects."
        SwitchRow("Apply automatically", editor.automatic, subtitle,
            enabled = editor.automatic || (ready && current.level <= 100), onCheckedChange = editor::toggleAutomatic)
    }
}
