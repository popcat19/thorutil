package dev.popcat19.thorutil.trackpad

// Purpose: Store the editable aim regions and their default placements.
internal data class AimGeometry(
    val bottomSquare: AbsoluteAimMap.Placement = AbsoluteAimMap.Placement(75, 75, 50, 0),
    val bottomButtons: AbsoluteAimMap.Placement = AbsoluteAimMap.Placement(75, 75, 50, 50),
    val playfield: AbsoluteAimMap.Placement = AbsoluteAimMap.Placement(100, 100),
    val tapTarget: AbsoluteAimMap.Placement = AbsoluteAimMap.Placement(20, 20, 100, 100),
    val rotation: AimRotation = AimRotation(),
    val secondSquare: AbsoluteAimMap.Placement = bottomSquare,
    val secondButtons: AbsoluteAimMap.Placement = bottomButtons,
    val secondRotation: AimRotation = rotation,
    val invertSecondRotation: Boolean = false,
) {
    fun bottom(mode: AimTapMode): AbsoluteAimMap.Placement =
        if (mode == AimTapMode.BUTTONS) bottomButtons else bottomSquare

    fun secondBottom(mode: AimTapMode): AbsoluteAimMap.Placement =
        if (mode == AimTapMode.BUTTONS) secondButtons else secondSquare

    fun bottomAreas(
        width: Int,
        height: Int,
        mode: AimTapMode,
        dual: Boolean,
        leftHanded: Boolean,
        aspectRatio: Float = 1f,
    ): List<AbsoluteAimMap.AimArea> {
        val buttonsOnly = mode == AimTapMode.BUTTONS
        val primary = bottom(mode)
        if (!dual) return listOf(AbsoluteAimMap.bottomArea(width, height, primary, buttonsOnly, rotation, aspectRatio))

        val split = width / 2
        fun area(placement: AbsoluteAimMap.Placement, angle: AimRotation, left: Boolean): AbsoluteAimMap.AimArea {
            val paneWidth = if (left) split else width - split
            val area = AbsoluteAimMap.bottomArea(paneWidth, height, placement, buttonsOnly, angle, aspectRatio)
            return if (left) area else area.copy(region = area.region.copy(left = area.region.left + split))
        }
        val secondAngle = if (invertSecondRotation) rotation.inverted() else secondRotation
        return listOf(area(primary, rotation, leftHanded), area(secondBottom(mode), secondAngle, !leftHanded))
    }

    fun mirrored(): AimGeometry = copy(
        bottomSquare = bottomSquare.copy(x = 100 - bottomSquare.x),
        bottomButtons = bottomButtons.copy(x = 100 - bottomButtons.x),
        playfield = playfield.copy(x = 100 - playfield.x),
        tapTarget = tapTarget.copy(x = 100 - tapTarget.x),
        rotation = rotation.inverted(),
        secondSquare = secondSquare.copy(x = 100 - secondSquare.x),
        secondButtons = secondButtons.copy(x = 100 - secondButtons.x),
        secondRotation = secondRotation.inverted(),
    )

    fun forHand(leftHanded: Boolean): AimGeometry = if (leftHanded) mirrored() else this

    fun encode(): String {
        fun AbsoluteAimMap.Placement.encode() = "$width,$height,$x,$y"
        return listOf(bottomSquare.encode(), bottomButtons.encode(), playfield.encode(), tapTarget.encode(), rotation.degrees,
            secondSquare.encode(), secondButtons.encode(), secondRotation.degrees, invertSecondRotation).joinToString(";")
    }

    companion object {
        fun decode(value: String?): AimGeometry? {
            val parts = value?.split(';') ?: return null
            if (parts.size !in 4..5 && parts.size != 9) return null
            val degrees = if (parts.size == 4) 0 else parts[4].toIntOrNull() ?: return null
            if (degrees !in 0..359) return null
            val bottomSquare = placement(parts[0]) ?: return null
            val bottomButtons = placement(parts[1]) ?: return null
            val playfield = placement(parts[2]) ?: return null
            val tapTarget = placement(parts[3]) ?: return null
            val secondSquare = if (parts.size == 9) placement(parts[5]) ?: return null else bottomSquare
            val secondButtons = if (parts.size == 9) placement(parts[6]) ?: return null else bottomButtons
            val secondDegrees = if (parts.size == 9) parts[7].toIntOrNull() ?: return null else degrees
            if (secondDegrees !in 0..359) return null
            val invert = if (parts.size == 9) parts[8].toBooleanStrictOrNull() ?: return null else false
            return AimGeometry(
                bottomSquare.copy(height = bottomSquare.width), bottomButtons,
                if (parts.size == 9) playfield else playfield.copy(height = playfield.width),
                tapTarget, AimRotation(degrees),
                secondSquare.copy(height = secondSquare.width), secondButtons, AimRotation(secondDegrees), invert,
            )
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
