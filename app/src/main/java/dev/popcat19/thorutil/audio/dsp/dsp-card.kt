package dev.popcat19.thorutil.audio.dsp

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.NumberSetting
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.PmdActionRow
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDialog
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// Purpose: Stage DSP levels, EQ tuning and preset edits for explicit Apply or Undo.
private enum class Editor { APO, GRAPHIC, BUNDLE }

@Composable
internal fun DspCard() {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val status by DspController.status.collectAsState()
    val supported = Build.MODEL == "AYN Thor" && Build.VERSION.SDK_INT == 33
    var applied by remember { mutableStateOf(DspStore.read(ctx)) }
    var draft by remember { mutableStateOf(applied) }
    var previous by remember { mutableStateOf<DspConfig?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notes by remember { mutableStateOf(emptyList<String>()) }
    var busy by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<Editor?>(null) }
    var text by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<DspConfig?>(null) }
    var showPresets by remember { mutableStateOf(false) }
    var isUndo by remember { mutableStateOf(false) }
    val editable = supported && !busy

    fun stage(mode: Editor, source: String) {
        error = null
        notes = emptyList()
        draft = when (mode) {
            Editor.APO -> draft.stagePersonal(source)
            Editor.GRAPHIC -> { DspPreset.graphic(source); draft.copy(speaker = draft.speaker.copy(graphic = source), speakerEnabled = false) }
            Editor.BUNDLE -> draft.copy(speaker = SpeakerBundle.fromJson(source), speakerEnabled = false)
        }
    }

    fun apply(config: DspConfig) {
        busy = true
        error = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { DspStore.save(ctx, config) }
                previous = applied
                applied = config
                draft = config
                confirm = null
                notes = emptyList()
                KeeperService.sync(ctx)
            } catch (e: Exception) { error = e.message ?: "Apply failed" }
            finally { busy = false }
        }
    }

    var importMode by remember { mutableStateOf(Editor.APO) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val mode = importMode
            busy = true
            error = null
            scope.launch {
                try {
                    val bytes = withContext(Dispatchers.IO) {
                        checkNotNull(ctx.contentResolver.openInputStream(uri)).use { stream ->
                            val max = if (mode == Editor.BUNDLE) SpeakerBundle.MAX_BYTES else DspPreset.MAX_BYTES
                            stream.readNBytes(max + 1).also { require(it.size <= max) { "Preset too large" } }
                        }
                    }
                    if (mode == Editor.BUNDLE) {
                        val result = withContext(Dispatchers.IO) { importSpeaker(bytes) }
                        draft = draft.copy(speaker = result.bundle, speakerEnabled = false)
                        notes = result.notes + "Speaker bundle staged disabled. Review and Apply before enabling."
                    } else stage(mode, bytes.toString(Charsets.UTF_8))
                } catch (e: Exception) { error = e.message ?: "Import failed" }
                finally { busy = false }
            }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val data = draft.speaker.json()
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { checkNotNull(ctx.contentResolver.openOutputStream(uri)).use { it.write(data.toByteArray(Charsets.UTF_8)) } }
                } catch (e: Exception) { error = e.message ?: "Export failed" }
                finally { busy = false }
            }
        }
    }
    fun edit(mode: Editor, source: String) { text = source; error = null; editor = mode }
    fun choose(mode: Editor) {
        importMode = mode
        open.launch(if (mode == Editor.BUNDLE) arrayOf("*/*") else arrayOf("text/*", "application/octet-stream"))
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        Text(if (supported) status else "Available on AYN Thor Android 13", style = MaterialTheme.typography.bodySmall)
        if (status.startsWith("DSP stopped") && applied.requested) {
            PmdActionRow {
                if (DspController.canStopJamesDsp(status)) {
                    PmdButton("Stop JamesDSP & retry", onClick = {
                        busy = true
                        scope.launch {
                            try {
                                if (withContext(Dispatchers.IO) { DspController.stopJamesDsp() }) KeeperService.sync(ctx)
                                else error = "Could not stop JamesDSP (james.dsp)."
                            } finally { busy = false }
                        }
                    }, enabled = editable)
                }
                PmdButton("Retry DSP", onClick = { KeeperService.sync(ctx) }, enabled = editable)
            }
        }
        OutputTuning(draft, editable) { draft = it }
        PmdCardHeader("Equalizers")
        SwitchRow("Personal EQ", draft.personalEnabled,
            if (draft.personal == null) "Load an APO in Presets" else "All supported media outputs",
            enabled = editable && draft.personal != null,
        ) { draft = draft.copy(personalEnabled = it) }
        if (draft.personal != null) {
            TuningSlider("Personal makeup", draft.personalMakeup, PERSONAL_MAKEUP, editable) {
                draft = draft.copy(personalMakeup = it)
            }
            Text("7 dB offsets the EQ headroom. Speaker makeup takes its place when Speaker EQ is active.", style = MaterialTheme.typography.bodySmall)
        }
        SwitchRow("Speaker EQ", draft.speakerEnabled, "Built-in speakers only", enabled = editable) {
            draft = draft.copy(speakerEnabled = it)
        }
        val speaker = draft.speaker
        TuningSlider("Speaker makeup", speaker.makeup, SPEAKER_MAKEUP, editable) {
            draft = draft.copy(speaker = speaker.copy(makeup = it))
        }
        TuningSlider("Dynamic bass", speaker.bass, SPEAKER_BASS, editable) {
            draft = draft.copy(speaker = speaker.copy(bass = it))
        }
        TuningSlider("Quiet bass lift", speaker.quietBassLift, QUIET_BASS_LIFT, editable && speaker.bass > 0) {
            draft = draft.copy(speaker = speaker.copy(quietBassLift = it))
        }
        Text("Dynamic bass lowers overall gain. Quiet lift spends extra headroom and fades out by half volume.", style = MaterialTheme.typography.bodySmall)
        SwitchRow("StereoWide 2×", speaker.wide, "Reserves 3 dB for widening", enabled = editable) {
            draft = draft.copy(speaker = speaker.copy(wide = it))
        }
        PmdActionRow {
            PmdButton(if (showPresets) "Hide presets" else "Presets", onClick = { showPresets = !showPresets }, enabled = !busy)
        }
        if (showPresets) {
            PmdCardHeader("Personal APO")
            PmdActionRow {
                PmdButton("Import APO", onClick = { choose(Editor.APO) }, enabled = editable)
                PmdButton("Edit APO", onClick = { edit(Editor.APO, draft.personal.orEmpty()) }, enabled = editable)
            }
            PmdActionRow {
                PmdButton(
                    "Stage bundled APO",
                    enabled = editable && draft.personal?.trim() != DspPreset.personalSeed,
                    onClick = {
                        stage(Editor.APO, DspPreset.personalSeed)
                        notes = listOf("Bundled APO staged disabled. Turn on Personal EQ and confirm Apply to use it.")
                    },
                )
            }
            PmdCardHeader("Speaker bundle")
            PmdActionRow {
                PmdButton("Import", onClick = { choose(Editor.BUNDLE) }, enabled = editable)
                PmdButton("Export", onClick = { export.launch("thorutil-speaker.json") }, enabled = editable)
                PmdButton("Edit JSON", onClick = { edit(Editor.BUNDLE, draft.speaker.json()) }, enabled = editable)
            }
            PmdActionRow {
                PmdButton("Import GraphicEQ", onClick = { choose(Editor.GRAPHIC) }, enabled = editable)
                PmdButton("Edit curve", onClick = { edit(Editor.GRAPHIC, draft.speaker.graphic) }, enabled = editable)
                PmdButton("Reset", onClick = { draft = draft.copy(speaker = SpeakerBundle.seed, speakerEnabled = false) }, enabled = editable)
            }
        }
        notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        PmdActionRow {
            PmdButton("Apply", onClick = { isUndo = false; confirm = draft; error = null }, enabled = editable && draft != applied)
            PmdButton("Discard", onClick = { draft = applied; notes = emptyList(); error = null }, enabled = editable && draft != applied)
            PmdButton("Undo", onClick = { isUndo = true; confirm = previous; error = null }, enabled = editable && previous != null && draft == applied)
        }
        if (draft != applied) Text("Unapplied changes", style = MaterialTheme.typography.bodySmall)
        if (editor == null && confirm == null) error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
    editor?.let { mode ->
        val dismiss = { editor = null; error = null }
        PmdDialog(
            title = when (mode) { Editor.APO -> "Edit APO"; Editor.GRAPHIC -> "Edit GraphicEQ"; Editor.BUNDLE -> "Edit speaker JSON" },
            onDismissRequest = dismiss,
            confirmButton = { PmdButton("Stage", onClick = {
                try { stage(mode, text); editor = null } catch (e: Exception) { error = e.message ?: "Invalid preset" }
            }, enabled = text.isNotBlank()) },
            dismissButton = { PmdButton("Cancel", onClick = dismiss) },
        ) {
            val max = if (mode == Editor.BUNDLE) DspPreset.MAX_BYTES * 2 else DspPreset.MAX_BYTES
            PmdButton("Paste clipboard", onClick = {
                val pasted = clipboard.getText()?.text
                when {
                    pasted.isNullOrBlank() -> error = "Clipboard is empty"
                    pasted.length > max -> error = "Preset too large"
                    else -> { text = pasted; error = null }
                }
            })
            PmdTextField(text, { if (it.length <= max) text = it else error = "Preset too large" }, maxLines = 8, monospace = true, isError = error != null)
            Text("Stage changes without affecting playback.", style = MaterialTheme.typography.bodySmall)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
    confirm?.let { config ->
        val dismiss = { if (!busy) { confirm = null; error = null } }
        PmdDialog(
            title = if (isUndo) "Undo DSP changes?" else "Apply DSP changes?",
            onDismissRequest = dismiss,
            confirmButton = { PmdButton("Apply", onClick = { apply(config) }, enabled = !busy) },
            dismissButton = { PmdButton("Cancel", onClick = dismiss, enabled = !busy) },
        ) {
            val boosted = DspRoute.outputs.filter { config.level(it) > 100 }
            if (boosted.isNotEmpty()) {
                Text(boosted.joinToString(" · ") { "${it.label} ${config.level(it)}%" }, style = MaterialTheme.typography.labelLarge)
            }
            Text("Pause playback and lower volume first. Boost affects all devices of each selected type. The limiter cannot prevent hearing damage or speaker distortion.", style = MaterialTheme.typography.bodySmall)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun TuningSlider(label: String, value: Int, bounds: IntRange, enabled: Boolean, unit: String = "dB", change: (Int) -> Unit) {
    NumberSetting(label, value.toFloat(), bounds.first.toFloat()..bounds.last.toFloat(), 1f, 0, unit,
        enabled = enabled, inlineRail = true) { change(it.roundToInt().coerceIn(bounds)) }
}

@Composable
private fun OutputTuning(config: DspConfig, editable: Boolean, change: (DspConfig) -> Unit) {
    var selected by remember { mutableStateOf(DspRoute.SPEAKER) }
    PmdCardHeader("Output boost")
    PmdActionRow {
        for (route in DspRoute.outputs) {
            PmdButton("${route.label} ${config.level(route)}%", onClick = { selected = route }, selected = route == selected)
        }
    }
    val level = config.level(selected)
    key(selected) {
        TuningSlider(selected.label, level, OUTPUT_LEVEL, editable, "%") { change(config.withLevel(selected, it)) }
    }
    val low = config.tuning(selected, 1, 10).postgain
    val high = config.tuning(selected, 10, 10).postgain
    val gain = if (low == high) low.asDb() else "${low.asDb()} to ${high.asDb()}"
    Text("Boost ${boostDb(level).asDb()} · Postgain $gain before limiter", style = MaterialTheme.typography.labelLarge)
    Text("100% adds no gain. Boost applies at every media volume, even without EQ. Requires root and JamesDSP 4.01.", style = MaterialTheme.typography.bodySmall)
}
