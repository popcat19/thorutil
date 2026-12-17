package dev.popcat19.thorutil.features

import android.view.KeyEvent

// Purpose: Preserve key ownership across input receivers and overlay replacements.
internal class RecentsKeyPresses(private val onReplaced: (InputKey, Long) -> Unit) {
    private val owners = mutableMapOf<InputKey, Long>()

    fun record(key: InputKey, session: Long) {
        owners[key] = session
    }

    fun removeDevice(deviceId: Int) {
        owners.keys.removeAll { it.deviceId == deviceId }
    }

    // A captured DOWN can replace a repeat started by another event receiver.
    fun stopReplacedRepeat(key: InputKey, session: Long?) {
        if (session != null) onReplaced(key, session)
    }

    fun followUp(key: InputKey, action: Int, repeatCount: Int): Long? = when (action) {
        KeyEvent.ACTION_UP -> owners.remove(key)
        KeyEvent.ACTION_DOWN -> if (repeatCount > 0) owners[key] else {
            stopReplacedRepeat(key, owners.remove(key))
            null
        }
        else -> null
    }
}
