package dev.popcat19.thorutil.pmd

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// Purpose: Compare controller behavior against every pinned rail navigation transition.
class SliderNavigationTest {
    @Test
    fun matchesAllPinnedTransitionsWithoutChangingUnrelatedValues() {
        val table = checkNotNull(javaClass.getResourceAsStream("/pmd-components.json")).reader().use {
            JsonParser.parseReader(it).asJsonObject.getAsJsonObject("rail").getAsJsonObject("navigation")
        }
        assertEquals(SliderLevel.entries.map { it.name.lowercase() }.toSet(), table.keySet())
        for (level in SliderLevel.entries) {
            val transitions = table.getAsJsonObject(level.name.lowercase())
            assertEquals(SliderInput.entries.map { it.name.lowercase() }.toSet(), transitions.keySet())
            for (input in SliderInput.entries) {
                val steps = mutableListOf<Int>()
                val slider = SliderNavigation(null, {}, steps::add)
                slider.focus(true)
                if (level != SliderLevel.ROW) slider.handle(SliderInput.ACTIVATE)
                if (level == SliderLevel.NUMBER) slider.handle(SliderInput.ACTIVATE)
                assertEquals(level, slider.level)
                val expected = transitions.get(input.name.lowercase()).asString
                val name = "$level.$input"
                val handled = slider.handle(input)
                assertEquals(name, expected !in listOf("parent", "browse"), handled)
                val target = SliderLevel.entries.find { it.name.lowercase() == expected } ?: level
                assertEquals(name, target, slider.level)
                val delta = when (expected) {
                    "increase" -> listOf(1)
                    "decrease" -> listOf(-1)
                    else -> emptyList()
                }
                assertEquals(name, delta, steps)
            }
        }
    }

    @Test
    fun gamepadAndDockShareOneFocusStopAndIgnoreHeldActivation() {
        val card = CardNavigation()
        val back = PmdSubBackRegistry()
        val edits = mutableListOf<Boolean>()
        val slider = SliderNavigation(back, edits::add) { error("unexpected step") }
        val control = CardControl(slider) { slider.handle(SliderInput.ACTIVATE) }
        val key = CardActivation()
        slider.focus(true)
        card.focus(control)
        fun press() {
            assertTrue(key.handle(true, 0, true, back.hasActive, card))
            assertTrue(key.handle(true, 1, true, back.hasActive, card))
            assertTrue(key.handle(false, 0, true, back.hasActive, card))
            assertSame(control, card.focused)
        }
        press()
        assertTrue(back.hasActive)
        assertEquals(SliderLevel.RAIL, slider.level)
        press()
        assertEquals(SliderLevel.NUMBER, slider.level)
        assertTrue(card.select())
        assertEquals(SliderLevel.RAIL, slider.level)
        assertTrue(slider.handle(SliderInput.BACK))
        assertFalse(back.hasActive)
        assertFalse(slider.handle(SliderInput.BACK))
        assertEquals(listOf(true, false), edits)
        assertSame(control, card.focused)
    }

    @Test
    fun blurOrDisposalReleasesNestedBackAndRejectsStaleActions() {
        val back = PmdSubBackRegistry()
        val slider = SliderNavigation(back, {}) { error("unexpected step") }
        slider.focus(true)
        repeat(2) { slider.handle(SliderInput.ACTIVATE) }
        slider.handle(SliderInput.BACK, repeat = true)
        assertEquals(SliderLevel.NUMBER, slider.level)
        slider.focus(false)
        assertFalse(back.hasActive)
        assertFalse(slider.handle(SliderInput.ACTIVATE))
        assertFalse(slider.handle(SliderInput.RIGHT))
        slider.focus(true)
        assertEquals(SliderLevel.ROW, slider.level)
    }
}
