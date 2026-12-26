package dev.popcat19.thorutil.pmd

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp

// Purpose: Resolves native atom geometry and paint against the active PMD palette.

internal enum class PmdRole {
    BASE00, BASE01, BASE02, BASE03, BASE04, BASE05, BASE06, BASE07,
    BASE08, BASE09, BASE0A, BASE0B, BASE0C, BASE0D, BASE0E, BASE0F;

    fun color(p: PmdPalette): Color = when (this) {
        BASE00 -> p.base00
        BASE01 -> p.base01
        BASE02 -> p.base02
        BASE03 -> p.base03
        BASE04 -> p.base04
        BASE05 -> p.base05
        BASE06 -> p.base06
        BASE07 -> p.base07
        BASE08 -> p.base08
        BASE09 -> p.base09
        BASE0A -> p.base0A
        BASE0B -> p.base0B
        BASE0C -> p.base0C
        BASE0D -> p.base0D
        BASE0E -> p.base0E
        BASE0F -> p.base0F
    }

    fun argb(p: PmdPalette): Int = color(p).toArgb()
}

internal data class PmdControlPaint(val fill: PmdRole, val text: PmdRole?, val outline: PmdRole?, val weight: Int = 0)
internal data class PmdControlCorners(val topLeft: Int, val topRight: Int, val bottomRight: Int, val bottomLeft: Int) {
    fun shape() = RoundedCornerShape(topLeft.dp, topRight.dp, bottomRight.dp, bottomLeft.dp)

    fun railRadii(width: Float, height: Float, density: Float, out: FloatArray) {
        val limit = height / 2
        val tl = minOf(topLeft * density, limit)
        val tr = minOf(topRight * density, limit)
        val br = minOf(bottomRight * density, limit)
        val bl = minOf(bottomLeft * density, limit)
        val widestPair = maxOf(tl + tr, bl + br)
        val scale = if (widestPair > width) width / widestPair else 1f
        out[0] = tl * scale
        out[1] = out[0]
        out[2] = tr * scale
        out[3] = out[2]
        out[4] = br * scale
        out[5] = out[4]
        out[6] = bl * scale
        out[7] = out[6]
    }
}

internal data class PmdControlInput(
    val enabled: Boolean = true,
    val hovered: Boolean = false,
    val focused: Boolean = false,
    val pressed: Boolean = false,
) {
    fun stencil(): PmdRole? = when {
        !enabled -> null
        pressed -> null
        focused -> PmdAtomTokens.stencilFocus
        hovered -> PmdAtomTokens.stencilHover
        else -> null
    }

    fun action(style: PmdButtonStyle, selected: Boolean, open: Boolean = false): PmdControlPaint {
        val bright = style == PmdButtonStyle.CTA || selected && style != PmdButtonStyle.DANGER
        val state = when {
            !enabled -> if (selected) "disabled-selected" else "disabled"
            style == PmdButtonStyle.DANGER -> when {
                pressed -> "danger-pressed"
                focused || open || selected -> "danger-focus"
                hovered -> "danger-hover"
                else -> "danger"
            }
            bright -> when {
                pressed -> "selected-pressed"
                focused || open -> "selected-focus"
                hovered -> "selected-hover"
                else -> "selected"
            }
            style == PmdButtonStyle.STEP_DOWN -> when {
                pressed -> "nested-pressed"
                focused || open -> "nested-focus"
                hovered -> "nested-hover"
                else -> "nested"
            }
            pressed -> "pressed"
            focused || open -> "focus"
            hovered -> "hover"
            else -> "rest"
        }
        val paint = PmdAtomTokens.actions.getValue(state)
        return if (style == PmdButtonStyle.CTA && enabled) paint.copy(weight = PmdAtomTokens.ctaWeight) else paint
    }

    fun toggle(checked: Boolean): PmdControlPaint {
        val stem = if (checked) "selected" else "unselected"
        val state = when {
            !enabled -> if (checked) "selected-unavailable" else "unavailable"
            pressed -> "$stem-pressed"
            focused -> "$stem-focus"
            hovered -> "$stem-hover"
            else -> stem
        }
        return PmdAtomTokens.toggles.getValue(state)
    }

    fun field(error: Boolean, editing: Boolean): PmdControlPaint = PmdAtomTokens.fields.getValue(
        when {
            !enabled -> "disabled"
            error -> "error"
            editing -> "editing"
            pressed -> "pressed"
            focused -> "focus"
            hovered -> "hover"
            else -> "rest"
        },
    )

    fun rail(): PmdRole = pmdRailRole(enabled, hovered, focused, pressed)
}

internal fun pmdRailRole(enabled: Boolean, hovered: Boolean, focused: Boolean, pressed: Boolean): PmdRole = when {
    !enabled -> PmdAtomTokens.railDisabled
    pressed -> PmdAtomTokens.railPressed
    focused -> PmdAtomTokens.railFocus
    hovered -> PmdAtomTokens.railHover
    else -> PmdAtomTokens.railRest
}

internal data class PmdRailSegments(val knobStart: Float, val fillEnd: Float, val trackStart: Float)

internal fun pmdRailSegments(width: Float, knob: Float, gap: Float, fraction: Float): PmdRailSegments {
    val travel = (width - knob).coerceAtLeast(0f)
    val start = fraction.coerceIn(0f, 1f) * travel
    val end = (start + knob).coerceAtMost(width)
    return PmdRailSegments(
        knobStart = start,
        fillEnd = start - minOf(gap, start / 2),
        trackStart = end + minOf(gap, (width - end) / 2),
    )
}

internal fun pmdRailFractionAt(width: Float, knob: Float, x: Float): Float? {
    val travel = width - knob
    return if (travel <= 0f) null else ((x - knob / 2) / travel).coerceIn(0f, 1f)
}
