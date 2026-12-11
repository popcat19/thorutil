package dev.popcat19.thorutil.audio.dsp

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.NumberSetting
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDialog
import dev.popcat19.thorutil.pmd.PmdTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        PmdCardHeader("DSP")
        Text("Requires the standalone JamesDSP backend. Pause playback or lower volume before applying changes: sound level can jump. No automatic media mute.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
            PmdButton("Import APO", onClick = { choose(Editor.APO) }, enabled = editable)
            PmdButton("Edit APO", onClick = { edit(Editor.APO, draft.personal.orEmpty()) }, enabled = editable)
        }
        PmdButton(
            "Stage bundled APO",
            enabled = editable && draft.personal?.trim() != DspPreset.personalSeed,
            onClick = {
                stage(Editor.APO, DspPreset.personalSeed)
                notes = listOf("Bundled APO staged disabled. Turn on Personal EQ and confirm Apply to use it.")
            },
        )
        SwitchRow("Personal EQ", draft.personalEnabled, if (draft.personal == null) "No preset loaded" else "Supported media routes", enabled = editable && draft.personal != null) {
            draft = draft.copy(personalEnabled = it)
        }
        PmdCardHeader("Speaker bundle")
        Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
            PmdButton("Import", onClick = { choose(Editor.BUNDLE) }, enabled = editable)
            PmdButton("Export", onClick = { export.launch("thorutil-speaker.json") }, enabled = editable)
            PmdButton("Edit JSON", onClick = { edit(Editor.BUNDLE, draft.speaker.json()) }, enabled = editable)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
            PmdButton("Import GraphicEQ", onClick = { choose(Editor.GRAPHIC) }, enabled = editable)
            PmdButton("Edit curve", onClick = { edit(Editor.GRAPHIC, draft.speaker.graphic) }, enabled = editable)
            PmdButton("Reset", onClick = { draft = draft.copy(speaker = SpeakerBundle.seed, speakerEnabled = false) }, enabled = editable)
        }
        SwitchRow("Speaker EQ", draft.speakerEnabled, "Built-in speakers only; includes all tuning below", enabled = editable) { draft = draft.copy(speakerEnabled = it) }
        NumberSetting("Makeup gain", draft.speaker.makeup.toFloat(), 0f..13f, 1f, 0, "dB", slider = false, enabled = editable) {
            draft = draft.copy(speaker = draft.speaker.copy(makeup = it.toInt()))
        }
        NumberSetting("Dynamic speaker bass", draft.speaker.bass.toFloat(), 0f..6f, 1f, 0, "dB", slider = false, enabled = editable) {
            draft = draft.copy(speaker = draft.speaker.copy(bass = it.toInt()))
        }
        NumberSetting("Quiet bass lift", draft.speaker.quietBassLift.toFloat(), 0f..MAX_QUIET_BASS_LIFT.toFloat(), 1f, 0, "dB", slider = false, enabled = editable && draft.speaker.bass > 0) {
            draft = draft.copy(speaker = draft.speaker.copy(quietBassLift = it.toInt()))
        }
        Text("Adds bass at low speaker volume using some DSP headroom. Fades out by half volume.", style = MaterialTheme.typography.bodySmall)
        SwitchRow("StereoWide 2×", draft.speaker.wide, "Fixed Thor LiveProg matrix", enabled = editable) {
            draft = draft.copy(speaker = draft.speaker.copy(wide = it))
        }
        notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
            PmdButton("Apply", onClick = { isUndo = false; confirm = draft; error = null }, enabled = editable && draft != applied)
            PmdButton("Discard", onClick = { draft = applied; notes = emptyList(); error = null }, enabled = editable && draft != applied)
            PmdButton("Undo", onClick = { isUndo = true; confirm = previous; error = null }, enabled = editable && previous != null && draft == applied)
        }
        if (draft != applied) Text("Unapplied changes", style = MaterialTheme.typography.bodySmall)
        if (status.startsWith("DSP stopped") && applied.requested) {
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
        Text(if (supported) status else "Available on AYN Thor Android 13", style = MaterialTheme.typography.bodySmall)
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
            Text("Pause playback or lower volume first. The limiter cannot prevent physical speaker distortion.", style = MaterialTheme.typography.bodySmall)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
