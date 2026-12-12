package dev.popcat19.thorutil

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DaemonStateTest {
    @Test
    fun trackpadRejectsActiveAndPendingMouseEmu() {
        assertEquals(MouseTrackpadConflict.ACTIVE_OR_RESUMING, mouseTrackpadConflict("1 42 0 1"))
        assertEquals(MouseTrackpadConflict.ACTIVE_OR_RESUMING, mouseTrackpadConflict("0 42 1 1"))
        assertNull(mouseTrackpadConflict("0 42 0 1"))
        assertNull(mouseTrackpadConflict(null))
    }

    @Test
    fun sharedTrackpadRequiresTheDaemonPointerLockProtocol() {
        assertNull(mouseTrackpadConflict("1 42 0 1", shared = true))
        assertNull(mouseTrackpadConflict("0 42 1 1", shared = true))
        assertEquals(MouseTrackpadConflict.LEGACY_DAEMON, mouseTrackpadConflict("0 42 0", shared = true))
        assertEquals(MouseTrackpadConflict.ACTIVE_OR_RESUMING, mouseTrackpadConflict("1 42 0 1"))
    }

    @Test
    fun legacyMouseEmuMayResumeAfterTheSuspendMarkerIsRemoved() {
        assertEquals(MouseTrackpadConflict.LEGACY_DAEMON, mouseTrackpadConflict("1 42"))
        assertEquals(MouseTrackpadConflict.LEGACY_DAEMON, mouseTrackpadConflict("0 42"))
        assertEquals(MouseTrackpadConflict.LEGACY_DAEMON, mouseTrackpadConflict("0 42 0"))
    }
}
