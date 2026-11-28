package dev.popcat19.thorutil

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.launcher.LauncherSwitch
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdPillToggle
import dev.popcat19.thorutil.recents.RecentsOverlay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExportCard(onImported: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val picked = remember { mutableStateListOf(*Export.Section.entries.toTypedArray()) }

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
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val json = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                    val n = Export.import(ctx, json, picked.toSet())
                    KeeperService.sync(ctx.applicationContext)
                    if (Daemon.state().running) Daemon.restart(ctx)
                    if (FanDaemon.state().running) FanDaemon.restart(ctx)
                    if (Prefs.perfAdaptive(ctx)) {
                        if (!PerfDaemon.state().running) PerfDaemon.start(ctx)
                    } else if (PerfDaemon.state().running) {
                        PerfDaemon.stop(ctx)
                    }
                    if (!Prefs.aynScreenLock(ctx)) AynActions.unlock(ctx, notify = false)
                    if (!Prefs.recentsOverlay(ctx)) RecentsOverlay.dismiss()
                    LauncherSwitch.sync(ctx)
                    n
                }
            }
            r.onSuccess {
                onImported()
                say("Imported $it settings")
            }.onFailure { say("Import failed: ${it.message}") }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        Text("Config", style = MaterialTheme.typography.titleMedium)
        Export.Section.entries.forEach { s ->
            val on = s in picked
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { if (on) picked.remove(s) else picked.add(s) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
            ) {
                PmdPillToggle(checked = on, onCheckedChange = { if (it) picked.add(s) else picked.remove(s) })
                Text(s.label, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
            PmdButton("Export", style = PmdButtonStyle.CTA, enabled = picked.isNotEmpty(), onClick = {
                save.launch("thorutil-config.json")
            })
            PmdButton("Import", enabled = picked.isNotEmpty(), onClick = {
                open.launch(arrayOf("application/json", "text/plain", "*/*"))
            })
        }
    }
}
