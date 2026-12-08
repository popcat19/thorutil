package dev.popcat19.thorutil.pmd

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged

internal class PmdFocusedControl {
    var target by mutableStateOf<PmdControlFocus?>(null)
        private set

    private val capturedDevices = mutableSetOf<Int>()
    private var pressedDeviceId: Int? = null
    private var pressed: PmdControlActivation? = null

    fun capturesKeyFrom(deviceId: Int): Boolean = deviceId in capturedDevices

    fun currentActivation(): PmdControlActivation? = target?.let { PmdControlActivation(it, it.action()) }

    fun focus(target: PmdControlFocus) {
        if (this.target !== target) cancelPress()
        this.target = target
    }

    fun clear(target: PmdControlFocus) {
        if (this.target === target) {
            cancelPress()
            this.target = null
        }
    }

    fun press(deviceId: Int, canActivate: Boolean = true) {
        capturedDevices.add(deviceId)
        pressedDeviceId = deviceId
        pressed = if (canActivate) currentActivation() else null
    }

    fun release(deviceId: Int, canceled: Boolean): PmdControlActivation? {
        if (!capturedDevices.remove(deviceId) || pressedDeviceId != deviceId) return null
        val activation = pressed
        cancelPress()
        return activation.takeUnless { canceled || it != currentActivation() }
    }

    fun cancelPress() {
        pressedDeviceId = null
        pressed = null
    }

    fun resetPress() {
        capturedDevices.clear()
        cancelPress()
    }

    fun activate(activation: PmdControlActivation): Boolean {
        if (activation != currentActivation()) return false
        cancelPress()
        activation.control.activate()
        return true
    }
}

internal enum class PmdControlAction(val label: String) {
    ACTIVATE("Activate"),
    EDIT_FIELD("Edit field"),
    EDIT_NUMBER("Edit number"),
    ADJUST_SLIDER("Adjust slider"),
    EDIT_VALUE("Edit value"),
    DONE("Done"),
}

internal data class PmdControlActivation(val control: PmdControlFocus, val action: PmdControlAction)

internal class PmdControlFocus(val action: () -> PmdControlAction, val activate: () -> Unit) {
    var focused by mutableStateOf(false)
    var modifier: Modifier = Modifier
}

internal val LocalPmdFocusedControl = compositionLocalOf<PmdFocusedControl?> { null }

@Composable
internal fun rememberPmdControlFocus(
    enabled: Boolean,
    action: () -> PmdControlAction = { PmdControlAction.ACTIVATE },
    onActivate: () -> Unit,
): PmdControlFocus {
    val scope = LocalPmdFocusedControl.current
    val latestAction = rememberUpdatedState(action)
    val latestActivate = rememberUpdatedState(onActivate)
    val control = remember(scope, enabled) {
        PmdControlFocus({ latestAction.value() }, { latestActivate.value() }).apply {
            if (enabled) {
                modifier = Modifier.onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) scope?.focus(this) else scope?.clear(this)
                }
            }
        }
    }
    DisposableEffect(scope, control) {
        onDispose { scope?.clear(control) }
    }
    return control
}
