package dev.popcat19.thorutil.diag

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.LocalPmdQuickActions
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.recents.PromptGlyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DiagCard(
    prefsEpoch: Int,
    uiActive: Boolean,
    onBumpPrefs: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember(prefsEpoch) { mutableStateOf(Prefs.diagTelemetry(ctx)) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var stats by remember { mutableStateOf(DiagLog.stats(ctx)) }

    fun say(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    LaunchedEffect(uiActive, enabled, refreshTick) {
        stats = withContext(Dispatchers.IO) { DiagLog.stats(ctx) }
        if (!uiActive || !enabled) return@LaunchedEffect
        while (true) {
            delay(1500)
            stats = withContext(Dispatchers.IO) { DiagLog.stats(ctx) }
        }
    }

    val exportDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-ndjson"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val data = DiagLog.exportJsonl(ctx)
                    ctx.contentResolver.openOutputStream(uri, "wt")!!.use {
                        it.write(data.toByteArray(Charsets.UTF_8))
                    }
                    data.length
                }
            }
            say(
                if (res.isSuccess) {
                    "Exported ${formatBytes(res.getOrDefault(0).toLong())}"
                } else {
                    "Export failed: ${res.exceptionOrNull()?.message}"
                },
            )
        }
    }

    fun toggleEnabled(next: Boolean) {
        enabled = next
        DiagLog.setEnabled(ctx, next)
        refreshTick++
        onBumpPrefs()
    }

    val quickActions = LocalPmdQuickActions.current
    val hasData = stats.bytes > 0L
    DisposableEffect(quickActions, enabled, hasData) {
        quickActions?.set(
            SettingsCardId.DIAG,
            buildList {
                add(
                    PmdQuickAction(PromptGlyph.X, if (enabled) "Log off" else "Log on") {
                        toggleEnabled(!enabled)
                    },
                )
                if (hasData) {
                    add(
                        PmdQuickAction(PromptGlyph.Y, "Export") {
                            exportDoc.launch(DiagLog.suggestedFilename())
                        },
                    )
                }
            },
        )
        onDispose { quickActions?.clear(SettingsCardId.DIAG) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader(
            title = "Diagnostics",
            trailing = { PmdBadge(if (enabled) "ON" else "OFF") },
        )
        SwitchRow(
            title = "Debug telemetry",
            subtitle = "Logs IME summoning, gamepad/touch component interaction, and layout/scroll transitions to local JSONL + logcat (ThorDiag).",
            checked = enabled,
            onCheckedChange = { toggleEnabled(it) },
        )
        PmdDivider()
        Text(
            "Session: ${stats.eventCount} events · Stored: ${formatBytes(stats.bytes)} (max 1 MB rotating)",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "Logcat tag: ${DiagLog.TAG} · File: files/diag/thorutil-diag.jsonl",
            style = MaterialTheme.typography.labelSmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
            PmdButton(
                "Mark snapshot",
                enabled = enabled,
                onClick = {
                    DiagLog.logSnapshot(ctx, "settings", "manual_mark")
                    refreshTick++
                    say("Snapshot logged")
                },
            )
            PmdButton(
                "Export",
                style = PmdButtonStyle.CTA,
                enabled = hasData,
                onClick = { exportDoc.launch(DiagLog.suggestedFilename()) },
            )
            PmdButton(
                "Clear",
                style = PmdButtonStyle.DANGER,
                enabled = hasData || stats.eventCount > 0L,
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { DiagLog.clear(ctx) }
                        refreshTick++
                        say("Diagnostic logs cleared")
                    }
                },
            )
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
}
