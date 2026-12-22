package dev.popcat19.thorutil

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.audio.AppAudioSnapshot
import dev.popcat19.thorutil.audio.AppVolumeCodec
import dev.popcat19.thorutil.audio.AppVolumeController
import dev.popcat19.thorutil.audio.AppVolumeStore
import dev.popcat19.thorutil.pmd.LocalPmdCardRefocus
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.LocalPmdQuickActions
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDialog
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdListRow
import dev.popcat19.thorutil.pmd.PmdPillToggle
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PmdTextField
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.pmd.controlNest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VolumeCard(epoch: Int = 0, uiActive: Boolean = true) {
    val ctx = LocalContext.current
    val p = LocalPmdPalette.current
    val cardRefocus = LocalPmdCardRefocus.current
    val scope = rememberCoroutineScope()

    var appVolEnabled by remember(epoch) { mutableStateOf(Prefs.appVolumeEnabled(ctx)) }
    var multiSound by remember(epoch) { mutableStateOf(Prefs.multiSound(ctx)) }
    var backVolBind by remember(epoch) { mutableStateOf(Prefs.appVolumeBackVol(ctx)) }
    var link by remember(epoch) { mutableStateOf(Prefs.volumeLink(ctx)) }
    var offset by remember(epoch) { mutableIntStateOf(Prefs.volumeOffset(ctx)) }
    var shizukuOk by remember { mutableStateOf(AppVolumeController.isShizukuAvailable()) }
    // Preference writes change epoch. Keep the focused row mounted during the async refresh.
    var snapshots by remember { mutableStateOf<List<AppAudioSnapshot>>(emptyList()) }
    var audioTick by remember { mutableIntStateOf(0) }
    var showPicker by remember { mutableStateOf(false) }

    fun resyncBottom() = Bg.post { VolumeLink.sync(ctx.applicationContext, force = true) }

    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val listener: () -> Unit = { main.post { audioTick++ } }
        AppVolumeController.addListener(listener)
        onDispose { AppVolumeController.removeListener(listener) }
    }

    LaunchedEffect(epoch) {
        withContext(Dispatchers.IO) { AppVolumeStore.reload(ctx) }
        audioTick++
    }

    LaunchedEffect(uiActive, appVolEnabled, audioTick) {
        shizukuOk = withContext(Dispatchers.IO) { AppVolumeController.isShizukuAvailable() }
        if (uiActive && appVolEnabled && shizukuOk) {
            withContext(Dispatchers.IO) { AppVolumeController.sync(ctx) }
        }
        snapshots = withContext(Dispatchers.IO) { AppVolumeController.snapshots(ctx) }
    }

    LaunchedEffect(uiActive, appVolEnabled) {
        while (uiActive && appVolEnabled) {
            delay(2_500)
            shizukuOk = withContext(Dispatchers.IO) { AppVolumeController.isShizukuAvailable() }
            if (shizukuOk) {
                withContext(Dispatchers.IO) { AppVolumeController.refreshActive(ctx) }
            }
            snapshots = withContext(Dispatchers.IO) { AppVolumeController.snapshots(ctx) }
        }
    }

    val quickActions = LocalPmdQuickActions.current
    val hasOverrides = snapshots.any { !it.entry.isDefault }
    DisposableEffect(quickActions, appVolEnabled, hasOverrides) {
        quickActions?.set(
            SettingsCardId.VOLUME,
            buildList {
                add(
                    PmdQuickAction(
                        glyph = PromptGlyph.X,
                        label = "Add app",
                        enabled = appVolEnabled,
                        style = PmdButtonStyle.CTA,
                    ) { showPicker = true },
                )
                if (hasOverrides) {
                    add(
                        PmdQuickAction(
                            glyph = PromptGlyph.Y,
                            label = "Reset all",
                            style = PmdButtonStyle.DANGER,
                        ) {
                            AppVolumeController.resetAll(ctx)
                            audioTick++
                        },
                    )
                }
            },
        )
        onDispose { quickActions?.clear(SettingsCardId.VOLUME) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader(
            title = "Per-app volume",
            modifier = Modifier.controlNest(),
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
                ) {
                    val overrideCount = snapshots.count { !it.entry.isDefault }
                    if (overrideCount > 0) PmdBadge("$overrideCount")
                    PmdPillToggle(checked = appVolEnabled, label = "Per-app volume", onCheckedChange = { on ->
                        appVolEnabled = on
                        Prefs.setAppVolumeEnabled(ctx, on)
                        KeeperService.sync(ctx.applicationContext)
                        scope.launch {
                            withContext(Dispatchers.IO) { AppVolumeController.sync(ctx.applicationContext, force = true) }
                            audioTick++
                        }
                    })
                }
            },
        )

        if (appVolEnabled && !shizukuOk) {
            Text(
                "Requires Shizuku to read active players and apply per-app gain.",
                style = MaterialTheme.typography.bodySmall,
                color = p.base07,
            )
        }

        SwitchRow(
            title = "Multi-sound",
            subtitle = "Let apps on both screens play audio simultaneously without pausing each other",
            checked = multiSound,
        ) { on ->
            multiSound = on
            Prefs.setMultiSound(ctx, on)
            KeeperService.sync(ctx.applicationContext)
            Bg.post { AppVolumeController.setMultiSound(ctx.applicationContext, on) }
        }

        SwitchRow(
            title = "Back + Vol / D-pad adjusts focused app",
            subtitle = "10% steps on the active screen's app, or the highlighted app in Recents",
            checked = backVolBind,
            enabled = appVolEnabled,
        ) { on ->
            backVolBind = on
            Prefs.setAppVolumeBackVol(ctx, on)
        }

        if (snapshots.isEmpty()) {
            Text(
                "No active audio players or saved overrides yet. Play audio or use Add app (X).",
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            snapshots.forEach { snap ->
                key(snap.pkg) {
                    AppVolumeRow(
                        snap = snap,
                        enabled = appVolEnabled,
                        onPercentChange = { pct ->
                            val next = AppVolumeController.setPercent(ctx, snap.pkg, pct)
                            snapshots = snapshots.map { if (it.pkg == snap.pkg) it.copy(entry = next) else it }
                        },
                        onToggleMute = {
                            val next = AppVolumeController.toggleMute(ctx, snap.pkg)
                            snapshots = snapshots.map { if (it.pkg == snap.pkg) it.copy(entry = next) else it }
                        },
                        onReset = {
                            AppVolumeController.resetPackage(ctx, snap.pkg)
                            audioTick++
                            cardRefocus?.invoke()
                        },
                    )
                }
            }
        }

        PmdDivider()

        PmdCardHeader("Bottom speaker volume")
        SwitchRow(
            title = "Follow media volume",
            subtitle = "Writes ${VolumeLink.KEY} (0–${VolumeLink.MAX})",
            checked = link,
        ) {
            link = it
            Prefs.setVolumeLink(ctx, it)
            KeeperService.sync(ctx.applicationContext)
            if (it) resyncBottom()
        }
        NumberSetting(
            label = "Offset",
            value = offset.toFloat(),
            range = -VolumeLink.MAX.toFloat()..VolumeLink.MAX.toFloat(),
            step = 1f,
            decimals = 0,
            unit = "steps",
            slider = false,
        ) {
            offset = it.toInt()
            Prefs.setVolumeOffset(ctx, offset)
            if (link) resyncBottom()
        }
    }

    if (showPicker) {
        var installed by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
        LaunchedEffect(Unit) {
            installed = withContext(Dispatchers.IO) { AutoLaunch.installedLaunchable(ctx) }
        }
        val existing = remember(snapshots) { snapshots.mapTo(HashSet()) { it.pkg } }
        var query by remember { mutableStateOf("") }
        val filtered = remember(installed, existing, query) {
            val list = installed ?: return@remember emptyList()
            val q = query.trim().lowercase()
            list.filter { (pkg, label) ->
                pkg !in existing && (q.isEmpty() || label.lowercase().contains(q) || pkg.lowercase().contains(q))
            }
        }
        PmdDialog(
            title = "Add app volume override",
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
                    itemsIndexed(filtered, key = { _, item -> item.first }) { index, (pkg, label) ->
                        PmdListRow(
                            first = index == 0,
                            last = index == filtered.lastIndex,
                            title = label,
                            subtitle = pkg,
                            onClick = {
                                AppVolumeController.setPercent(ctx, pkg, 80)
                                audioTick++
                                showPicker = false
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppVolumeRow(
    snap: AppAudioSnapshot,
    enabled: Boolean,
    onPercentChange: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onReset: () -> Unit,
) {
    val p = LocalPmdPalette.current
    val effective = snap.entry.effectivePercent
    val statusText = when {
        snap.entry.muted -> "MUTE"
        else -> "$effective%"
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
        Row(
            modifier = Modifier.fillMaxWidth().controlNest(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    snap.label,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (snap.playing || snap.hasActivePlayer) {
                    Text(
                        if (snap.playing) "Playing" else "Active player",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (snap.playing) p.base06 else p.base04,
                    )
                }
            }
            PmdBadge(
                text = statusText,
                critical = snap.entry.muted,
            )
            PmdButton(
                text = if (snap.entry.muted) "Unmute" else "Mute",
                selected = snap.entry.muted,
                enabled = enabled,
                onClick = onToggleMute,
            )
            if (!snap.entry.isDefault) {
                PmdButton(
                    text = "100%",
                    enabled = enabled,
                    onClick = onReset,
                )
            }
        }
        NumberSetting(
            label = "Level",
            value = effective.toFloat(),
            range = 0f..100f,
            step = 5f,
            decimals = 0,
            unit = "%",
            enabled = enabled,
            slider = true,
        ) { raw ->
            val snapped = AppVolumeCodec.snapPercent(raw, step = 5)
            if (snapped != effective) onPercentChange(snapped)
        }
    }
}
