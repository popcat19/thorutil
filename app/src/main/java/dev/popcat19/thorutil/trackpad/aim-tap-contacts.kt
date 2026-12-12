package dev.popcat19.thorutil.trackpad

// Purpose: Share two tap slots between fingers and controller buttons.
internal class AimTapContacts(private val send: (slot: Int, pressed: Boolean, x: Float, y: Float) -> Unit) {
    private val fingers = IntArray(2) { -1 }
    private val buttons = BooleanArray(2)

    fun press(id: Int, x: Float, y: Float) {
        val slot = fingers.indexOf(-1)
        if (slot < 0) return
        fingers[slot] = id
        if (!buttons[slot]) send(slot, true, x, y)
    }

    fun button(slot: Int, pressed: Boolean, x: Float) {
        if (buttons[slot] == pressed) return
        buttons[slot] = pressed
        if (fingers[slot] == -1) send(slot, pressed, x, 0.5f)
    }

    fun lift(id: Int) {
        val slot = fingers.indexOf(id)
        if (slot >= 0) release(slot)
    }

    fun cancel() {
        for (slot in fingers.indices) {
            if (fingers[slot] >= 0) release(slot)
        }
    }

    private fun release(slot: Int) {
        fingers[slot] = -1
        if (!buttons[slot]) send(slot, false, 0f, 0f)
    }
}
