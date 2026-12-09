package dev.popcat19.thorutil.trackpad

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AbsoluteAimMapTest {
    @Test
    fun centeredAreaMapsCornersAndCenterWithoutStretching() {
        val map = AbsoluteAimMap(1240, 960, 1920, 1080)
        assertEquals(0f, map.left, 0.01f)
        assertEquals(131.25f, map.top, 0.01f)
        assertEquals(AbsoluteAimMap.Point(0, 0), map.point(map.left, map.top))
        assertEquals(AbsoluteAimMap.Point(1919, 1079), map.point(map.right, map.bottom))
        assertEquals(AbsoluteAimMap.Point(960, 540), map.point(620f, 480f))
        assertEquals(16f / 9f, (map.right - map.left) / (map.bottom - map.top), 0.001f)
    }

    @Test
    fun excessTouchTravelClampsToNearestDisplayEdge() {
        val map = AbsoluteAimMap(1200, 600, 1080, 1920)
        assertTrue(map.left > 0f)
        assertEquals(AbsoluteAimMap.Point(0, 960), map.point(0f, 300f))
        assertEquals(AbsoluteAimMap.Point(1079, 960), map.point(1199f, 300f))
        val random = Random(87)
        repeat(1_000) {
            val point = map.point(random.nextInt(-2000, 2500).toFloat(), random.nextInt(-2000, 2500).toFloat())
            assertTrue(point.x in 0..1079 && point.y in 0..1919)
        }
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
