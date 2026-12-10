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

@Composable
internal fun DspCard() {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val status by DspController.status.collectAsState()
    val supported = Build.MODEL == "AYN Thor" && Build.VERSION.SDK_INT == 33
    var revision by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(DspStore.Layer.PERSONAL) }
    var editor by remember { mutableStateOf<DspStore.Layer?>(null) }
    var draft by remember { mutableStateOf("") }
    fun save(layer: DspStore.Layer, readText: () -> String) {
        busy = true
        error = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { DspStore.import(ctx, layer, readText()) }
                editor = null
                revision++
                KeeperService.sync(ctx)
            } catch (e: Exception) { error = e.message ?: "Import failed" }
            finally { busy = false }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) save(target) {
            checkNotNull(ctx.contentResolver.openInputStream(uri)).use { stream ->
                val bytes = stream.readNBytes(DspPreset.MAX_BYTES + 1)
                require(bytes.size <= DspPreset.MAX_BYTES) { "Preset too large" }
                bytes.toString(Charsets.UTF_8)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader("DSP")
        Text("Requires the standalone JamesDSP backend. Stop other DSP controllers before enabling. Media is briefly muted during changes. Makeup gain recovers attenuation; bass tapers down at high volume. StereoWide uses a fixed LiveProg matrix; no script import.", style = MaterialTheme.typography.bodySmall)
        for (layer in DspStore.Layer.entries) {
            val source = remember(revision, layer) { DspStore.source(ctx, layer) }
            val enabled = remember(revision, layer) { DspStore.enabled(ctx, layer) }
            val personal = layer == DspStore.Layer.PERSONAL
            Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
                PmdButton(if (personal) "Import APO" else "Import GraphicEQ", onClick = {
                    target = layer
                    open.launch(arrayOf("text/*", "application/octet-stream"))
                }, enabled = supported && !busy)
                PmdButton("Edit text", onClick = {
                    draft = source.orEmpty()
                    error = null
                    editor = layer
                }, enabled = supported && !busy)
            }
            SwitchRow(
                title = if (personal) "Personal EQ" else "Speaker EQ",
                checked = enabled,
                subtitle = if (source == null) "No preset imported" else if (personal) "Supported media routes" else "Built-in speakers only; bypassed with external outputs connected",
                enabled = supported && !busy && source != null,
            ) {
                DspStore.setEnabled(ctx, layer, it)
                revision++
                KeeperService.sync(ctx)
            }
        }
        val makeup = remember(revision) { DspStore.makeup(ctx) }
        val bass = remember(revision) { DspStore.bass(ctx) }
        val wide = remember(revision) { DspStore.wide(ctx) }
        NumberSetting("Makeup gain", makeup.toFloat(), 0f..13f, 1f, 0, "dB", slider = false, enabled = supported && !busy) {
            DspStore.setMakeup(ctx, it.toInt())
            revision++
            KeeperService.sync(ctx)
        }
        Text("Above 7 dB makeup, positive postgain is limited to speaker EQ. Increase gradually; the limiter cannot prevent physical speaker distortion.", style = MaterialTheme.typography.bodySmall)
        NumberSetting("Dynamic speaker bass", bass.toFloat(), 0f..6f, 1f, 0, "dB", slider = false, enabled = supported && !busy) {
            DspStore.setBass(ctx, it.toInt())
            revision++
            KeeperService.sync(ctx)
        }
        SwitchRow("StereoWide 2×", wide, "Speaker only · Thor LiveProg matrix · follows Speaker EQ until set manually", enabled = supported && !busy) {
            DspStore.setWide(ctx, it)
            revision++
            KeeperService.sync(ctx)
        }
        if (status.startsWith("DSP stopped") && DspStore.requested(ctx)) {
            if (DspController.canStopJamesDsp(status)) {
                Text("Conflicting app: JamesDSP (james.dsp). Stopping the app keeps the audio backend installed.", style = MaterialTheme.typography.bodySmall)
                PmdButton("Stop JamesDSP & retry", onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val stopped = withContext(Dispatchers.IO) { DspController.stopJamesDsp() }
                            if (stopped) KeeperService.sync(ctx) else error = "Could not stop JamesDSP (james.dsp)."
                        } finally { busy = false }
                    }
                }, enabled = supported && !busy)
            }
            PmdButton("Retry DSP", onClick = { KeeperService.sync(ctx) }, enabled = supported && !busy)
        }
        Text(if (supported) status else "Available on AYN Thor Android 13", style = MaterialTheme.typography.bodySmall)
        if (editor == null) error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
    editor?.let { layer ->
        val dismiss = { if (!busy) { editor = null; error = null } }
        PmdDialog(
            title = if (layer == DspStore.Layer.PERSONAL) "Edit APO preset" else "Edit GraphicEQ preset",
            onDismissRequest = dismiss,
            confirmButton = { PmdButton("Save", onClick = {
                val text = draft
                save(layer) { text }
            }, enabled = !busy && draft.isNotBlank()) },
            dismissButton = { PmdButton("Cancel", onClick = dismiss, enabled = !busy) },
        ) {
            PmdButton("Paste clipboard", onClick = {
                val text = clipboard.getText()?.text
                when {
                    text.isNullOrBlank() -> error = "Clipboard is empty"
                    text.length > DspPreset.MAX_BYTES -> error = "Preset too large"
                    else -> { draft = text; error = null }
                }
            }, enabled = !busy)
            PmdTextField(
                value = draft,
                onValueChange = { if (it.length <= DspPreset.MAX_BYTES) draft = it else error = "Preset too large" },
                placeholder = if (layer == DspStore.Layer.PERSONAL) "Preamp: 0 dB\nFilter 1: ON PK Fc 1000 Hz Gain -3 dB Q 1" else "GraphicEQ: 100 -4; 1000 -8;",
                maxLines = 8,
                monospace = true,
                isError = error != null,
                enabled = !busy,
            )
            Text("Saving validates the text and turns this layer off until you enable it again.", style = MaterialTheme.typography.bodySmall)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
