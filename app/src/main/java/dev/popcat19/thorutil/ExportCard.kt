package dev.popcat19.thorutil

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.audio.AppVolumeController
import dev.popcat19.thorutil.audio.AppVolumeStore
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.launcher.LauncherActivity
import dev.popcat19.thorutil.launcher.LauncherSwitch
import dev.popcat19.thorutil.pmd.LocalPmdQuickActions
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDialog
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.recents.RecentsOverlay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExportCard(
    picked: MutableList<Export.Section>,
    onImported: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val allSections = Export.Section.entries
    val selectAllRequester = remember { FocusRequester() }
    val clearRequester = remember { FocusRequester() }
    var pendingFocus by remember { mutableStateOf<FocusRequester?>(null) }
    var pendingImport by remember { mutableStateOf<Export.Import?>(null) }

    LaunchedEffect(pendingFocus) {
        val target = pendingFocus ?: return@LaunchedEffect
        withFrameNanos {}
        runCatching { target.requestFocus() }
        pendingFocus = null
    }

    fun say(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val json = Export.export(ctx, picked.toSet())
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) } }
            }
            say(if (r.isSuccess) "Exported" else "Export failed: ${r.exceptionOrNull()?.message}")
        }
    }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val selected = picked.toSet()
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val json = checkNotNull(ctx.contentResolver.openInputStream(uri)).use { it.readBytes().decodeToString() }
                    Export.stage(json, selected)
                }
            }.onSuccess {
                if (it.affectedSections.isEmpty()) say("No matching settings in config") else pendingImport = it
            }.onFailure { say("Import failed: ${it.message}") }
        }
    }

    fun applyImport(import: Export.Import) {
        pendingImport = null
        val selected = import.affectedSections
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val n = import.apply(Prefs.prefs(ctx))
                    if (Export.Section.VOLUME in selected) {
                        AppVolumeStore.reload(ctx)
                        AppVolumeController.sync(ctx.applicationContext)
                    }
                    KeeperService.sync(ctx.applicationContext)
                    if (Export.Section.MOUSE in selected && Daemon.state().running) Daemon.restart(ctx)
                    if (Export.Section.FAN in selected && FanDaemon.state().running) {
                        if (Prefs.fanManaged(ctx)) FanDaemon.restart(ctx) else FanDaemon.stop(ctx)
                    }
                    if (Export.Section.PERF in selected) {
                        if (Prefs.perfAdaptive(ctx)) {
                            if (!PerfDaemon.state().running) PerfDaemon.start(ctx)
                        } else if (PerfDaemon.state().running) {
                            PerfDaemon.stop(ctx)
                        }
                    }
                    if (Export.Section.AYN in selected && !Prefs.aynScreenLock(ctx)) AynActions.unlock(ctx, notify = false)
                    if (Export.Section.RECENTS in selected && !Prefs.recentsOverlay(ctx)) RecentsOverlay.dismiss()
                    if (Export.Section.LAUNCHER in selected) LauncherSwitch.sync(ctx)
                    if (Export.Section.THEME in selected) LauncherActivity.refreshThemeIfLive()
                    n
                }
            }
            r.onSuccess {
                onImported()
                say("Imported $it settings")
            }.onFailure { say("Import failed: ${it.message}") }
        }
    }

    val quickActions = LocalPmdQuickActions.current
    val hasPicked = picked.isNotEmpty()
    DisposableEffect(quickActions, hasPicked) {
        quickActions?.set(
            SettingsCardId.EXPORT,
            listOf(
                PmdQuickAction(
                    glyph = PromptGlyph.X,
                    label = "Export",
                    enabled = hasPicked,
                    style = PmdButtonStyle.CTA,
                ) { save.launch("thorutil-config.json") },
                PmdQuickAction(
                    glyph = PromptGlyph.Y,
                    label = "Import",
                    enabled = hasPicked,
                ) { open.launch(arrayOf("application/json", "text/plain", "*/*")) },
            ),
        )
        onDispose { quickActions?.clear(SettingsCardId.EXPORT) }
    }

    pendingImport?.let { import ->
        PmdDialog(
            title = "Apply imported config?",
            onDismissRequest = { pendingImport = null },
            dismissLabel = "Cancel",
            quickActions = listOf(
                PmdQuickAction(PromptGlyph.START, "Apply import", style = PmdButtonStyle.CTA) {
                    applyImport(import)
                },
            ),
        ) {
            Text("Sections to restore: ${import.affectedSections.joinToString { it.label }}.", style = MaterialTheme.typography.bodySmall)
            Text(
                "Imported settings can enable features immediately. If restoring audio settings, pause playback or lower the volume first. ThorUtil will not mute media.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader(
            title = "Config",
            trailing = { PmdBadge("${picked.size}/${allSections.size}") },
        )
        Text(
            "Select sections to include when backing up or restoring ThorUtil preferences.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
            PmdButton(
                "Select all",
                enabled = picked.size < allSections.size,
                modifier = Modifier.focusRequester(selectAllRequester),
                onClick = {
                    picked.clear()
                    picked.addAll(allSections)
                    pendingFocus = clearRequester
                },
            )
            PmdButton(
                "Clear",
                enabled = picked.isNotEmpty(),
                modifier = Modifier.focusRequester(clearRequester),
                onClick = {
                    picked.clear()
                    pendingFocus = selectAllRequester
                },
            )
        }
        PmdDivider()
        allSections.forEach { s ->
            val on = s in picked
            SwitchRow(
                title = s.label,
                checked = on,
            ) { checked ->
                if (checked) {
                    if (s !in picked) picked.add(s)
                } else {
                    picked.remove(s)
                }
            }
        }
    }
}
