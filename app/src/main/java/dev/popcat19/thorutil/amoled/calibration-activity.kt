// Purpose: Keep upper-panel preview controls in a separate lower display task.
package dev.popcat19.thorutil.amoled

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdColor
import dev.popcat19.thorutil.pmd.PmdTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val FIRMWARE = "Thor_V1.0.0.377_20260206_165408_user"

private fun Context.bothOn(): Boolean {
    val manager = getSystemService(DisplayManager::class.java)
    return manager.getDisplay(AynActions.TOP)?.state == Display.STATE_ON &&
        manager.getDisplay(AynActions.BOTTOM)?.state == Display.STATE_ON
}

private fun Context.launchTask(target: Class<out Activity>, screen: Int): Boolean = runCatching {
    check(bothOn())
    val options = ActivityOptions.makeBasic().setLaunchDisplayId(screen)
    startActivity(Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options.toBundle())
}.onFailure { Toast.makeText(this, "Keep both screens on to calibrate", Toast.LENGTH_SHORT).show() }.isSuccess

@Composable
internal fun CalibrationCard() {
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PmdCardHeader("AMOLED calibration")
        Text("Preview upper-screen shadow tint for five minutes. Requires root and Thor firmware .377.")
        PmdButton("Open lower controls", enabled = Build.DISPLAY == FIRMWARE, onClick = {
            if (ctx.launchTask(CalibrationActivity::class.java, AynActions.BOTTOM) && ctx.display?.displayId == AynActions.TOP) {
                (ctx as? Activity)?.moveTaskToBack(true)
            }
        })
    }
}

class CalibrationActivity : ComponentActivity() {
    private var session by mutableStateOf<CalibrationSession?>(null)
    private var curve by mutableStateOf(Curve())
    private var message by mutableStateOf("")
    private var deadline by mutableLongStateOf(0L)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            BackHandler { finishAndRemoveTask() }
            PmdTheme(remember { PmdColor.resolve(this) }) {
                Surface(Modifier.fillMaxSize()) { Controls() }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) window.insetsController?.hide(WindowInsets.Type.systemBars())
    }

    override fun onStart() {
        super.onStart()
        if (Build.DISPLAY != FIRMWARE || display?.displayId != AynActions.BOTTOM || !bothOn()) {
            finishAndRemoveTask()
            return
        }
        startPreview()
    }

    private fun startPreview() {
        val client = CalibrationSession(applicationInfo.nativeLibraryDir)
        session = client
        message = "Connecting…"
        deadline = SystemClock.elapsedRealtime() + 298_000
        curve = curve.copy(enabled = false)
        client.update(curve)
        client.start { clean ->
            runOnUiThread {
                if (session === client) {
                    session = null
                    message = if (client.verified == null) "Unavailable. Check root and both screens." else "Preview stopped"
                    PatternState.close()
                }
                if (!clean && client.verified != null) {
                    Toast.makeText(applicationContext, "Could not verify gamma restoration", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onStop() {
        session?.close()
        session = null
        PatternState.close()
        super.onStop()
    }

    @Composable
    private fun Controls() {
        val client = session
        var seconds by remember { mutableIntStateOf(298) }
        var verified by remember(client) { mutableStateOf<Curve?>(null) }
        LaunchedEffect(client) {
            if (client == null) return@LaunchedEffect
            while (session === client) {
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining <= 0 || !bothOn() || display?.displayId != AynActions.BOTTOM) {
                    client.close()
                    finishAndRemoveTask()
                    break
                }
                seconds = (remaining / 1000).toInt()
                client.update(curve)
                verified = client.verified
                delay(120)
            }
        }
        val ready = client != null && verified != null
        val status = when {
            !ready -> message
            verified != curve -> "Checking…"
            else -> "Verified · ${seconds / 60}m ${seconds % 60}s"
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(status, Modifier.weight(1f))
                if (client == null) PmdButton("Retry", ::startPreview)
                PmdButton("Reset", { curve = Curve(); PatternState.settings = PatternSettings() })
                PmdButton("Exit", { finishAndRemoveTask() })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PmdButton("A · Original", { curve = curve.copy(enabled = false) }, Modifier.weight(1f), ready, !curve.enabled)
                PmdButton("B · Corrected", { curve = curve.copy(enabled = true) }, Modifier.weight(1f), ready, curve.enabled)
            }
            Adjustment("Red cut", curve.red, 0, 24, enabled = ready) { curve = curve.copy(enabled = true, red = it) }
            Adjustment("Green cut", curve.green, 0, 24, enabled = ready) { curve = curve.copy(enabled = true, green = it) }
            Adjustment("Blue cut", curve.blue, 0, 24, enabled = ready) { curve = curve.copy(enabled = true, blue = it) }
            Adjustment("Cutoff", curve.cutoff, 48, 160, step = 4, enabled = ready) { curve = curve.copy(enabled = true, cutoff = it) }
            HorizontalDivider()
            val pattern = PatternState.settings
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PmdButton(if (PatternState.visible) "Hide pattern" else "Show pattern", {
                    if (PatternState.visible) PatternState.hide()
                    else launchTask(PatternActivity::class.java, AynActions.TOP)
                }, enabled = ready)
                PmdButton(pattern.kind.name.lowercase().replaceFirstChar { it.uppercase() }, {
                    PatternState.settings = pattern.copy(kind = pattern.kind.next())
                })
                Text("Pattern only", style = MaterialTheme.typography.bodySmall)
            }
            Adjustment("Gray", pattern.gray, 0, 128) { PatternState.settings = pattern.copy(gray = it) }
            Adjustment("Brightness", pattern.brightness, 1, 32, label = "%.1f%%".format(pattern.brightness * 100f / 254)) {
                PatternState.settings = pattern.copy(brightness = it)
            }
        }
    }
}

@Composable
private fun Adjustment(
    name: String, value: Int, min: Int, max: Int, step: Int = 1, enabled: Boolean = true,
    label: String = if (max == 24) "$value%" else value.toString(), change: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.width(102.dp))
        Text(label, Modifier.width(54.dp))
        Slider(value.toFloat(), { change(min + ((it - min) / step).roundToInt() * step) },
            Modifier.weight(1f), enabled = enabled, valueRange = min.toFloat()..max.toFloat())
    }
}
