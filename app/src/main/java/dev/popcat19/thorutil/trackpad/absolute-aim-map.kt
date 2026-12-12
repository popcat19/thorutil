package dev.popcat19.thorutil.trackpad

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// Purpose: Size the bottom aim and tap areas and map them to top-display regions.
internal object AbsoluteAimMap {
    data class Point(val x: Int, val y: Int)
    data class Fraction(val x: Float, val y: Float)

    data class Region(val left: Int, val top: Int, val width: Int, val height: Int) {
        fun point(x: Float, y: Float) = Point(
            left + x.coerceIn(0f, 1f).times(width - 1).roundToInt(),
            top + y.coerceIn(0f, 1f).times(height - 1).roundToInt(),
        )
    }

    data class Placement(val width: Int, val height: Int, val x: Int = 50, val y: Int = 50) {
        fun square(displayWidth: Int, displayHeight: Int): Region {
            val side = pixels(minOf(displayWidth, displayHeight), width)
            return place(displayWidth, displayHeight, side, side)
        }

        fun rectangle(displayWidth: Int, displayHeight: Int): Region =
            place(displayWidth, displayHeight, pixels(displayWidth, width), pixels(displayHeight, height))

        private fun place(displayWidth: Int, displayHeight: Int, width: Int, height: Int) = Region(
            pixels(displayWidth - width, x, minimum = 0),
            pixels(displayHeight - height, y, minimum = 0),
            width, height,
        )
    }

    data class AimArea(val region: Region, val rotation: AimRotation) {
        fun local(x: Float, y: Float): Fraction {
            val dx = x - (region.left + region.width / 2f)
            val dy = y - (region.top + region.height / 2f)
            return Fraction(
                (rotation.cosine * dx - rotation.sine * dy) / region.width + 0.5f,
                (rotation.sine * dx + rotation.cosine * dy) / region.height + 0.5f,
            )
        }

        fun contains(point: Fraction): Boolean = point.x in 0f..1f && point.y in 0f..1f
    }

    fun bottomArea(
        width: Int,
        height: Int,
        placement: Placement,
        buttonsOnly: Boolean,
        rotation: AimRotation,
        aspectRatio: Float = 1f,
    ): AimArea {
        val desired = if (buttonsOnly) placement.rectangle(width, height) else {
            val aimWidth = pixels(minOf(width, height), placement.width)
            val aimHeight = (aimWidth / aspectRatio.coerceIn(0.05f, 20f)).roundToInt().coerceAtLeast(1)
            place(width, height, aimWidth, aimHeight, placement)
        }
        val cosine = abs(rotation.cosine)
        val sine = abs(rotation.sine)
        val rotatedWidth = desired.width * cosine + desired.height * sine
        val rotatedHeight = desired.width * sine + desired.height * cosine
        val scale = minOf(1f, width / rotatedWidth, height / rotatedHeight)
        val aimWidth = (desired.width * scale).roundToInt().coerceAtLeast(1)
        val aimHeight = (desired.height * scale).roundToInt().coerceAtLeast(1)
        val halfWidth = (aimWidth * cosine + aimHeight * sine) / 2f
        val halfHeight = (aimWidth * sine + aimHeight * cosine) / 2f
        val centerX = halfWidth + (width - 2f * halfWidth).coerceAtLeast(0f) * placement.x / 100
        val centerY = halfHeight + (height - 2f * halfHeight).coerceAtLeast(0f) * placement.y / 100
        return AimArea(Region((centerX - aimWidth / 2f).roundToInt(), (centerY - aimHeight / 2f).roundToInt(), aimWidth, aimHeight), rotation)
    }

    private fun place(displayWidth: Int, displayHeight: Int, width: Int, height: Int, placement: Placement) = Region(
        pixels(displayWidth - width, placement.x, minimum = 0),
        pixels(displayHeight - height, placement.y, minimum = 0),
        width, height,
    )

    private fun pixels(size: Int, percent: Int, minimum: Int = 1) =
        (size.toDouble() * percent.coerceIn(0, 100) / 100).roundToInt().coerceAtLeast(minimum)
}

internal data class AimRotation(val degrees: Int = 0) {
    val cosine = cos(Math.toRadians(degrees.toDouble())).toFloat()
    val sine = sin(Math.toRadians(degrees.toDouble())).toFloat()
    // The foreground turns opposite to the aim mapping so its local axes match the playfield.
    val clockwiseDegrees get() = (360 - degrees) % 360
    val foregroundDegrees get() = -degrees.toFloat()

    fun inverted() = AimRotation(clockwiseDegrees)
}

internal class AbsoluteAimContact(private val capacity: Int = 1) {
    private val ids = IntArray(capacity) { -1 }
    private val outside = mutableSetOf<Int>()
    private val taps = mutableSetOf<Int>()
    val empty get() = ids.all { it == -1 } && taps.isEmpty()

    fun start(id: Int, area: Int = 0): Boolean {
        if (area !in ids.indices || ids[area] != -1 || owns(id)) return false
        ids[area] = id
        outside.remove(id)
        taps.remove(id)
        return true
    }

    fun owns(id: Int): Boolean = id in ids

    fun center(position: (id: Int, area: Int) -> AbsoluteAimMap.Fraction?): AbsoluteAimMap.Fraction? {
        var x = 0f
        var y = 0f
        var count = 0
        for (area in ids.indices) {
            val id = ids[area]
            if (id == -1) continue
            val point = position(id, area) ?: continue
            x += point.x
            y += point.y
            count++
        }
        return if (count == 0) null else AbsoluteAimMap.Fraction(x / count, y / count)
    }

    fun markTap(id: Int) {
        taps.add(id)
        outside.remove(id)
    }

    fun canEnter(id: Int, area: Int): Boolean {
        if (area < 0) {
            outside.add(id)
            return false
        }
        return area in ids.indices && id !in taps && ids[area] == -1 && id in outside
    }

    fun lift(id: Int) {
        outside.remove(id)
        taps.remove(id)
        val area = ids.indexOf(id)
        if (area >= 0) ids[area] = -1
    }

    fun cancel() {
        ids.fill(-1)
        outside.clear()
        taps.clear()
    }
}
