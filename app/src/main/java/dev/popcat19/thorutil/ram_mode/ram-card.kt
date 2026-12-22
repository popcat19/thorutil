package dev.popcat19.thorutil.ram_mode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.AutoLaunch
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.PmdActionRow
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdDialog
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdListRow
import dev.popcat19.thorutil.pmd.PmdTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun RamModeCard(onChange: () -> Unit) {
    val ctx = LocalContext.current
    val supported = RamKernel.supported
    var selected by remember(ctx) { mutableStateOf(RamMode.selectedApp(ctx)) }
    val label = remember(ctx, selected) { selected?.let { RamMode.appLabel(ctx, it) } }
    var showPicker by remember { mutableStateOf(false) }
    var enabled by remember(ctx) { mutableStateOf(RamMode.enabled(ctx)) }
    val status by RamMode.status.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        SwitchRow(
            title = "GPU-usable RAM",
            subtitle = "Move up to 3 GiB into Normal RAM while the selected app is active. Requires root on supported Thor Max firmware.",
            checked = enabled,
            enabled = enabled || supported && label != null,
        ) {
            RamMode.setEnabled(ctx, it)
            RamMode.sync(ctx)
            enabled = it
            KeeperService.sync(ctx)
            onChange()
        }
        Text(label ?: selected ?: "No app selected", style = MaterialTheme.typography.bodyLarge)
        PmdActionRow {
            PmdButton(if (selected == null) "Choose app" else "Change app", onClick = { showPicker = true })
        }
        Text(
            when {
                !supported -> "RAM mode is limited to Thor Max firmware 1.0.0.377."
                status != null -> checkNotNull(status)
                selected != null && label == null -> "The selected app is no longer installed."
                enabled && label != null -> "Checking RAM and $label activity…"
                enabled -> "Choose an app to use RAM mode."
                else -> "Off"
            },
            style = MaterialTheme.typography.bodySmall,
        )
        Text("RAM mode attempts to restore the original layout after the app closes. Blocks still in use can remain in Normal until reboot.", style = MaterialTheme.typography.bodySmall)
    }

    if (showPicker) {
        RamAppPicker(onDismiss = { showPicker = false }) { app ->
            RamMode.selectApp(ctx, app)
            selected = app
            showPicker = false
            if (enabled) KeeperService.sync(ctx)
            onChange()
        }
    }
}

@Composable
private fun RamAppPicker(onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(ctx) {
        apps = withContext(Dispatchers.IO) { AutoLaunch.installedLaunchable(ctx).filter { (app, _) -> validRamPackage(app) } }
    }
    val matches = remember(apps, query) {
        val term = query.trim()
        apps.orEmpty().filter { (app, label) -> label.contains(term, ignoreCase = true) || app.contains(term, ignoreCase = true) }
    }
    PmdDialog(title = "Choose RAM mode app", onDismissRequest = onDismiss) {
        PmdTextField(query, { query = it }, placeholder = "Search apps", modifier = Modifier.fillMaxWidth())
        when {
            apps == null -> Text("Loading installed apps…", style = MaterialTheme.typography.bodySmall)
            matches.isEmpty() -> Text("No matching apps.", style = MaterialTheme.typography.bodySmall)
            else -> LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
            ) {
                itemsIndexed(matches, key = { _, item -> item.first }) { index, (app, label) ->
                    PmdListRow(
                        title = label, subtitle = app, onClick = { onSelect(app) },
                        first = index == 0, last = index == matches.lastIndex,
                    )
                }
            }
        }
    }
}
