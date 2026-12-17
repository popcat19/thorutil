// Purpose: Keep the optional gray field in its own upper Recents task.
package dev.popcat19.thorutil.amoled

import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import dev.popcat19.thorutil.ayn.AynActions
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

internal enum class Pattern(val columns: Int) {
    FLAT(1), STEPS(9), RAMP(129);
    fun next() = entries[(ordinal + 1) % entries.size]
}

internal data class PatternSettings(val kind: Pattern = Pattern.FLAT, val gray: Int = 40, val brightness: Int = 3)

internal object PatternState {
    var settings by mutableStateOf(PatternSettings())
    var visible by mutableStateOf(false)
    var task = WeakReference<PatternActivity>(null)
    fun hide() { task.get()?.moveTaskToBack(true) }
    fun close() { task.get()?.finishAndRemoveTask() }
}

class PatternActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        PatternState.task = WeakReference(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val settings = PatternState.settings
            LaunchedEffect(settings.brightness) {
                window.attributes = window.attributes.apply { screenBrightness = settings.brightness / 254f }
            }
            Canvas(Modifier.fillMaxSize()) {
                val count = settings.kind.columns
                for (i in 0 until count) {
                    val level = if (count == 1) settings.gray else (i * settings.gray.toFloat() / (count - 1)).roundToInt()
                    val x = (i * size.width / count).roundToInt().toFloat()
                    val end = ((i + 1) * size.width / count).roundToInt().toFloat()
                    drawRect(Color(level, level, level), Offset(x, 0f), Size(end - x, size.height))
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) window.insetsController?.hide(WindowInsets.Type.systemBars())
    }

    override fun onStart() {
        super.onStart()
        if (display?.displayId == AynActions.TOP) PatternState.visible = true else finishAndRemoveTask()
    }

    override fun onStop() {
        if (PatternState.task.get() === this) PatternState.visible = false
        super.onStop()
    }
}
