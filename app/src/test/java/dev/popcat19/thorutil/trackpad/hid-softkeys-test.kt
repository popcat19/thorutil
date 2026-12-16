package dev.popcat19.thorutil.trackpad

import dev.popcat19.thorutil.Export
import dev.popcat19.thorutil.Prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

// Purpose: Check HID layout limits, key mappings and config validation.
class HidSoftkeysTest {
    @Test fun defaultLeavesRoomForImeAndExit() {
        val row = HidSoftkeys.parse(HidSoftkeys.DEFAULT).single()
        assertEquals(listOf("Ctrl", "Shift", "Alt", "Space", "Left", "Right"), row.map { it.label })
        assertEquals(listOf(29, 42, 56, 57), row.filterIsInstance<HidSoftkeys.Key.Hold>().map { it.code })
        assertEquals(listOf(false, true), row.filterIsInstance<HidSoftkeys.Key.Mouse>().map { it.right })
    }

    @Test fun thinkPadAlignsInvertedTAndKeepsNavigationAndEditingKeys() {
        val rows = HidSoftkeys.parse(HidSoftkeys.THINKPAD)
        val (upper, lower) = rows.map { row -> row.map { (it as HidSoftkeys.Key.Hold).code } }
        assertEquals(upper.size + 2, lower.size)
        assertEquals(listOf(1, 15, 102, 107, 103, 111), upper)
        assertEquals(listOf(29, 42, 56, 105, 108, 106, 104, 109), lower)
        assertEquals(upper.indexOf(103), lower.indexOf(108))
    }

    @Test fun optionalNavigationRowKeepsArrowKeysDistinctFromMouseButtons() {
        val rows = HidSoftkeys.parse("  ctrl  M1 m2\r\nesc tab HOME LEFT up down right end  ")
        assertEquals(2, rows.size)
        assertEquals(listOf(1, 15, 102, 105, 103, 108, 106, 107), rows.last().map { (it as HidSoftkeys.Key.Hold).code })
    }

    @Test fun functionKeysAndSymbolsUseDesktopCodes() {
        val row = HidSoftkeys.parse("F1 f10 F11 F12 z 9\n/ !").flatten()
        assertEquals(listOf(59, 68, 87, 88, 44, 10, 53), row.filterIsInstance<HidSoftkeys.Key.Hold>().map { it.code })
        assertEquals(HidSoftkeys.Key.Symbol("!"), row.last())
        for (ch in '!'..'~') assertEquals(1, HidSoftkeys.parse(ch.toString()).single().size)
    }

    @Test fun invalidLayoutsCannotReplaceTheSavedConfig() {
        val section = setOf(Export.Section.TRACKPAD)
        fun stage(text: String) = Export.stage(sequenceOf(Prefs.TRACKPAD_SOFTKEYS to text), section)
        assertEquals(section, stage(HidSoftkeys.DEFAULT).affectedSections)
        for (text in listOf("", "  ", "CTRL\nCTRL", "a A", "F13", "IME", "EXIT", "é", "Ctrl+Z",
            "A B C D E F G", "A\n1 2 3 4 5 6 7 8 9", "A\nB\nC", "a".repeat(257))) {
            assertThrows(IllegalArgumentException::class.java) { stage(text) }
        }
    }
}
