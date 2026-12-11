package dev.popcat19.thorutil.trackpad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackpadTapTest {
    @Test
    fun twoFingersRightClickOnceAfterBothLift() {
        val tap = startTap()
        tap.move(14, 102f, 103f)
        tap.lift()
        tap.move(9, 4f, 1f)
        assertEquals(TrackpadButton.SECONDARY, tap.finish(200))
        assertNull(tap.finish(201))
    }

    @Test
    fun threeFingersMiddleClickRegardlessOfLiftOrder() {
        val tap = startTap()
        tap.add(23, 160f, 40f)
        tap.move(9, 2f, 1f)
        tap.lift()
        tap.move(23, 164f, 40f)
        tap.lift()
        assertEquals(TrackpadButton.TERTIARY, tap.finish(200))
    }

    @Test
    fun movementCancelsEvenIfFingersReturnToTheirStarts() {
        val tap = startTap()
        tap.move(14, 111f, 100f)
        tap.move(14, 100f, 100f)
        assertNull(tap.finish(200))
    }

    @Test
    fun fourFingersExitAndFiveCancel() {
        val four = startTap().apply { add(3, 90f, 40f); add(4, 120f, 40f) }
        assertEquals(TrackpadButton.EXIT, four.finish(200))
        assertNull(four.finish(201))

        val five = startTap()
        for (id in 3..5) five.add(id, id * 30f, 40f)
        assertNull(five.finish(200))
    }

    @Test
    fun longTapsReplacedFingersAndCancellationDoNotClick() {
        assertNull(startTap().finish(400))
        val replaced = startTap()
        replaced.lift()
        replaced.add(23, 160f, 40f)
        assertNull(replaced.finish(200))
        val cancelled = startTap()
        cancelled.cancel()
        assertNull(cancelled.finish(200))
    }

    private fun startTap() = TrackpadTap(8f).apply {
        start(9, 0f, 0f, 100)
        add(14, 100f, 100f)
    }
}
