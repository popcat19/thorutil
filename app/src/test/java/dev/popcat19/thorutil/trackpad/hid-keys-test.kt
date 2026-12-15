package dev.popcat19.thorutil.trackpad

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Purpose: Verify desktop keyboard output, concurrent holds and upper-panel rotation.
class HidKeysTest {
    private val events = mutableListOf<String>()
    private val keys = HidKeys { events += it }

    @Test fun shortcutsAndToolbarShareOneControlHold() {
        keys.toolbar(29, true)
        keys.event(KeyEvent.KEYCODE_CTRL_LEFT, true, KeyEvent.META_CTRL_ON)
        keys.event(KeyEvent.KEYCODE_Z, true, KeyEvent.META_CTRL_ON)
        keys.event(KeyEvent.KEYCODE_Z, false, KeyEvent.META_CTRL_ON)
        keys.event(KeyEvent.KEYCODE_CTRL_LEFT, false, 0)
        assertEquals(listOf("key 29 1", "key 44 1", "key 44 0"), events)
        keys.toolbar(29, false)
        assertEquals("key 29 0", events.last())
    }

    @Test fun transientControlAndShiftReleasedAfterKey() {
        keys.event(KeyEvent.KEYCODE_DEL, true, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)
        keys.event(KeyEvent.KEYCODE_DEL, false, 0)
        assertEquals(listOf("key 42 1", "key 29 1", "key 14 1", "key 14 0", "key 29 0", "key 42 0"), events)
    }

    @Test fun commitsAreAtomicAndRejectSystemKeys() {
        assertFalse(keys.text("skip é\n"))
        assertFalse(keys.event(KeyEvent.KEYCODE_POWER, true, 0))
        assertTrue(events.isEmpty())
        assertTrue(keys.text("A!\r\n"))
        assertEquals(listOf("key 42 1", "key 30 1", "key 30 0", "key 42 0", "key 42 1", "key 2 1", "key 2 0", "key 42 0", "key 28 1", "key 28 0"), events)
    }

    @Test fun printableAsciiHasDistinctBalancedStrokes() {
        val seen = mutableSetOf<List<String>>()
        for (ch in ' '..'~') {
            events.clear()
            assertTrue(keys.text(ch.toString()))
            assertTrue(seen.add(events.toList()))
            val half = events.size / 2
            assertEquals(events.take(half).map { it.dropLast(1) + "0" }, events.takeLast(half).reversed())
        }
    }

    @Test fun disconnectReleasesSpaceAndShiftOnce() {
        keys.toolbar(57, true)
        keys.toolbar(42, true)
        keys.text("!")
        keys.reset()
        keys.reset()
        assertEquals(listOf("key 57 1", "key 42 1", "key 2 1", "key 2 0", "key 42 0", "key 57 0"), events)
    }

    @Test fun simultaneousDragsReleaseAfterLastSource() {
        val clicks = mutableListOf<Boolean>()
        val mouse = AimKeyHolds { _, pressed -> clicks += pressed }
        mouse.update(false, AimKeyHolds.TOOLBAR, true)
        mouse.update(false, AimKeyHolds.UPPER, true)
        mouse.update(false, AimKeyHolds.TOOLBAR, false)
        assertEquals(listOf(true), clicks)
        mouse.update(false, AimKeyHolds.UPPER, false)
        assertEquals(listOf(true, false), clicks)
    }

    @Test fun flatPointerKeepsModifiersUntilBothSidesRelease() {
        var mask = FlatMouseProcess.updateModifiers(0, 29, true)
        mask = FlatMouseProcess.updateModifiers(mask, 97, true)
        mask = FlatMouseProcess.updateModifiers(mask, 42, true)
        mask = FlatMouseProcess.updateModifiers(mask, 29, false)
        assertEquals(KeyEvent.META_CTRL_RIGHT_ON or KeyEvent.META_SHIFT_LEFT_ON, mask)
        assertEquals(mask, FlatMouseProcess.updateModifiers(mask, 57, true))
        mask = FlatMouseProcess.updateModifiers(mask, 42, false)
        assertEquals(0, FlatMouseProcess.updateModifiers(mask, 97, false))
    }

    @Test fun topPanelTracksRotation() {
        val expected = listOf(0.25f to 0.5f, 0.5f to 0.75f, 0.75f to 0.5f, 0.5f to 0.25f)
        assertEquals(expected, (0..3).map { topPadPoint(0.25f, 0.5f, it) })
    }
}
