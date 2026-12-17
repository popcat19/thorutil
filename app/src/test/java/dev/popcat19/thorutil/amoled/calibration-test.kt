// Purpose: Check upper preview bounds, native wire order and private task recognition.
package dev.popcat19.thorutil.amoled

import dev.popcat19.thorutil.recents.RecentsTasks
import org.junit.Assert.*
import org.junit.Test

class CalibrationTest {
    @Test fun originalFirst() {
        assertArrayEquals(byteArrayOf(0, 96, 0, 6, 0, 100), Curve().packet())
        assertArrayEquals(byteArrayOf(1, -96, 24, 5, 9, 100), Curve(true, 24, 5, 9, 160).packet())
    }

    @Test fun bounds() {
        for (cutoff in 0..255) {
            val accepted = runCatching { Curve(cutoff = cutoff).packet() }.isSuccess
            assertEquals(cutoff in 48..160 && cutoff % 4 == 0, accepted)
        }
        for (channel in -1..26) {
            for (curve in listOf(Curve(red = channel), Curve(green = channel), Curve(blue = channel))) {
                assertEquals(channel in 0..24, runCatching { curve.packet() }.isSuccess)
            }
        }
    }

    @Test fun identifyOnlyCalibrationTasks() {
        assertEquals("Gray pattern", RecentsTasks.calibrationLabel("dev.popcat19.thorutil/dev.popcat19.thorutil.amoled.PatternActivity"))
        assertEquals("AMOLED controls", RecentsTasks.calibrationLabel("dev.popcat19.thorutil/.amoled.CalibrationActivity"))
        assertNull(RecentsTasks.calibrationLabel("com.termux/com.termux.app.TermuxActivity"))
        assertNull(RecentsTasks.calibrationLabel("dev.popcat19.thorutil/.MainActivity"))
    }
}
