package dev.popcat19.thorutil

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RotationPolicyTest {
    @Test
    fun lockedWithLockscreenLandscapeForcesLandscapeAboveKeyguardOnBothScreens() {
        val fromAuto = RotationPolicy.resolve(
            userMode = RotationMode.AUTO,
            rotationBottom = false,
            lockscreenLandscape = true,
            keyguardLocked = true,
        )
        assertEquals(RotationMode.LANDSCAPE, fromAuto.mode)
        assertTrue(fromAuto.bottomFollows)
        assertTrue(fromAuto.useA11yOverlay)

        val fromPortrait = RotationPolicy.resolve(
            userMode = RotationMode.PORTRAIT,
            rotationBottom = true,
            lockscreenLandscape = true,
            keyguardLocked = true,
        )
        assertEquals(RotationMode.LANDSCAPE, fromPortrait.mode)
        assertTrue(fromPortrait.bottomFollows)
        assertTrue(fromPortrait.useA11yOverlay)
    }

    @Test
    fun unlockedRestoresUserRotationModeAndOverlayType() {
        val auto = RotationPolicy.resolve(
            userMode = RotationMode.AUTO,
            rotationBottom = true,
            lockscreenLandscape = true,
            keyguardLocked = false,
        )
        assertEquals(RotationMode.AUTO, auto.mode)
        assertTrue(auto.bottomFollows)
        assertFalse(auto.useA11yOverlay)

        val portrait = RotationPolicy.resolve(
            userMode = RotationMode.PORTRAIT,
            rotationBottom = false,
            lockscreenLandscape = true,
            keyguardLocked = false,
        )
        assertEquals(RotationMode.PORTRAIT, portrait.mode)
        assertFalse(portrait.bottomFollows)
        assertFalse(portrait.useA11yOverlay)
    }

    @Test
    fun toggleOffLeavesLockscreenUnderUserRotationMode() {
        val plan = RotationPolicy.resolve(
            userMode = RotationMode.PORTRAIT,
            rotationBottom = true,
            lockscreenLandscape = false,
            keyguardLocked = true,
        )
        assertEquals(RotationMode.PORTRAIT, plan.mode)
        assertTrue(plan.bottomFollows)
        assertFalse(plan.useA11yOverlay)
    }
}
