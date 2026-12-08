package dev.popcat19.thorutil.pmd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Purpose: Checks the Mouse pilot's exported geometry, state precedence, and rail math.

class PmdMouseContractTest {
    @Test
    fun resolvesPaintedGeometryFromSnapshot() {
        assertEquals(2, PmdMouseTokens.stroke)
        assertEquals(28, PmdMouseTokens.toggleWidth)
        assertEquals(16, PmdMouseTokens.toggleHeight)
        assertEquals(24, PmdMouseTokens.fieldHeight)
        assertEquals(40, PmdMouseTokens.fieldMinWidth)
        assertEquals(24, PmdMouseTokens.railHeight)
        assertEquals(12, PmdMouseTokens.railBar)
        assertEquals(4, PmdMouseTokens.railKnob)
        assertEquals(4, PmdMouseTokens.railGap)
        assertEquals(4, PmdMouseTokens.railLeading.topRight)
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
    fun fieldEditingAndErrorWinOverPressButNotDisabled() {
        val pressed = PmdControlInput(hovered = true, focused = true, pressed = true)
        assertNull(pressed.field(error = false, editing = false).outline)
        assertEquals(PmdRole.BASE07, pressed.field(error = true, editing = false).outline)
        assertEquals(PmdRole.BASE07, pressed.field(error = false, editing = true).outline)
        val disabled = pressed.copy(enabled = false).field(error = true, editing = true)
        assertEquals(PmdControlPaint(PmdRole.BASE00, PmdRole.BASE03, PmdRole.BASE03), disabled)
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
    fun railSegmentsTaperAtEndsAndNeverOverlap() {
        val width = 100f
        val knob = PmdMouseTokens.railKnob.toFloat()
        val gap = PmdMouseTokens.railGap.toFloat()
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
