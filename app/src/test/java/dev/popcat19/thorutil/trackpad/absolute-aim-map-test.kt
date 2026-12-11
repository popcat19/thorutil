package dev.popcat19.thorutil.trackpad

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AbsoluteAimMapTest {
    @Test
    fun playfieldDefaultsToLargestCenteredSquareAndCanMoveToAnEdge() {
        val default = AbsoluteAimMap.Placement(100, 100)
        assertEquals(AbsoluteAimMap.Region(420, 0, 1080, 1080), default.square(1920, 1080))
        assertEquals(AbsoluteAimMap.Region(0, 420, 1080, 1080), default.square(1080, 1920))
        val corner = default.copy(width = 50, x = 100, y = 0).square(1920, 1080)
        assertEquals(AbsoluteAimMap.Region(1380, 0, 540, 540), corner)
        assertEquals(AbsoluteAimMap.Point(1650, 270), corner.point(0.5f, 0.5f))
    }

    @Test
    fun touchStripMapsAcrossTheConfiguredRectangle() {
        val target = AbsoluteAimMap.Placement(25, 50, 100, 50).rectangle(1920, 1080)
        assertEquals(AbsoluteAimMap.Region(1440, 270, 480, 540), target)
        assertEquals(AbsoluteAimMap.Point(1440, 270), target.point(0f, 0f))
        assertEquals(AbsoluteAimMap.Point(1919, 809), target.point(1f, 1f))
        val random = Random(87)
        repeat(1_000) {
            val point = target.point(random.nextFloat() * 4 - 2, random.nextFloat() * 4 - 2)
            assertTrue(point.x in 1440..1919 && point.y in 270..809)
        }
    }

    @Test
    fun aimSquareFitsTheWidthAndAlwaysLeavesRoomForTheTapStrip() {
        assertEquals(810, AbsoluteAimMap.aimSide(1240, 1080, 75))
        assertEquals(700, AbsoluteAimMap.aimSide(700, 1080, 75))
        assertEquals(864, AbsoluteAimMap.aimSide(1240, 1080, 100))
    }

    @Test
    fun tapAndShoulderCanHoldTheSameKeyIndependently() {
        val events = mutableListOf<Pair<Boolean, Boolean>>()
        val holds = AimKeyHolds { right, pressed -> events.add(right to pressed) }
        holds.update(false, AimKeyHolds.TAP, true)
        holds.update(true, AimKeyHolds.TAP, true)
        holds.update(false, AimKeyHolds.SHOULDER, true)
        holds.update(false, AimKeyHolds.TAP, false)
        holds.update(true, AimKeyHolds.TAP, false)
        holds.update(false, AimKeyHolds.SHOULDER, false)
        assertEquals(listOf(false to true, true to true, true to false, false to false), events)
    }

    @Test
    fun secondaryFingersDoNotTakeOverWhenTheAimFingerLifts() {
        val contact = AbsoluteAimContact()
        contact.start(8)
        contact.lift(11)
        assertTrue(contact.owns(8))
        contact.lift(8)
        assertFalse(contact.owns(11))
        contact.start(11)
        assertTrue(contact.owns(11))
        contact.cancel()
        assertFalse(contact.owns(11))
    }
}
