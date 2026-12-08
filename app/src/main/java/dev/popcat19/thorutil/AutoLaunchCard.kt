package dev.popcat19.thorutil

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.pmd.LocalPmdQuickActions
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdBentoGrid
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDialog
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdInlineChoice
import dev.popcat19.thorutil.pmd.PmdListRow
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PmdTextField
import dev.popcat19.thorutil.pmd.PmdTileSpan
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.pmd.PromptGlyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AutoLaunchCard(epoch: Int = 0) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember(epoch) { mutableStateOf(AutoLaunch.list(ctx)) }
    var showPicker by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    fun update(next: List<ManagedApp>) {
        apps = next
        AutoLaunch.save(ctx, next)
        KeeperService.sync(ctx.applicationContext)
    }

    fun runBootNow() {
        status = "Applying whitelist & launching..."
        scope.launch {
            withContext(Dispatchers.IO) { AutoLaunch.runBootLaunch(ctx) }
            status = "Whitelist applied and boot apps checked"
        }
    }

    val quickActions = LocalPmdQuickActions.current
    val hasApps = apps.isNotEmpty()
    DisposableEffect(quickActions, hasApps) {
        quickActions?.set(
            SettingsCardId.AUTOLAUNCH,
            buildList {
                if (hasApps) add(PmdQuickAction(PromptGlyph.X, "Run now") { runBootNow() })
                add(PmdQuickAction(PromptGlyph.Y, "Add app", style = PmdButtonStyle.CTA) { showPicker = true })
            },
        )
        onDispose { quickActions?.clear(SettingsCardId.AUTOLAUNCH) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader(
            title = "Boot & background apps",
            trailing = if (apps.isNotEmpty()) {
                { PmdBadge("${apps.size}") }
            } else null,
        )
        Text(
            "Whitelists battery/standby, launches at boot then returns home, and watches keep-alive apps (equalizers, proxies, VPNs).",
            style = MaterialTheme.typography.bodySmall,
        )
        if (apps.isEmpty()) {
            Text("No managed apps yet.", style = MaterialTheme.typography.bodySmall)
        } else {
            val appOccurrences = mutableMapOf<String, Int>()
            apps.forEachIndexed { idx, app ->
                if (idx > 0) PmdDivider()
                val occurrence = appOccurrences.getOrDefault(app.pkg, 0)
                appOccurrences[app.pkg] = occurrence + 1
                key(app.pkg to occurrence) {
                    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge)
                                Text(app.pkg, style = MaterialTheme.typography.bodySmall)
                            }
                            PmdButton("Remove", style = PmdButtonStyle.DANGER, onClick = {
                                update(apps.filterNot { it.pkg == app.pkg })
                            })
                        }
                        PmdBentoGrid(gap = PmdDimen.space0md) {
                            tile(PmdTileSpan.HALF) {
                                PmdInlineChoice(
                                    label = "Boot",
                                    checked = app.onBoot,
                                    spaceBetween = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    onCheckedChange = { v ->
                                        update(apps.map { if (it.pkg == app.pkg) it.copy(onBoot = v) else it })
                                    },
                                )
                            }
                            tile(PmdTileSpan.HALF) {
                                PmdInlineChoice(
                                    label = "Keep alive",
                                    checked = app.keepAlive,
                                    spaceBetween = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    onCheckedChange = { v ->
                                        update(apps.map { if (it.pkg == app.pkg) it.copy(keepAlive = v) else it })
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }

    if (showPicker) {
        var installed by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
        LaunchedEffect(Unit) {
            installed = withContext(Dispatchers.IO) { AutoLaunch.installedLaunchable(ctx) }
        }
        val existing = remember(apps) { apps.map { it.pkg }.toSet() }
        var query by remember { mutableStateOf("") }
        val filtered = remember(installed, existing, query) {
            val list = installed ?: return@remember emptyList()
            val q = query.trim().lowercase()
            list.filter { (pkg, label) ->
                pkg !in existing && (q.isEmpty() || label.lowercase().contains(q) || pkg.lowercase().contains(q))
            }
        }
        PmdDialog(
            title = "Add background app",
            onDismissRequest = { showPicker = false },
        ) {
            PmdTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search apps",
                modifier = Modifier.fillMaxWidth(),
            )
            if (installed == null) {
                Text("Loading installed apps...", style = MaterialTheme.typography.bodySmall)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
                ) {
                    items(filtered, key = { it.first }) { (pkg, label) ->
                        PmdListRow(
                            title = label,
                            subtitle = pkg,
                            onClick = {
                                val added = ManagedApp(pkg = pkg, label = label)
                                update(apps + added)
                                Bg.post { AutoLaunch.whitelist(pkg) }
                                showPicker = false
                            },
                        )
                    }
                }
            }
        }
    }
}
