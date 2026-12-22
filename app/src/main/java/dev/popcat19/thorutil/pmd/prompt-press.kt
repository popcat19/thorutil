package dev.popcat19.thorutil.pmd

import android.hardware.input.InputManager
import android.view.KeyEvent
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.platform.LocalView

// Purpose: Mirror held physical bindings onto visible prompts without dispatching a second action.
internal val LocalPromptPress = compositionLocalOf<PromptPress?> { null }

internal class PromptPress : InputManager.InputDeviceListener {
    private val keys = mutableStateMapOf<Pair<Int, Int>, PromptGlyph>()

    operator fun contains(glyph: PromptGlyph) = keys.containsValue(glyph)

    fun observe(event: KeyEvent) {
        val key = event.deviceId to event.keyCode
        if (!KeyEvent.isGamepadButton(event.keyCode)) return
        if (event.action != KeyEvent.ACTION_DOWN || event.isCanceled) {
            keys.remove(key)
            return
        }
        if (event.repeatCount != 0) return
        val glyph = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_SELECT -> PromptGlyph.SELECT
            KeyEvent.KEYCODE_BUTTON_START -> PromptGlyph.START
            else -> Stratified.intent(event.keyCode)?.let(Stratified::glyph) ?: return
        }
        keys[key] = glyph
    }

    fun clear() = keys.clear()
    override fun onInputDeviceAdded(deviceId: Int) = Unit
    override fun onInputDeviceChanged(deviceId: Int) = onInputDeviceRemoved(deviceId)
    override fun onInputDeviceRemoved(deviceId: Int) {
        keys.keys.filter { it.first == deviceId }.forEach { keys.remove(it) }
    }
}

@Composable
internal fun WatchPromptWindow(press: PromptPress) {
    val view = LocalView.current
    DisposableEffect(view, press) {
        val input = view.context.getSystemService(InputManager::class.java)
        val focus = ViewTreeObserver.OnWindowFocusChangeListener { if (!it) press.clear() }
        val observer = view.viewTreeObserver
        observer.addOnWindowFocusChangeListener(focus)
        input.registerInputDeviceListener(press, null)
        onDispose {
            if (observer.isAlive) observer.removeOnWindowFocusChangeListener(focus)
            input.unregisterInputDeviceListener(press)
            press.clear()
        }
    }
}
