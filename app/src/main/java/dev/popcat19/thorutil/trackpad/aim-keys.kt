package dev.popcat19.thorutil.trackpad

// Purpose: Select input sources for the Absolute aim tap area and shoulder buttons.
internal enum class AimKeys(val label: String) {
    PASSTHROUGH("Passthrough"), KEYBOARD("Z / X"), MOUSE("M1 / M2");

    fun forMode(mode: AimTapMode): AimKeys =
        if (mode == AimTapMode.TOUCHSCREEN && this == MOUSE) PASSTHROUGH else this
}

internal enum class AimTapMode(val label: String) {
    KEYBOARD("Z / X"), TOUCHSCREEN("Touchscreen"), BUTTONS("Buttons only"),
}

internal enum class AimInputRole(val label: String) { AIM("Aim"), TAP("Tap"), DISABLED("Disabled") }

internal enum class AimPhase { DOWN, MOVE, UP, HOVER }

internal data class AimButton(val physicalRight: Boolean, val trigger: Boolean) {
    fun right(leftHanded: Boolean): Boolean = physicalRight xor leftHanded

    fun tapSlot(enabled: Boolean, leftHanded: Boolean): Int? =
        if (!enabled || right(leftHanded)) null else if (trigger) 1 else 0
}

internal class AimTapKeyAlternator(private val holds: AimKeyHolds) {
    private val slots = BooleanArray(2)
    private val assigned = BooleanArray(2)
    private var nextRight = false

    fun update(slot: Int, pressed: Boolean) {
        if (slot !in slots.indices || slots[slot] == pressed) return
        if (pressed) {
            assigned[slot] = nextRight
            nextRight = !nextRight
        }
        slots[slot] = pressed
        holds.update(assigned[slot], source(slot), pressed)
    }

    private fun source(slot: Int) = if (slot == 0) AimKeyHolds.TAP_SLOT_LEFT else AimKeyHolds.TAP_SLOT_RIGHT
}

internal class AimKeyHolds(private val send: (right: Boolean, pressed: Boolean) -> Unit) {
    private val sources = IntArray(2)

    fun update(right: Boolean, source: Int, pressed: Boolean) {
        val index = if (right) 1 else 0
        val before = sources[index]
        val after = if (pressed) before or source else before and source.inv()
        sources[index] = after
        if ((before == 0) != (after == 0)) send(right, after != 0)
    }

    companion object {
        const val TAP = 1
        const val SHOULDER = 2
        const val TRIGGER = 4
        const val GAMEPAD = 8
        const val TAP_SLOT_LEFT = 16
        const val TAP_SLOT_RIGHT = 32
        const val TOOLBAR = 64
        const val UPPER = 128
    }
}
