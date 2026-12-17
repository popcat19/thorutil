package dev.popcat19.thorutil.pmd

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// Purpose: Check native reveal and Select against PMD navigation and focused control lifetimes.
class CardNavigationTest {
    @Test
    fun matchesPlaygroundScrollFixturesAndRepeatedReveal() {
        // project-minimalist-design@196f9e855d40363a183ef010f7b608c6a3774149/test/stratified-scroll.json
        val spec = checkNotNull(javaClass.getResourceAsStream("/stratified-scroll.json")).reader().use {
            JsonParser.parseReader(it).asJsonObject
        }
        assertEquals(1, spec.get("schemaVersion").asInt)
        for (group in listOf("card", "focus")) {
            val cases = spec.getAsJsonArray(group)
            assertTrue(cases.size() > 0)
            for (entry in cases) {
                val row = entry.asJsonObject
                fun value(name: String) = row.get(name).asInt
                val expected = value("expected")
                for (current in listOf(value("currentScroll"), expected)) {
                    val actual = if (group == "card") {
                        PmdScroll.lookaheadTarget(value("index"), value("count"), value("itemStart"), value("itemSize"),
                            value("viewportSize"), current, value("maxScroll"), value("margin"))
                    } else {
                        PmdScroll.focusTarget(value("itemStart"), value("itemSize"), value("viewportSize"),
                            current, value("maxScroll"), value("margin"))
                    }
                    assertEquals(row.get("name").asString, expected, actual)
                }
            }
        }
    }

    @Test
    fun expansionUsesWholeFittingCardThenControlRelativeToLongCard() {
        val card = VerticalBounds(420, 200)
        val first = VerticalBounds(80, 28)
        val last = VerticalBounds(590, 28)
        fun reveal(size: Int, control: VerticalBounds?, current: Int = 220) =
            PmdScroll.openTarget(card.copy(size = size), control, 300, current, 800, 8)
        assertEquals(370, reveal(200, first))
        for (size in 285..300) {
            val offset = reveal(size, first)
            assertTrue(offset <= card.start && card.start + size <= offset + 300)
        }
        assertEquals(412, reveal(640, null))
        assertEquals(328, reveal(640, first))
        assertEquals(800, reveal(640, last))
        assertEquals(400, reveal(640, first, current = 800))
    }

    @Test
    fun heldGamepadSelectDoesNotRepeatOrSendAnUnpairedUpToAnEditor() {
        val navigation = CardNavigation()
        val key = CardActivation()
        var calls = 0
        navigation.focus(CardControl { calls++ })
        assertFalse(key.handle(true, 0, inside = false, editing = false, navigation))
        assertTrue(key.handle(true, 0, inside = true, editing = false, navigation))
        assertTrue(key.handle(true, 1, inside = true, editing = true, navigation))
        assertTrue(key.handle(false, 0, inside = true, editing = true, navigation))
        assertFalse(key.handle(true, 0, inside = true, editing = true, navigation))
        assertFalse(key.handle(false, 0, inside = true, editing = true, navigation))
        assertEquals(1, calls)
    }

    @Test
    fun selectOnlyRunsTheCurrentEligibleActionAndKeepsFocus() {
        val navigation = CardNavigation(touchEntry = true)
        val calls = mutableListOf<String>()
        val first = CardControl { calls.add("first") }
        val second = CardControl { calls.add("second") }
        assertFalse(navigation.select())
        navigation.focus(first)
        assertTrue(navigation.select())
        assertSame(first, navigation.focused)
        navigation.focus(second)
        navigation.blur(first)
        assertTrue(navigation.select())
        navigation.blur(second)
        assertFalse(navigation.select())
        navigation.focus(CardControl(null))
        assertFalse(navigation.select())
        assertEquals(listOf("first", "second"), calls)
    }
}
