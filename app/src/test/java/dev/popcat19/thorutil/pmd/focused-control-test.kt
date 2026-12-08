package dev.popcat19.thorutil.pmd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PmdFocusedControlTest {
    private val deviceId = 1

    @Test
    fun activatingOldDockTargetDoesNotActivateTheNewControl() {
        val focus = PmdFocusedControl()
        var activations = 0
        val previous = PmdControlFocus({ PmdControlAction.ACTIVATE }) { activations++ }
        val current = PmdControlFocus({ PmdControlAction.EDIT_FIELD }) { activations++ }
        focus.focus(previous)
        val oldActivation = checkNotNull(focus.currentActivation())
        focus.focus(current)
        val newActivation = checkNotNull(focus.currentActivation())
        focus.clear(previous)

        assertFalse(focus.activate(oldActivation))
        assertTrue(focus.activate(newActivation))
        assertEquals(1, activations)
        focus.clear(current)
        assertFalse(focus.activate(newActivation))
    }

    @Test
    fun pressReleasesOnlyOnceAndIsCanceledByFocusLossOrCanceledKeyUp() {
        val focus = PmdFocusedControl()
        val target = PmdControlFocus({ PmdControlAction.ACTIVATE }) {}
        val other = PmdControlFocus({ PmdControlAction.EDIT_FIELD }) {}
        focus.focus(target)
        focus.press(deviceId)
        assertEquals(focus.currentActivation(), focus.release(deviceId, canceled = false))
        assertNull(focus.release(deviceId, canceled = false))

        focus.press(deviceId)
        focus.focus(other)
        focus.focus(target)
        assertNull(focus.release(deviceId, canceled = false))

        focus.press(deviceId)
        assertNull(focus.release(deviceId, canceled = true))
        assertNull(focus.release(deviceId, canceled = false))
    }

    @Test
    fun modeChangeOnTheSameControlRejectsOldPressAndDockAction() {
        val focus = PmdFocusedControl()
        var action = PmdControlAction.ADJUST_SLIDER
        var activations = 0
        val control = PmdControlFocus({ action }) { activations++ }
        focus.focus(control)
        val oldActivation = checkNotNull(focus.currentActivation())
        focus.press(deviceId)

        action = PmdControlAction.EDIT_VALUE
        assertNull(focus.release(deviceId, canceled = false))
        assertFalse(focus.activate(oldActivation))
        assertTrue(focus.activate(checkNotNull(focus.currentActivation())))
        assertEquals(1, activations)
    }

    @Test
    fun explicitCancelAndDockActivationEachDisarmHardwarePress() {
        val focus = PmdFocusedControl()
        var activations = 0
        focus.focus(PmdControlFocus({ PmdControlAction.DONE }) { activations++ })
        focus.press(deviceId)
        focus.cancelPress()
        assertNull(focus.release(deviceId, canceled = false))

        focus.press(deviceId)
        assertTrue(focus.activate(checkNotNull(focus.currentActivation())))
        assertNull(focus.release(deviceId, canceled = false))
        assertEquals(1, activations)
    }

    @Test
    fun foreignReleaseDoesNotConsumeCurrentActivation() {
        val focus = PmdFocusedControl()
        focus.focus(PmdControlFocus({ PmdControlAction.EDIT_VALUE }) {})
        focus.press(deviceId)
        val nextDevice = 2
        focus.press(nextDevice)

        assertTrue(focus.capturesKeyFrom(deviceId))
        assertNull(focus.release(deviceId, canceled = false))
        assertFalse(focus.capturesKeyFrom(deviceId))
        assertTrue(focus.capturesKeyFrom(nextDevice))
        assertEquals(focus.currentActivation(), focus.release(nextDevice, canceled = false))
        assertFalse(focus.capturesKeyFrom(nextDevice))
    }

    @Test
    fun cancelDisarmsActivationButStillConsumesItsRelease() {
        val focus = PmdFocusedControl()
        focus.focus(PmdControlFocus({ PmdControlAction.EDIT_VALUE }) {})
        focus.press(deviceId)
        focus.cancelPress()

        assertTrue(focus.capturesKeyFrom(deviceId))
        assertNull(focus.release(deviceId, canceled = false))
        assertFalse(focus.capturesKeyFrom(deviceId))
    }

    @Test
    fun cardEntryCapturesReleaseWithoutActivatingFocusedControl() {
        val focus = PmdFocusedControl()
        focus.press(deviceId, canActivate = false)
        focus.focus(PmdControlFocus({ PmdControlAction.EDIT_VALUE }) {})

        assertTrue(focus.capturesKeyFrom(deviceId))
        assertNull(focus.release(deviceId, canceled = false))
        assertFalse(focus.capturesKeyFrom(deviceId))
    }
}
