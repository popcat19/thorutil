package dev.popcat19.thorutil.trackpad

import dev.popcat19.thorutil.Export
import dev.popcat19.thorutil.Prefs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackpadGestureTest {
    @Test
    fun secondContactHoldsUntilReleasedOrCancelled() {
        val drag = TrackpadDrag(doubleTapMs = 300L, slop = 8f)
        drag.arm(30f, 40f, 100L)
        assertTrue(drag.down(32f, 38f, 240L))
        assertTrue(drag.active)
        assertTrue(drag.cancel())
        assertFalse(drag.active)
        assertFalse(drag.cancel())
        assertFalse(drag.down(32f, 38f, 250L))
    }

    @Test
    fun lateOrDistantContactStartsANewGesture() {
        val drag = TrackpadDrag(doubleTapMs = 300L, slop = 8f)
        drag.arm(30f, 40f, 100L)
        assertFalse(drag.down(30f, 40f, 401L))
        drag.arm(30f, 40f, 500L)
        assertFalse(drag.down(40f, 40f, 550L))
    }

    @Test
    fun sensitivityScalesMovementBeforeRounding() {
        val gesture = TrackpadGesture(0f) { 0.5f }
        gesture.down(0f, 0f, 100L)
        assertNull(gesture.move(1f, -1f))
        assertEquals(TrackpadGesture.Move(1, -1), gesture.move(2f, -2f))
    }

    @Test
    fun quickTapToleranceDoesNotDelayMovement() {
        val gesture = TrackpadGesture(tapSlop = 8f)
        gesture.down(100f, 100f, 10L)
        assertEquals(TrackpadGesture.Move(2, -1), gesture.move(102f, 99f))
        assertTrue(gesture.up(103f, 99f, 150L))
        assertFalse(gesture.up(103f, 99f, 160L))
    }

    @Test
    fun dragEmitsRelativeMovesAndNeverClicks() {
        val gesture = TrackpadGesture(8f)
        gesture.down(10f, 10f, 0L)
        assertEquals(TrackpadGesture.Move(12, -9), gesture.move(22f, 1f))
        assertEquals(TrackpadGesture.Move(-2, 3), gesture.move(20f, 4f))
        assertFalse(gesture.up(10f, 10f, 100L))
    }

    @Test
    fun accumulatesFractionalMovementUntilAWholePixel() {
        val gesture = TrackpadGesture(0f)
        gesture.down(0f, 0f, 0L)
        assertNull(gesture.move(0.5f, -0.5f))
        assertEquals(TrackpadGesture.Move(1, -1), gesture.move(1.25f, -1.25f))
        assertEquals(TrackpadGesture.Move(1, -1), gesture.move(2f, -2f))
    }

    @Test
    fun firstPixelMovesEvenDuringAHeldDrag() {
        val gesture = TrackpadGesture(tapSlop = 2f)
        val drag = TrackpadDrag(doubleTapMs = 300L, slop = 8f)
        drag.arm(100f, 100f, 10L)
        assertTrue(drag.down(100f, 100f, 60L))
        gesture.down(100f, 100f, 60L)
        assertEquals(TrackpadGesture.Move(1, 1), gesture.move(101f, 101f))
        assertEquals(TrackpadGesture.Move(-1, -1), gesture.move(100f, 100f))
        assertTrue(drag.cancel())
    }

    @Test
    fun movingBeyondTapToleranceAndReturningDoesNotClick() {
        val gesture = TrackpadGesture(tapSlop = 2f)
        gesture.down(100f, 100f, 10L)
        gesture.move(103f, 100f)
        gesture.move(100f, 100f)
        assertFalse(gesture.up(100f, 100f, 150L))
    }

    @Test
    fun slowAndFastSwipesCoverTheSameDistanceAcrossTouchSlop() {
        fun travel(samples: List<Float>): Int {
            val gesture = TrackpadGesture(8f)
            gesture.down(0f, 0f, 0L)
            return samples.sumOf { gesture.move(it, 0f)?.x ?: 0 }
        }
        assertEquals(20, travel(listOf(20f)))
        assertEquals(20, travel(listOf(3f, 7f, 10f, 15f, 20f)))
    }

    @Test
    fun restingOnEitherPadKeepsCursorVisibleUntilBothRelease() {
        val holds = CursorHolds()
        assertTrue(holds.idleAllowed)
        holds.contact(AimKeyHolds.TAP, true)
        assertFalse(holds.idleAllowed)
        holds.contact(AimKeyHolds.UPPER, true)
        holds.contact(AimKeyHolds.TAP, false)
        assertFalse(holds.idleAllowed)
        holds.contact(AimKeyHolds.UPPER, false)
        assertTrue(holds.idleAllowed)
    }

    @Test
    fun liftingAPadDoesNotRestartIdleTimeoutWhileButtonIsHeld() {
        val holds = CursorHolds()
        holds.button(TrackpadButton.PRIMARY, true)
        holds.contact(AimKeyHolds.UPPER, true)
        holds.contact(AimKeyHolds.UPPER, false)
        assertFalse(holds.idleAllowed)
        holds.button(TrackpadButton.PRIMARY, false)
        assertTrue(holds.idleAllowed)
    }

    @Test
    fun flatCursorClampsToDisplayAndImmediatelyMovesAwayFromEdges() {
        val cursor = FlatCursorPosition(1920, 1080)
        assertEquals(960, cursor.x)
        assertEquals(540, cursor.y)
        cursor.move(Int.MAX_VALUE, Int.MIN_VALUE)
        assertEquals(1919, cursor.x)
        assertEquals(0, cursor.y)
        cursor.move(-10, 20)
        assertEquals(1909, cursor.x)
        assertEquals(20, cursor.y)
    }

    @Test
    fun longPressOutsideSlopAndCancelledTouchesDoNotClick() {
        val gesture = TrackpadGesture(6f)
        gesture.down(10f, 10f, 0L)
        assertFalse(gesture.up(10f, 10f, 400L))
        gesture.down(10f, 10f, 450L)
        assertFalse(gesture.up(18f, 10f, 460L))
        gesture.down(10f, 10f, 480L)
        gesture.cancel()
        assertNull(gesture.move(30f, 30f))
        assertFalse(gesture.up(10f, 10f, 490L))
    }

    @Test
    fun wheelStepsFollowFingerTravelOnBothAxes() {
        val scroll = TrackpadScroll(32f, wholeSteps = true)
        scroll.start(100f, 100f)
        assertNull(scroll.move(116f, 116f))
        assertEquals(TrackpadScroll.Wheel(-1f, 1f), scroll.move(132f, 132f))
        assertEquals(TrackpadScroll.Wheel(2f, -2f), scroll.move(68f, 68f))
    }

    @Test
    fun naturalScrollReversesWholeAndFractionalVerticalSteps() {
        for (delta in listOf(-32f, -1f, -0.125f, 0.125f, 1f, 32f)) {
            assertEquals(-delta, trackpadVerticalScroll(delta, natural = true))
            assertEquals(delta, trackpadVerticalScroll(delta, natural = false))
        }
        assertEquals(0f, trackpadVerticalScroll(0f, natural = true))
    }

    @Test
    fun naturalScrollImportsOnlyAsATrackpadToggle() {
        val section = setOf(Export.Section.TRACKPAD)
        val key = Prefs.TRACKPAD_NATURAL_SCROLL
        for (value in listOf(true, false)) {
            assertEquals(section, Export.stage(sequenceOf(key to value), section).affectedSections)
        }
        assertTrue(runCatching { Export.stage(sequenceOf(key to "false"), section) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun flatScrollEmitsFractionalStepsImmediately() {
        val scroll = TrackpadScroll(32f, wholeSteps = false)
        scroll.start(100f, 100f)
        assertEquals(TrackpadScroll.Wheel(-0.25f, 0.125f), scroll.move(108f, 104f))
        assertEquals(TrackpadScroll.Wheel(0.125f, -0.0625f), scroll.move(104f, 102f))
        assertNull(scroll.move(104f, 102f))
    }

    @Test
    fun flatScrollRespondsToHalfPixelCentroidMovement() {
        val scroll = TrackpadScroll(32f, wholeSteps = false)
        scroll.start(100f, 100f)
        assertNull(scroll.move(100f, 100f))
        assertEquals(TrackpadScroll.Wheel(-0.015625f, 0.015625f), scroll.move(100.5f, 100.5f))
        assertEquals(TrackpadScroll.Wheel(0.015625f, -0.015625f), scroll.move(100f, 100f))
    }

    @Test
    fun scrollRemainderDoesNotCarryAcrossGestures() {
        val scroll = TrackpadScroll(32f, wholeSteps = true)
        scroll.start(0f, 0f)
        assertNull(scroll.move(0f, 24f))
        scroll.cancel()
        assertNull(scroll.move(0f, 64f))
        scroll.start(0f, 64f)
        assertNull(scroll.move(0f, 88f))
        assertEquals(TrackpadScroll.Wheel(0f, 1f), scroll.move(0f, 96f))
    }

    @Test
    fun wheelCommandsClampOversizedDeltas() {
        for (wholeSteps in listOf(false, true)) {
            val scroll = TrackpadScroll(32f, wholeSteps)
            scroll.start(0f, 0f)
            assertEquals(TrackpadScroll.Wheel(32f, -32f), scroll.move(-4096f, -4096f))
            assertNull(scroll.move(-4096f, -4096f))
        }
    }

    @Test
    fun seededMotionStaysWithinTheNativeCommandRange() {
        val random = Random(31)
        val gesture = TrackpadGesture(0f)
        repeat(1_000) {
            val dx = random.nextInt(-10_000, 10_000)
            val dy = random.nextInt(-10_000, 10_000)
            gesture.down(0f, 0f, 0L)
            val move = gesture.move(dx.toFloat(), dy.toFloat())
            if (dx == 0 && dy == 0) {
                assertNull(move)
            } else {
                assertNotNull(move)
                assertEquals(TrackpadGesture.Move(dx.coerceIn(-2048, 2048), dy.coerceIn(-2048, 2048)), move)
            }
        }
    }
}
