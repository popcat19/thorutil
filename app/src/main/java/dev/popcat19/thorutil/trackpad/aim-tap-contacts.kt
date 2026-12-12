package dev.popcat19.thorutil.trackpad

// Purpose: Keep up to two tap contacts assigned to their output slots until release.
internal class AimTapContacts(private val send: (slot: Int, pressed: Boolean, x: Float, y: Float) -> Unit) {
    private val fingers = IntArray(2) { -1 }

    fun press(id: Int, x: Float, y: Float) {
        val slot = fingers.indexOf(-1)
        if (slot < 0) return
        fingers[slot] = id
        send(slot, true, x, y)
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
        send(slot, false, 0f, 0f)
    }
}
