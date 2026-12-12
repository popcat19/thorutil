package dev.popcat19.thorutil.trackpad

// Purpose: Store the editable aim regions and their default placements.
internal data class AimGeometry(
    val bottomSquare: AbsoluteAimMap.Placement = AbsoluteAimMap.Placement(75, 75, 50, 0),
    val bottomButtons: AbsoluteAimMap.Placement = AbsoluteAimMap.Placement(100, 100),
    val playfield: AbsoluteAimMap.Placement = AbsoluteAimMap.Placement(100, 100),
    val tapTarget: AbsoluteAimMap.Placement = AbsoluteAimMap.Placement(20, 20, 100, 100),
    val rotation: AimRotation = AimRotation.ZERO,
) {
    fun bottom(mode: AimTapMode): AbsoluteAimMap.Placement =
        if (mode == AimTapMode.BUTTONS) bottomButtons else bottomSquare

    fun encode(): String = listOf(bottomSquare, bottomButtons, playfield, tapTarget)
        .joinToString(";", postfix = ";${rotation.degrees}") { "${it.width},${it.height},${it.x},${it.y}" }

    companion object {
        fun decode(value: String?): AimGeometry? {
            val parts = value?.split(';') ?: return null
            if (parts.size !in 4..5) return null
            val rotation = if (parts.size == 4) AimRotation.ZERO else {
                AimRotation.entries.firstOrNull { it.degrees.toString() == parts[4] } ?: return null
            }
            val bottomSquare = placement(parts[0]) ?: return null
            val bottomButtons = placement(parts[1]) ?: return null
            val playfield = placement(parts[2]) ?: return null
            val tapTarget = placement(parts[3]) ?: return null
            val side = bottomSquare.width.coerceAtMost(80)
            return AimGeometry(bottomSquare.copy(width = side, height = side), bottomButtons, playfield.copy(height = playfield.width), tapTarget, rotation)
        }

        fun placement(value: String?): AbsoluteAimMap.Placement? {
            val parts = value?.split(',') ?: return null
            if (parts.size != 4) return null
            val (width, height, x, y) = parts.map { it.toIntOrNull() ?: return null }
            return AbsoluteAimMap.Placement(width.coerceIn(5, 100), height.coerceIn(5, 100), x.coerceIn(0, 100), y.coerceIn(0, 100))
        }
    }
}

internal class AimGeometryUndo {
    private val editing = mutableSetOf<String>()
    private var recorded = false

    fun editingChanged(field: String, active: Boolean) {
        if (active) editing.add(field) else editing.remove(field)
        if (editing.isEmpty()) recorded = false
    }

    fun recordChange(): Boolean {
        if (editing.isEmpty()) return true
        if (recorded) return false
        recorded = true
        return true
    }

    fun checkpoint() {
        recorded = false
    }
}
