package dev.popcat19.thorutil.trackpad

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackpadGestureTest {
    @Test
    fun quickTapAllowsJitterWithoutMoving() {
        val gesture = TrackpadGesture(8f)
        gesture.down(100f, 100f, 10L)
        assertNull(gesture.move(102f, 99f))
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
