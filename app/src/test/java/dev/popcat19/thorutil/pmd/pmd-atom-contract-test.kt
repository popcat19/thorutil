package dev.popcat19.thorutil.pmd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Purpose: Checks the pinned PMD projection, native state precedence, and rail geometry.

class PmdAtomContractTest {
    @Test
    fun usesCurrentActionAndFieldGeometry() {
        assertEquals(2, PmdAtomTokens.stroke)
        assertEquals(28, PmdAtomTokens.actionHeight)
        assertEquals(16, PmdAtomTokens.actionIcon)
        assertEquals(PmdControlCorners(16, 8, 8, 16), PmdAtomTokens.joinedLeft)
        assertEquals(PmdControlCorners(8, 16, 16, 8), PmdAtomTokens.joinedRight)
        assertEquals(8, PmdAtomTokens.fieldShell)
        assertEquals(4, PmdAtomTokens.fieldBlock)
        assertEquals(28, PmdAtomTokens.stencilHeight)
        assertEquals(4, PmdAtomTokens.spacingCompact)
        assertEquals(8, PmdAtomTokens.spacingPair)
        assertEquals(28, PmdAtomTokens.toggleWidth)
        assertEquals(16, PmdAtomTokens.toggleHeight)
        assertEquals(28, PmdAtomTokens.fieldHeight)
        assertEquals(40, PmdAtomTokens.fieldMinWidth)
        assertEquals(24, PmdAtomTokens.railHeight)
        assertEquals(12, PmdAtomTokens.railBar)
        assertEquals(4, PmdAtomTokens.railKnob)
        assertEquals(4, PmdAtomTokens.railGap)
        assertEquals(4, PmdAtomTokens.railLeading.topRight)
    }

    @Test
    fun actionStatesFollowThePlaygroundPrecedenceAndWeights() {
        val focused = PmdControlInput(hovered = true, focused = true)
        val pressed = focused.copy(pressed = true)
        assertEquals(PmdRole.BASE06, focused.action(PmdButtonStyle.STANDARD, false).outline)
        assertEquals(PmdControlPaint(PmdRole.BASE01, PmdRole.BASE05, null, 500), pressed.action(PmdButtonStyle.STEP_DOWN, false, open = true))
        assertEquals(PmdControlPaint(PmdRole.BASE07, PmdRole.BASE00, null, 600), focused.action(PmdButtonStyle.STANDARD, true))
        assertEquals(PmdControlPaint(PmdRole.BASE07, PmdRole.BASE00, null, 500), focused.action(PmdButtonStyle.CTA, false))
        assertEquals(PmdControlPaint(PmdRole.BASE06, PmdRole.BASE00, null, 500), pressed.action(PmdButtonStyle.DANGER, false))
        assertEquals(PmdControlPaint(PmdRole.BASE03, PmdRole.BASE00, null, 500), pressed.copy(enabled = false).action(PmdButtonStyle.STANDARD, true))
    }

    @Test
    fun toggleAndStencilUseIndependentRoleMatrices() {
        val hover = PmdControlInput(hovered = true)
        val focus = hover.copy(focused = true)
        val press = focus.copy(pressed = true)
        val disabled = press.copy(enabled = false)
        assertEquals(PmdRole.BASE05, hover.stencil())
        assertEquals(PmdRole.BASE06, focus.stencil())
        assertNull(press.stencil())
        assertNull(disabled.stencil())
        assertEquals(PmdControlPaint(PmdRole.BASE00, null, PmdRole.BASE07), focus.toggle(false))
        assertEquals(PmdControlPaint(PmdRole.BASE02, null, null), press.toggle(false))
        assertEquals(PmdControlPaint(PmdRole.BASE06, null, null), press.toggle(true))
        assertEquals(PmdControlPaint(PmdRole.BASE03, null, null), disabled.toggle(true))
    }

    @Test
    fun restingFieldOutlineMatchesRailTrack() {
        val resting = PmdControlInput().field(error = false, editing = false)
        assertEquals(PmdRole.BASE00, resting.fill)
        assertEquals(PmdRole.BASE02, resting.outline)
        assertEquals(PmdAtomTokens.railTrack, resting.outline)
        assertEquals(PmdRole.BASE06, PmdControlInput(focused = true).field(error = false, editing = false).outline)
    }

    @Test
    fun fieldEditingAndErrorWinOverPressButNotDisabled() {
        val pressed = PmdControlInput(hovered = true, focused = true, pressed = true)
        assertNull(pressed.field(error = false, editing = false).outline)
        assertEquals(PmdRole.BASE07, pressed.field(error = true, editing = false).outline)
        assertEquals(PmdRole.BASE07, pressed.field(error = false, editing = true).outline)
        val disabled = pressed.copy(enabled = false).field(error = true, editing = true)
        assertEquals(PmdControlPaint(PmdRole.BASE00, PmdRole.BASE03, PmdRole.BASE03, 500), disabled)
    }

    @Test
    fun railPressUsesRestPaintAndClearsStencil() {
        val focused = PmdControlInput(hovered = true, focused = true)
        assertEquals(PmdRole.BASE07, focused.rail())
        val pressed = focused.copy(pressed = true)
        assertEquals(PmdRole.BASE06, pressed.rail())
        assertNull(pressed.stencil())
        assertEquals(PmdRole.BASE03, pressed.copy(enabled = false).rail())
    }

    @Test
    fun focusedSliderSignalsAdjustmentWithoutChangingTheKnobPaint() {
        val p = PmdColor.generate(20)
        fun paint(adjusting: Boolean, dragging: Boolean = false) =
            resolvePmdSliderArgb(p, enabled = true, hovered = true, focused = true, adjusting, dragging)

        assertEquals(PmdSliderArgb(p.base07Argb, p.base06Argb), paint(adjusting = false))
        assertEquals(PmdSliderArgb(p.base07Argb, p.base07Argb), paint(adjusting = true))
        assertEquals(PmdSliderArgb(p.base06Argb, null), paint(adjusting = true, dragging = true))
    }

    @Test
    fun railCornersScaleTogetherWhenSegmentsNarrow() {
        val radii = FloatArray(8)
        for (density in listOf(1f, 1.5f, 2f)) {
            PmdAtomTokens.railLeading.railRadii(12f * density, 12f * density, density, radii)
            assertEquals(6f * density, radii[0], 0.0001f)
            assertEquals(4f * density, radii[2], 0.0001f)
            for (width in 1..9) {
                val px = width * density
                PmdAtomTokens.railLeading.railRadii(px, 12f * density, density, radii)
                assertEquals(px * 0.6f, radii[0], 0.0001f)
                assertEquals(px * 0.4f, radii[2], 0.0001f)
                assertEquals(px, radii[4] + radii[6], 0.0001f)
                PmdAtomTokens.railTrailing.railRadii(px, 12f * density, density, radii)
                assertEquals(px * 0.4f, radii[0], 0.0001f)
                assertEquals(px * 0.6f, radii[2], 0.0001f)
            }
        }
    }

    @Test
    fun railPointerMappingInvertsDrawnKnobCenters() {
        val width = 100f
        val knob = PmdAtomTokens.railKnob.toFloat()
        val gap = PmdAtomTokens.railGap.toFloat()
        for (percent in 0..100 step 5) {
            val fraction = percent / 100f
            val center = pmdRailSegments(width, knob, gap, fraction).knobStart + knob / 2
            assertEquals(fraction, checkNotNull(pmdRailFractionAt(width, knob, center)), 0.0001f)
        }
        assertEquals(0f, pmdRailFractionAt(width, knob, -1f))
        assertEquals(1f, pmdRailFractionAt(width, knob, width + 1f))
        assertNull(pmdRailFractionAt(knob, knob, knob / 2))
    }

    @Test
    fun nativeSearchShellPaintUsesPointerStateUntilEditing() {
        val p = PmdColor.generate(20)
        fun border(hovered: Boolean, pressed: Boolean, editing: Boolean = false) =
            resolvePmdInputArgb(p, enabled = true, isError = false, editing, hovered, focused = false, pressed).border

        assertEquals(PmdRole.BASE0F, PmdAtomTokens.fieldPlaceholder)
        assertEquals(p.base02Argb, border(hovered = false, pressed = false))
        assertEquals(p.base05Argb, border(hovered = true, pressed = false))
        assertNull(border(hovered = true, pressed = true))
        assertEquals(p.base07Argb, border(hovered = true, pressed = true, editing = true))
    }

    @Test
    fun railSegmentsTaperAtEndsAndNeverOverlap() {
        val width = 100f
        val knob = PmdAtomTokens.railKnob.toFloat()
        val gap = PmdAtomTokens.railGap.toFloat()
        assertEquals(PmdRailSegments(0f, 0f, knob + gap), pmdRailSegments(width, knob, gap, 0f))
        assertEquals(PmdRailSegments(width - knob, width - knob - gap, width), pmdRailSegments(width, knob, gap, 1f))
        val nearStart = pmdRailSegments(width, knob, gap, 0.01f)
        assertEquals(nearStart.knobStart / 2f, nearStart.fillEnd, 0.0001f)
        for (w in listOf(0f, 2f, 4f, 8f, 100f)) {
            for (percent in -1..101) {
                val (start, fillEnd, trackStart) = pmdRailSegments(w, knob, gap, percent / 100f)
                assertTrue(fillEnd in 0f..start)
                assertTrue(trackStart in (start + knob).coerceAtMost(w)..w)
            }
        }
    }
}
