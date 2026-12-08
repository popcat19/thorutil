package dev.popcat19.thorutil.pmd

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

// Purpose: Resolves PMD component roles for the native Mouse settings pilot.

internal val LocalPmdMouseContract = compositionLocalOf { false }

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
}

internal data class PmdControlPaint(val fill: PmdRole, val text: PmdRole?, val outline: PmdRole?)
internal data class PmdControlCorners(val topLeft: Int, val topRight: Int, val bottomRight: Int, val bottomLeft: Int)

internal data class PmdControlInput(
    val enabled: Boolean = true,
    val hovered: Boolean = false,
    val focused: Boolean = false,
    val pressed: Boolean = false,
) {
    fun stencil(): PmdRole? = when {
        !enabled -> null
        pressed -> PmdMouseTokens.stencilPressed
        focused -> PmdMouseTokens.stencilFocus
        hovered -> PmdMouseTokens.stencilHover
        else -> null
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
        return PmdMouseTokens.toggles.getValue(state)
    }

    fun field(error: Boolean, editing: Boolean): PmdControlPaint = PmdMouseTokens.fields.getValue(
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

    fun rail(): PmdRole = when {
        !enabled -> PmdMouseTokens.railDisabled
        pressed -> PmdMouseTokens.railPressed
        focused -> PmdMouseTokens.railFocus
        hovered -> PmdMouseTokens.railHover
        else -> PmdMouseTokens.railRest
    }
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
