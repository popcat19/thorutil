package dev.popcat19.thorutil.audio.dsp

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.NumberSetting
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.PmdActionRow
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDialog
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PmdTextField
import dev.popcat19.thorutil.pmd.PromptGlyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// Purpose: Tune sliders live after one session warning and stage EQ switches and presets.
private var tuningAccepted = false
private data class PendingEdit(val label: String, val value: String, val cancel: () -> Unit, val commit: () -> Unit)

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
    var pending by remember { mutableStateOf<PendingEdit?>(null) }
    var showPresets by remember { mutableStateOf(false) }
    var lastGesture by remember { mutableStateOf<Any?>(null) }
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

    fun saveLive(next: DspConfig, nextDraft: DspConfig, gesture: Any) {
        error = null
        try {
            val sync = applied.requested != next.requested
            DspStore.saveSliders(ctx, next)
            if (lastGesture !== gesture) previous = applied
            lastGesture = gesture
            applied = next
            draft = nextDraft
            if (sync) KeeperService.sync(ctx)
        } catch (e: Exception) { error = e.message ?: "Tuning failed" }
    }

    fun tune(label: String, value: String, gesture: Any, update: (DspConfig) -> DspConfig) {
        if (!editable || pending != null) return
        val before = draft
        val nextDraft = update(before)
        val next = update(applied)
        if (nextDraft == before && next == applied) return
        if (tuningAccepted) saveLive(next, nextDraft, gesture)
        else {
            draft = nextDraft
            pending = PendingEdit(label, value, { draft = before }) {
                draft = before
                saveLive(next, nextDraft, gesture)
            }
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
                lastGesture = null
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
        OutputTuning(applied.copy(levels = draft.levels), editable) { route, level, gesture ->
            tune(route.label, "$level%", gesture) { it.withLevel(route, level) }
        }
        PmdCardHeader("Equalizers")
        SwitchRow("Personal EQ", draft.personalEnabled,
            if (draft.personal == null) "Load an APO in Presets" else "All supported media outputs",
            enabled = editable && draft.personal != null,
        ) { draft = draft.copy(personalEnabled = it) }
        if (draft.personal != null) {
            TuningSlider("Personal makeup", draft.personalMakeup, PERSONAL_MAKEUP, editable) { value, gesture ->
                tune("Personal makeup", "$value dB", gesture) { config -> config.copy(personalMakeup = value) }
            }
            Text("7 dB offsets the EQ headroom. Speaker makeup takes its place when Speaker EQ is active.", style = MaterialTheme.typography.bodySmall)
        }
        SwitchRow("Speaker EQ", draft.speakerEnabled, "Built-in speakers only", enabled = editable) {
            draft = draft.copy(speakerEnabled = it)
        }
        val speaker = draft.speaker
        TuningSlider("Speaker makeup", speaker.makeup, SPEAKER_MAKEUP, editable) { value, gesture ->
            tune("Speaker makeup", "$value dB", gesture) { config -> config.copy(speaker = config.speaker.copy(makeup = value)) }
        }
        TuningSlider("Dynamic bass", speaker.bass, SPEAKER_BASS, editable) { value, gesture ->
            tune("Dynamic bass", "$value dB", gesture) { config -> config.copy(speaker = config.speaker.copy(bass = value)) }
        }
        TuningSlider("Quiet bass lift", speaker.quietBassLift, QUIET_BASS_LIFT, editable && (speaker.bass > 0 || applied.speaker.bass > 0)) { value, gesture ->
            tune("Quiet bass lift", "$value dB", gesture) { config -> config.copy(speaker = config.speaker.copy(quietBassLift = value)) }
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
                        notes = listOf("Bundled APO staged disabled. Turn on Personal EQ and tap Apply to use it.")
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
            PmdButton("Apply", onClick = {
                val target = draft
                if (tuningAccepted) apply(target)
                else pending = PendingEdit("EQ changes", "Apply", {}) { apply(target) }
            }, enabled = editable && draft != applied)
            PmdButton("Discard", onClick = { draft = applied; notes = emptyList(); error = null }, enabled = editable && draft != applied)
            PmdButton("Undo", onClick = {
                previous?.let { target ->
                    if (lastGesture != null) saveLive(target, draft.undoSlider(applied, target), Any())
                    else apply(target)
                }
            }, enabled = editable && previous != null && previous != applied && (draft == applied || lastGesture != null))
        }
        if (draft != applied) Text("Switches and presets are staged. Sliders remain live.", style = MaterialTheme.typography.bodySmall)
        if (editor == null && pending == null) error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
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
    pending?.let { edit ->
        val cancel = {
            if (pending === edit) {
                pending = null
                edit.cancel()
            }
        }
        PmdDialog(
            title = "Live DSP tuning",
            compact = true,
            onDismissRequest = cancel,
            dismissLabel = "Cancel",
            quickActions = listOf(PmdQuickAction(PromptGlyph.START, "Continue", style = PmdButtonStyle.CTA) {
                if (pending === edit) {
                    pending = null
                    tuningAccepted = true
                    edit.commit()
                }
            }),
        ) {
            Column(
                modifier = Modifier.focusable().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
            ) {
                PmdCardHeader(edit.label) { PmdBadge(edit.value) }
                Text("Lower the volume first. Sound can jump, especially on headphones.", style = MaterialTheme.typography.bodyMedium)
                Text("Sliders save live. This prompt returns after an app restart.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun TuningSlider(
    label: String, value: Int, bounds: IntRange, enabled: Boolean, unit: String = "dB",
    change: (Int, Any) -> Unit,
) {
    // A rail drag or controller editing session counts as one Undo step. Taps stand alone.
    var gesture by remember { mutableStateOf<Any?>(null) }
    NumberSetting(label, value.toFloat(), bounds.first.toFloat()..bounds.last.toFloat(), 1f, 0, unit,
        enabled = enabled, inlineRail = true, onEditingChange = { gesture = if (it) Any() else null },
    ) { change(it.roundToInt().coerceIn(bounds), gesture ?: Any()) }
}

@Composable
private fun OutputTuning(config: DspConfig, editable: Boolean, change: (DspRoute, Int, Any) -> Unit) {
    var selected by remember { mutableStateOf(DspRoute.SPEAKER) }
    PmdCardHeader("Output boost")
    PmdActionRow {
        for (route in DspRoute.outputs) {
            PmdButton("${route.label} ${config.level(route)}%", onClick = { selected = route }, selected = route == selected)
        }
    }
    val level = config.level(selected)
    key(selected) {
        TuningSlider(selected.label, level, OUTPUT_LEVEL, editable, "%") { value, gesture -> change(selected, value, gesture) }
    }
    val low = config.tuning(selected, 1, 10).postgain
    val high = config.tuning(selected, 10, 10).postgain
    val gain = if (low == high) low.asDb() else "${low.asDb()} to ${high.asDb()}"
    Text("Boost ${boostDb(level).asDb()} · Postgain $gain before limiter", style = MaterialTheme.typography.labelLarge)
    Text("Sliders save live. Boost applies to all devices of this type, even without EQ. Requires root and JamesDSP 4.01.", style = MaterialTheme.typography.bodySmall)
}
