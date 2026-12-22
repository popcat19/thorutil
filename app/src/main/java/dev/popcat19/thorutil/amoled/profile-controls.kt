// Purpose: Edit the brightness fade and manage local or portable upper-screen profiles.
package dev.popcat19.thorutil.amoled

import android.content.SharedPreferences
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.PmdActionRow
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdTextField
import dev.popcat19.thorutil.pmd.controlNest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProfileEditor(name: String, curve: Curve, fade: Fade, change: (Fade) -> Unit, load: (GammaProfile) -> Unit) {
    val ctx = LocalContext.current
    var editing by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Daily fade", style = MaterialTheme.typography.titleMedium)
        PmdButton("Save profile", {
            draft = name.ifBlank { GammaProfile("Upper", Curve(), Fade()).unique(ProfileStore.list(ctx).map { it.name }.toSet()).name }
            editing = true
        })
        if (name.isNotBlank()) Text(name, maxLines = 1)
    }
    Adjustment("Full through", fade.full, 0, fade.off - 1, label = "${fade.full}%", enabled = fade.off > 1) {
        change(fade.copy(full = it))
    }
    Adjustment("Stock at", fade.off, fade.full + 1, 100, label = "${fade.off}%", enabled = fade.full < 99) {
        change(fade.copy(off = it))
    }
    Text("B previews full strength. Enable a saved profile to follow OS brightness after exit.", style = MaterialTheme.typography.bodySmall)
    if (editing) {
        val clean = draft.trim()
        val exists = ProfileStore.read(ctx, clean) != null
        AlertDialog(
            onDismissRequest = { editing = false },
            containerColor = LocalPmdPalette.current.base01,
            title = { Text("Save upper calibration") },
            text = {
                Column {
                    Text("Profile name")
                    PmdTextField(draft, { if (it.length <= 48 && it.none(Char::isISOControl)) draft = it })
                    if (exists) Text("Replace the saved cuts and fade for $clean?")
                }
            },
            confirmButton = {
                PmdButton(if (exists) "Replace" else "Save", {
                    val profile = GammaProfile(clean, curve.copy(enabled = false), fade)
                    ProfileStore.save(ctx, profile)
                    load(profile)
                    editing = false
                }, enabled = clean.isNotBlank())
            },
            dismissButton = { PmdButton("Cancel", { editing = false }) },
        )
    }
    ProfileLibrary(load)
}

@Composable
internal fun ProfileLibrary(load: ((GammaProfile) -> Unit)? = null) {
    val ctx = LocalContext.current
    val resolver = ctx.contentResolver
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf(ProfileStore.list(ctx)) }
    var active by remember { mutableStateOf(ProfileStore.active(ctx)) }
    var message by remember { mutableStateOf("") }
    var pending by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }
    DisposableEffect(ctx) {
        val prefs = ProfileStore.prefs(ctx)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            list = ProfileStore.list(ctx)
            active = ProfileStore.active(ctx)
            message = ""
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val json = pending
        pending = ""
        if (uri != null && json.isNotEmpty()) scope.launch {
            message = withContext(Dispatchers.IO) {
                runCatching {
                    checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(json.toByteArray()) }
                    "Profile exported"
                }.getOrDefault("Could not export profile")
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    val data = checkNotNull(resolver.openInputStream(uri)).use { it.readNBytes(GammaProfile.MAX_BYTES + 1) }
                    require(data.size <= GammaProfile.MAX_BYTES)
                    GammaProfile.parse(data.decodeToString(throwOnInvalidSequence = true))
                }.getOrNull()
            }
            if (parsed == null) message = "Invalid or unreadable upper profile" else {
                val profile = parsed.unique(ProfileStore.list(ctx).map { it.name }.toSet())
                ProfileStore.save(ctx, profile)
                message = "Imported ${profile.name} · inactive"
            }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().controlNest(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Profiles", style = MaterialTheme.typography.titleMedium)
            PmdButton("Import JSON", { open.launch(arrayOf("application/json", "text/plain")) })
        }
        if (message.isNotEmpty()) Text(message)
        Text(active?.let { "$it · ${ProfileController.status}" } ?: "Daily correction off")
        list.forEach { profile ->
            val enabled = active == profile.name
            val c = profile.curve
            Text("${profile.name} · RGB ${c.red}/${c.green}/${c.blue}% · cutoff ${c.cutoff} · fade ${profile.fade.full}% to ${profile.fade.off}%")
            PmdActionRow {
                if (load != null) PmdButton("Load", { load(profile) })
                PmdButton(if (enabled) "Disable" else "Enable", {
                    ProfileStore.select(ctx, if (enabled) null else profile.name)
                }, enabled = enabled || Build.DISPLAY == FIRMWARE)
                PmdButton("Export", {
                    pending = profile.json()
                    save.launch("thor-upper.json")
                })
                PmdButton("Delete", { deleting = profile.name })
            }
        }
    }
    deleting?.let { name ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete $name?") },
            confirmButton = { PmdButton("Delete", { ProfileStore.delete(ctx, name); deleting = null }) },
            dismissButton = { PmdButton("Cancel", { deleting = null }) })
    }
}
