package dev.popcat19.thorutil.diag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DiagCodecTest {
    @Test
    fun formatLineEscapesJsonAndFormatsTypes() {
        val line = DiagCodec.formatLine(
            seq = 7L,
            wallMs = 1700000000000L,
            uptimeMs = 12345L,
            surface = "home",
            domain = DiagDomain.IME,
            event = "show_ime_call",
            fields = linkedMapOf(
                "pass" to "initial",
                "immOk" to true,
                "seq" to 2,
                "axis" to 0.5f,
                "note" to "a\"b\\c\nd",
                "missing" to null,
            ),
        )
        assertEquals(
            "{\"seq\":7,\"ts\":1700000000000,\"up\":12345,\"surface\":\"home\",\"domain\":\"ime\",\"event\":\"show_ime_call\",\"d\":{\"pass\":\"initial\",\"immOk\":true,\"seq\":2,\"axis\":0.500,\"note\":\"a\\\"b\\\\c\\nd\",\"missing\":null}}",
            line,
        )
    }

    @Test
    fun compactLogcatOmitsEmptyFieldsAndJoinsPairs() {
        assertEquals("[recents/state] open", DiagCodec.compactLogcat("recents", DiagDomain.STATE, "open", emptyMap()))
        assertEquals(
            "[settings/input] enter_card card=DIAG ok=true",
            DiagCodec.compactLogcat(
                "settings",
                DiagDomain.INPUT,
                "enter_card",
                linkedMapOf("card" to "DIAG", "ok" to true),
            ),
        )
    }

    @Test
    fun appendWithRotationPreservesPrevAndActiveWithinCap() {
        val dir = File.createTempFile("diag-test", "").apply {
            delete()
            mkdirs()
        }
        try {
            val active = File(dir, "active.jsonl")
            val prev = File(dir, "prev.jsonl")

            DiagCodec.appendWithRotation(active, prev, "line-1-aaaaaaaaaa", maxBytes = 40L)
            DiagCodec.appendWithRotation(active, prev, "line-2-bbbbbbbbbb", maxBytes = 40L)
            assertFalse(prev.exists())

            // Third line exceeds 40B cap -> active rotates to prev, new active starts fresh.
            val total = DiagCodec.appendWithRotation(active, prev, "line-3-cccccccccc", maxBytes = 40L)
            assertTrue(prev.exists())
            assertTrue(active.exists())
            assertTrue(total > 0L)

            val combined = DiagCodec.readCombined(active, prev)
            assertEquals("line-1-aaaaaaaaaa\nline-2-bbbbbbbbbb\nline-3-cccccccccc\n", combined)

            // Another rotation drops the oldest generation cleanly.
            DiagCodec.appendWithRotation(active, prev, "line-4-dddddddddd", maxBytes = 40L)
            DiagCodec.appendWithRotation(active, prev, "line-5-eeeeeeeeee", maxBytes = 40L)
            val afterSecondRotate = DiagCodec.readCombined(active, prev)
            assertFalse(afterSecondRotate.contains("line-1-aaaaaaaaaa"))
            assertTrue(afterSecondRotate.contains("line-3-cccccccccc"))
            assertTrue(afterSecondRotate.contains("line-5-eeeeeeeeee"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
