package dev.popcat19.thorutil.display_chrome

import android.content.Intent
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.PmdActionRow
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdDimen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun GesturePillCard(uiActive: Boolean) {
    val supported = Build.MODEL == "AYN Thor" && Build.VERSION.SDK_INT == 33
    val ctx = LocalContext.current
    val pill = remember { GesturePill() }
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<GesturePill.State?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var checkedSupport by remember { mutableStateOf(false) }
    var aynHidden by remember { mutableStateOf(false) }
    var settingsFailed by remember { mutableStateOf(false) }

    LaunchedEffect(uiActive) {
        if (supported && uiActive) {
            if (!busy) {
                state = withContext(Dispatchers.IO) { pill.state() }
                checkedSupport = true
            }
        }
    }

    DisposableEffect(supported, uiActive) {
        if (!supported || !uiActive) return@DisposableEffect onDispose { }
        val resolver = ctx.contentResolver
        val key = "hide_nav_bar"
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                aynHidden = Settings.Global.getInt(resolver, key, 0) == 1
            }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(key), false, observer)
        observer.onChange(false)
        onDispose { resolver.unregisterContentObserver(observer) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        SwitchRow(
            title = "Hide gesture pill",
            checked = state == GesturePill.State.ENABLED,
            subtitle = "Changes only the pill drawing. Android can keep using the old pill until the navbar is recreated.",
            enabled = supported && state != null && !busy,
        ) { hidden ->
            busy = true
            failed = false
            scope.launch {
                try {
                    val (applied, actual) = withContext(Dispatchers.IO) { pill.setHidden(hidden) to pill.state() }
                    failed = !applied || actual == null
                    state = actual
                } finally {
                    busy = false
                }
            }
        }
        val status = when {
            !supported -> "Available on AYN Thor firmware with Android 13."
            busy -> "Checking gesture pill overlay…"
            failed -> "Could not verify the gesture pill resource."
            !checkedSupport -> "Checking overlay state…"
            state == null -> "Requires root and SystemUI overlay support."
            else -> null
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (aynHidden) {
            Text(
                "AYN also hides the bottom home bar. To show it, turn it on under Gesture navigation bottom home bar settings.",
                style = MaterialTheme.typography.bodySmall,
            )
            PmdActionRow {
                PmdButton("Open AYN Settings", enabled = !busy, onClick = {
                    settingsFailed = runCatching {
                        ctx.startActivity(Intent().setClassName("com.odin.settings", "com.ro.settings.activity.MainSettingsActivity"))
                    }.isFailure
                })
            }
            if (settingsFailed) Text("Could not open AYN Settings.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
