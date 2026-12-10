package dev.popcat19.thorutil.audio.dsp

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDimen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DspCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by DspController.status.collectAsState()
    val supported = Build.MODEL == "AYN Thor" && Build.VERSION.SDK_INT == 33
    var revision by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(DspStore.Layer.PERSONAL) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            val layer = target
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val text = checkNotNull(ctx.contentResolver.openInputStream(uri)).use { stream ->
                            val bytes = stream.readNBytes(DspPreset.MAX_BYTES + 1)
                            require(bytes.size <= DspPreset.MAX_BYTES) { "Preset too large" }
                            bytes.toString(Charsets.UTF_8)
                        }
                        DspStore.import(ctx, layer, text)
                    }
                    error = null
                    revision++
                    KeeperService.sync(ctx)
                } catch (e: Exception) { error = e.message ?: "Import failed" }
                finally { busy = false }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader("DSP")
        Text("Requires the standalone JamesDSP backend. Stop other DSP controllers before enabling. Experimental EQ uses −7 dB postgain, no boost or scripts.", style = MaterialTheme.typography.bodySmall)
        for (layer in DspStore.Layer.entries) {
            val source = remember(revision, layer) { DspStore.source(ctx, layer) }
            val enabled = remember(revision, layer) { DspStore.enabled(ctx, layer) }
            val personal = layer == DspStore.Layer.PERSONAL
            PmdButton(if (personal) "Import APO bell preset" else "Import GraphicEQ text", onClick = {
                target = layer
                open.launch(arrayOf("text/*", "application/octet-stream"))
            }, enabled = supported && !busy)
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
        if (status.startsWith("DSP stopped") && DspStore.requested(ctx)) {
            PmdButton("Retry DSP", onClick = { KeeperService.sync(ctx) }, enabled = supported && !busy)
        }
        Text(if (supported) status else "Available on AYN Thor Android 13", style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}
