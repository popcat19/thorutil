package dev.popcat19.thorutil.display_chrome

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDimen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun GesturePillCard(uiActive: Boolean) {
    val supported = Build.MODEL == "AYN Thor" && Build.VERSION.SDK_INT == 33
    val pill = remember { GesturePill() }
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<GesturePill.State?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var checkedSupport by remember { mutableStateOf(false) }

    LaunchedEffect(uiActive) {
        if (supported && uiActive && !busy) {
            state = withContext(Dispatchers.IO) { pill.state() }
            checkedSupport = true
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader("Gesture pill")
        SwitchRow(
            title = "Hide gesture pill",
            checked = state == GesturePill.State.ENABLED,
            subtitle = "Changes only the pill drawing. Navigation settings and insets stay as they are.",
            enabled = supported && state != null && !busy,
        ) { hidden ->
            busy = true
            failed = false
            scope.launch {
                try {
                    val (applied, actual) = withContext(Dispatchers.IO) { pill.setHidden(hidden) to pill.state() }
                    state = actual
                    failed = !applied || actual == null
                } finally {
                    busy = false
                }
            }
        }
        val status = when {
            !supported -> "Available on AYN Thor firmware with Android 13."
            busy -> "Applying overlay…"
            failed -> "Could not change the gesture pill overlay."
            !checkedSupport -> "Checking overlay state…"
            state == null -> "Requires root and SystemUI overlay support."
            else -> null
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
