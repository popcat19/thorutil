package dev.popcat19.thorutil.stick_rgb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StickRgbSettingsTest {
    @Test
    fun enablePairRoundTripsAndEditsOnlyTheSelectedSide() {
        for (left in listOf(false, true)) for (right in listOf(false, true)) {
            val mask = StickMask(left, right)
            assertEquals(mask, StickMask.decode(mask.encode()))
            assertEquals(StickMask(!left, right), mask.with(StickSide.LEFT, !left))
            assertEquals(StickMask(left, !right), mask.with(StickSide.RIGHT, !right))
            assertEquals(left || right, mask.any)
        }
        assertNull(StickMask.decode("1,0,0"))
        assertNull(StickMask.decode("0,2"))
    }

    @Test
    fun masterRestoresAOneStickMaskOrDefaultsToBoth() {
        val leftOnly = StickMask(true, false)
        assertEquals(leftOnly, StickMask.restore(leftOnly.encode()))
        assertEquals(StickMask(false, true), StickMask.restore("0,1"))
        assertEquals(StickMask.BOTH, StickMask.restore("0,0"))
        assertEquals(StickMask.BOTH, StickMask.restore(null))
        assertFalse(StickMask.OFF.any)
        assertTrue(StickMask.BOTH.any)
    }

    @Test
    fun colorsAcceptOdinFormatsAndPreserveTheOtherSide() {
        val colors = StickColors.decode("#ffbf00ff,#2be0d8")!!
        assertEquals("#FFBF00FF,#2BE0D8", colors.encode())
        assertEquals("#00FF00,#2BE0D8", colors.with(StickSide.LEFT, "#00FF00").encode())
        assertEquals("#FFBF00FF,#FFFFFF", colors.with(StickSide.RIGHT, "#FFFFFF").encode())
        assertEquals("#AABBCC", StickColors.parse(" aabbcc "))
        assertNull(StickColors.parse("#1234567"))
        assertNull(StickColors.parse("#aabbcc'"))
        assertNull(StickColors.decode("#123456"))
    }

    @Test
    fun brightnessUsesDecimalFractionsAndRejectsInvalidValues() {
        assertEquals("0.01", StickRgbState.encodeBrightness(1))
        assertEquals("0.02", StickRgbState.encodeBrightness(2))
        assertEquals("0.29", StickRgbState.encodeBrightness(29))
        assertEquals("0", StickRgbState.encodeBrightness(0))
        assertEquals("1", StickRgbState.encodeBrightness(100))
        assertNull(StickRgbState.encodeBrightness(-1))
        assertNull(StickRgbState.encodeBrightness(101))
        for (invalid in listOf("NaN", "Infinity", "-0.1", "1.1", "")) {
            assertNull(StickRgbState.decode("0,0", "#FFBF00FF,#2BE0D8", invalid))
        }
    }

    @Test
    fun incompleteOrInvalidOdinStateIsUnavailable() {
        assertNull(StickRgbState.decode(null, "#FFBF00FF,#2BE0D8", "0.02"))
        assertNull(StickRgbState.decode("0,0", "garbage", "0.02"))
        assertNull(StickRgbState.decode("0,0", "#FFBF00FF,#2BE0D8", null))
        assertEquals(
            StickRgbState(StickMask.OFF, StickColors("#FFBF00FF", "#2BE0D8"), 0.02f),
            StickRgbState.decode("0,0", "#ffbf00ff,#2be0d8", "0.02"),
        )
    }
}
