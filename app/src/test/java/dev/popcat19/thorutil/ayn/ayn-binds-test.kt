package dev.popcat19.thorutil.ayn

import dev.popcat19.thorutil.features.BackSession
import dev.popcat19.thorutil.features.InputKey
import dev.popcat19.thorutil.features.RecentsKeyPresses
import android.view.KeyEvent
import dev.popcat19.thorutil.Export
import dev.popcat19.thorutil.Prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AynBindsTest {
    @Test
    fun controllerShortcutsUseXForMouseToggleAndAForAbsoluteAim() {
        val binds = AynBinds.aynBinds(
            focusCombos = true, swapWindows = true, recents = true,
            screenLock = false, trackpadShortcut = false,
        )

        assertEquals(AynAction.MOUSE, binds[KeyEvent.KEYCODE_BUTTON_X])
        assertEquals(AynAction.ABSOLUTE_AIM, binds[KeyEvent.KEYCODE_BUTTON_A])
        assertFalse(binds.containsKey(KeyEvent.KEYCODE_BUTTON_THUMBL))
    }

    @Test
    fun recentsFollowUpsKeepTheDeviceAndSessionOfTheInitialPress() {
        val presses = RecentsKeyPresses { _, _ -> }
        val key = InputKey(1, KeyEvent.KEYCODE_DPAD_DOWN, 108)
        val otherDevice = key.copy(deviceId = 2)
        val otherPhysicalKey = key.copy(scanCode = 0)

        assertEquals(null, presses.followUp(key, KeyEvent.ACTION_UP, 0))
        assertEquals(null, presses.followUp(key, KeyEvent.ACTION_DOWN, 1))
        presses.record(key, 4L)
        assertEquals(null, presses.followUp(otherDevice, KeyEvent.ACTION_UP, 0))
        assertEquals(null, presses.followUp(otherPhysicalKey, KeyEvent.ACTION_UP, 0))
        assertEquals(4L, presses.followUp(key, KeyEvent.ACTION_DOWN, 1))
        assertEquals(4L, presses.followUp(key, KeyEvent.ACTION_UP, 0))
        assertEquals(null, presses.followUp(key, KeyEvent.ACTION_UP, 0))

        presses.record(key, 6L)
        presses.removeDevice(key.deviceId)
        assertEquals(null, presses.followUp(key, KeyEvent.ACTION_UP, 0))
    }

    @Test
    fun freshBackVolumeDownRevokesTheOrdinaryRecentsPressBeforeCapture() {
        val seq = 7L
        val back = InputKey(1, KeyEvent.KEYCODE_BACK, 158)
        val keys = listOf(
            InputKey(1, KeyEvent.KEYCODE_DPAD_DOWN, 108),
            InputKey(1, KeyEvent.KEYCODE_VOLUME_DOWN, 114),
        )
        for (key in keys) {
            val replaced = mutableListOf<Pair<InputKey, Long>>()
            val presses = RecentsKeyPresses { oldKey, oldSeq -> replaced.add(oldKey to oldSeq) }
            val backPress = PadBackPress()
            assertTrue(backPress.start(back, BackSession(seq, attached = false)))
            assertFalse(backPress.expire(false) { it.isCurrent(shown = seq, pending = null) })
            presses.record(key, seq)

            assertEquals(null, presses.followUp(key.copy(deviceId = 2), KeyEvent.ACTION_DOWN, 0))
            assertEquals(null, presses.followUp(key.copy(scanCode = 0), KeyEvent.ACTION_DOWN, 0))
            assertEquals(seq, presses.followUp(key, KeyEvent.ACTION_DOWN, 1))
            assertTrue(replaced.isEmpty())

            assertEquals(null, presses.followUp(key, KeyEvent.ACTION_DOWN, 0))
            assertEquals(listOf(key to seq), replaced)
            assertTrue(backPress.consumeVolume(key, KeyEvent.ACTION_DOWN, freshDown = true, allowChord = true) { true })
            assertEquals(null, presses.followUp(key, KeyEvent.ACTION_UP, 0))
            assertTrue(backPress.consumeVolume(key, KeyEvent.ACTION_UP, freshDown = false, allowChord = true) { true })
            assertEquals(listOf(key to seq), replaced)
        }
    }

    @Test
    fun backVolumeCaptureSignalsRepeatCancellationForScrimOwnedPress() {
        val seq = 7L
        val canceled = mutableListOf<Pair<InputKey, Long>>()
        val cancelRepeat: (InputKey, Long) -> Unit = { key, session ->
            canceled.add(key to session)
        }
        val servicePresses = RecentsKeyPresses(cancelRepeat)
        val scrimPresses = RecentsKeyPresses(cancelRepeat)
        val keys = listOf(
            InputKey(1, KeyEvent.KEYCODE_DPAD_DOWN, 108),
            InputKey(2, KeyEvent.KEYCODE_VOLUME_UP, 115),
        )
        for (key in keys) {
            scrimPresses.record(key, seq)
            assertEquals(null, servicePresses.followUp(key, KeyEvent.ACTION_DOWN, 0))
            servicePresses.stopReplacedRepeat(key, session = null)
            assertTrue(canceled.isEmpty())

            servicePresses.stopReplacedRepeat(key, seq)
            assertEquals(listOf(key to seq), canceled)
            assertEquals(null, servicePresses.followUp(key, KeyEvent.ACTION_UP, 0))
            assertEquals(seq, scrimPresses.followUp(key, KeyEvent.ACTION_UP, 0))
            canceled.clear()
        }
    }

    @Test
    fun padBackReleaseUsesThePhysicalPressAndInitialRecentsRoute() {
        val press = PadBackPress()
        val first = InputKey(1, KeyEvent.KEYCODE_BACK, 158)
        val second = first.copy(deviceId = 2)
        val opening = BackSession(7L, attached = false)
        assertTrue(press.start(first, opening))
        assertFalse(press.start(second, BackSession(8L, attached = true)))
        assertEquals(first, press.key)
        assertEquals(opening, press.overlay)
        assertEquals(7L, press.pendingRequest)
        assertTrue(opening.isCurrent(shown = 7L, pending = null))
        assertEquals(7L, press.pendingRequest)
        press.clear()
        assertEquals(null, press.pendingRequest)
        assertTrue(press.start(second, null))
        assertEquals(second, press.key)
        assertEquals(null, press.overlay)
        assertEquals(null, press.pendingRequest)
        press.clear()
        assertTrue(press.start(first, BackSession(8L, attached = true)))
        assertEquals(null, press.pendingRequest)
    }

    @Test
    fun pendingBackRouteSurvivesAttachmentButNeverTransfersToItsReplacement() {
        val pending = BackSession(7L, attached = false)
        assertTrue(pending.isCurrent(shown = 0L, pending = 7L))
        assertTrue(pending.isCurrent(shown = 7L, pending = 8L))
        assertFalse(pending.isCurrent(shown = 8L, pending = 9L))
        assertFalse(pending.isCurrent(shown = 0L, pending = null))
    }

    @Test
    fun pendingBackConsumesVolumeAfterAttachmentThroughTheMatchingRelease() {
        val press = PadBackPress()
        val back = InputKey(1, KeyEvent.KEYCODE_BACK, 158)
        val volume = InputKey(2, KeyEvent.KEYCODE_VOLUME_DOWN, 114)
        val request = BackSession(7L, attached = false)
        var backVolumeEnabled = true
        fun volumeEvent(key: InputKey, action: Int, freshDown: Boolean = false) =
            press.consumeVolume(key, action, freshDown, allowChord = true) { backVolumeEnabled }

        assertTrue(press.start(back, request))
        assertFalse(press.expire(false) { it.isCurrent(shown = 7L, pending = null) })
        assertTrue(volumeEvent(volume, KeyEvent.ACTION_DOWN, freshDown = true))
        backVolumeEnabled = false
        assertTrue(volumeEvent(volume, KeyEvent.ACTION_DOWN))
        press.clear()
        assertFalse(volumeEvent(volume.copy(deviceId = 3), KeyEvent.ACTION_UP))
        assertFalse(volumeEvent(volume.copy(scanCode = 0), KeyEvent.ACTION_UP))
        assertFalse(volumeEvent(volume.copy(keyCode = KeyEvent.KEYCODE_VOLUME_UP), KeyEvent.ACTION_UP))
        assertTrue(volumeEvent(volume, KeyEvent.ACTION_DOWN))
        assertTrue(volumeEvent(volume, KeyEvent.ACTION_UP))
        assertFalse(volumeEvent(volume, KeyEvent.ACTION_DOWN, freshDown = true))

        assertTrue(press.start(back, request))
        backVolumeEnabled = true
        assertTrue(volumeEvent(volume, KeyEvent.ACTION_DOWN, freshDown = true))
        press.clear()
        assertFalse(volumeEvent(volume, KeyEvent.ACTION_DOWN, freshDown = true))
        assertFalse(volumeEvent(volume, KeyEvent.ACTION_UP))
    }

    @Test
    fun pendingBackDoesNotClaimHardwareVolumeWhileBackVolumeIsDisabled() {
        val press = PadBackPress()
        val back = InputKey(1, KeyEvent.KEYCODE_BACK, 158)
        assertTrue(press.start(back, BackSession(7L, attached = false)))
        val volumeKeys = listOf(
            InputKey(1, KeyEvent.KEYCODE_VOLUME_DOWN, 114),
            InputKey(1, KeyEvent.KEYCODE_VOLUME_UP, 115),
        )
        for (key in volumeKeys) {
            assertFalse(press.consumeVolume(key, KeyEvent.ACTION_DOWN, freshDown = true, allowChord = true) { false })
            assertFalse(press.consumeVolume(key, KeyEvent.ACTION_DOWN, freshDown = false, allowChord = true) { true })
            assertFalse(press.consumeVolume(key, KeyEvent.ACTION_UP, freshDown = false, allowChord = true) { true })
            assertTrue(press.consumeVolume(key, KeyEvent.ACTION_DOWN, freshDown = true, allowChord = true) { true })
            assertTrue(press.consumeVolume(key, KeyEvent.ACTION_UP, freshDown = false, allowChord = true) { false })
        }
    }

    @Test
    fun pendingBackPreservesDpadNavigationUnlessBackVolumeIsEnabled() {
        val press = PadBackPress()
        val back = InputKey(1, KeyEvent.KEYCODE_BACK, 158)
        val dpad = InputKey(1, KeyEvent.KEYCODE_DPAD_UP, 103)
        assertTrue(press.start(back, BackSession(7L, attached = false)))
        assertFalse(press.consumeVolume(dpad, KeyEvent.ACTION_DOWN, freshDown = true, allowChord = true) { false })
        assertFalse(press.consumeVolume(dpad, KeyEvent.ACTION_DOWN, freshDown = true, allowChord = false) { true })
        assertTrue(press.consumeVolume(dpad, KeyEvent.ACTION_DOWN, freshDown = true, allowChord = true) { true })
        press.removeDevice(dpad.deviceId)
        assertFalse(press.consumeVolume(dpad, KeyEvent.ACTION_UP, freshDown = false, allowChord = true) { true })
    }

    @Test
    fun expiredPendingBackReleasesItsOwnerAndKeepsItsOriginalRequestForUp() {
        val press = PadBackPress()
        val back = InputKey(1, KeyEvent.KEYCODE_BACK, 158)
        val second = back.copy(deviceId = 2)
        val volume = InputKey(1, KeyEvent.KEYCODE_VOLUME_DOWN, 114)
        val otherVolume = volume.copy(keyCode = KeyEvent.KEYCODE_VOLUME_UP, scanCode = 115)
        fun volumeEvent(key: InputKey, action: Int, freshDown: Boolean = false) =
            press.consumeVolume(key, action, freshDown, allowChord = true) { true }

        assertTrue(press.start(back, BackSession(7L, attached = false)))
        assertTrue(volumeEvent(volume, KeyEvent.ACTION_DOWN, freshDown = true))
        assertTrue(press.expire(true) { it.isCurrent(shown = 7L, pending = null) })
        press.clear()
        assertFalse(volumeEvent(otherVolume, KeyEvent.ACTION_DOWN, freshDown = true))
        assertTrue(press.start(second, BackSession(7L, attached = true)))
        assertEquals(7L, press.takeExpiredRequest(back))
        assertEquals(null, press.takeExpiredRequest(back))
        assertEquals(second, press.key)
        assertTrue(volumeEvent(volume, KeyEvent.ACTION_UP))
    }

    @Test
    fun freshDownSupersedesExpiredBackAndLostReleaseRecordsArePruned() {
        val press = PadBackPress()
        val back = InputKey(1, KeyEvent.KEYCODE_BACK, 158)
        val request = BackSession(7L, attached = false)
        fun expirePendingBack() {
            assertTrue(press.start(back, request))
            assertTrue(press.expire(true) { it.isCurrent(shown = 7L, pending = null) })
            press.clear()
        }

        expirePendingBack()
        assertTrue(press.start(back, BackSession(7L, attached = true)))
        assertEquals(null, press.takeExpiredRequest(back))
        assertEquals(back, press.key)
        press.clear()

        expirePendingBack()
        assertFalse(press.expire(false) { it.isCurrent(shown = 8L, pending = null) })
        assertEquals(null, press.takeExpiredRequest(back))

        expirePendingBack()
        press.removeDevice(back.deviceId)
        assertEquals(null, press.takeExpiredRequest(back))
    }

    @Test
    fun configImportRejectsNonBooleanTrackpadShortcut() {
        for (value in listOf("false", "true", 1)) {
            assertThrows(IllegalArgumentException::class.java) {
                Export.stage(sequenceOf(Prefs.AYN_TRACKPAD_SHORTCUT to value), setOf(Export.Section.AYN))
            }
        }
    }

    @Test
    fun configImportScopesTrackpadShortcutToAynCombos() {
        val entries = sequenceOf(Prefs.AYN_TRACKPAD_SHORTCUT to true)

        assertEquals(setOf(Export.Section.AYN), Export.stage(entries, setOf(Export.Section.AYN)).affectedSections)
        assertEquals(emptySet<Export.Section>(), Export.stage(entries, setOf(Export.Section.PIN)).affectedSections)
    }
}
