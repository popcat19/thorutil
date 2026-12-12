package dev.popcat19.thorutil.trackpad

import dev.popcat19.thorutil.Export
import dev.popcat19.thorutil.Prefs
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
    fun splitLayoutPreservesTheTopCenteredDefault() {
        val layout = AbsoluteAimMap.bottomLayout(1240, 1080, AimGeometry().bottomSquare, buttonsOnly = false)
        assertEquals(AbsoluteAimMap.Region(215, 0, 810, 810), layout.aim)
        assertEquals(AbsoluteAimMap.Region(0, 810, 1240, 270), layout.taps)
    }

    @Test
    fun movingTheSquareKeepsTheTapStripBelowIt() {
        val random = Random(41)
        repeat(1_000) {
            val width = random.nextInt(2, 2000)
            val height = random.nextInt(2, 2000)
            val placement = AbsoluteAimMap.Placement(random.nextInt(5, 81), 100, random.nextInt(101), random.nextInt(101))
            val (aim, taps) = AbsoluteAimMap.bottomLayout(width, height, placement, buttonsOnly = false)
            checkNotNull(taps)
            assertTrue(aim.left >= 0 && aim.left + aim.width <= width)
            assertTrue(aim.top >= 0 && aim.width > 0 && aim.width == aim.height)
            assertEquals(aim.top + aim.height, taps.top)
            assertTrue(taps.height > 0)
            assertEquals(height, taps.top + taps.height)
        }
    }

    @Test
    fun buttonsOnlyDefaultsToFullScreenAndCanUseASmallerRectangle() {
        val defaults = AimGeometry()
        val full = AbsoluteAimMap.bottomLayout(1240, 1080, defaults.bottomButtons, buttonsOnly = true)
        assertEquals(AbsoluteAimMap.BottomLayout(AbsoluteAimMap.Region(0, 0, 1240, 1080)), full)
        val smaller = defaults.bottomButtons.copy(width = 50, height = 25, x = 100, y = 0)
        val layout = AbsoluteAimMap.bottomLayout(1240, 1080, smaller, buttonsOnly = true)
        assertEquals(AbsoluteAimMap.BottomLayout(AbsoluteAimMap.Region(620, 0, 620, 270)), layout)
        val playfield = defaults.playfield.square(1920, 1080)
        assertEquals(AbsoluteAimMap.Point(420, 0), playfield.point(0f, 0f))
        assertEquals(AbsoluteAimMap.Point(1499, 1079), playfield.point(1f, 1f))
    }

    @Test
    fun undoGroupsContinuousEditsAndKeepsDiscreteChangesSeparate() {
        val undo = AimGeometryUndo()
        assertTrue(undo.recordChange())
        undo.editingChanged("width", true)
        assertTrue(undo.recordChange())
        assertFalse(undo.recordChange())
        undo.checkpoint()
        assertTrue(undo.recordChange())
        assertFalse(undo.recordChange())
        undo.editingChanged("width", false)
        assertTrue(undo.recordChange())
        assertTrue(undo.recordChange())
    }

    @Test
    fun geometrySnapshotPreservesBothBottomModesAndBothTopRegions() {
        val original = AimGeometry(
            bottomSquare = AbsoluteAimMap.Placement(25, 25, 90, 30),
            bottomButtons = AbsoluteAimMap.Placement(40, 50, 10, 20),
            playfield = AbsoluteAimMap.Placement(80, 80, 0, 0),
            tapTarget = AbsoluteAimMap.Placement(10, 20, 40, 50),
            rotation = AimRotation.CLOCKWISE,
        )
        assertEquals(original, AimGeometry.decode(original.encode()))
        assertEquals(null, AimGeometry.decode(original.encode() + ";"))
        assertEquals(null, AimGeometry.placement("10,20,30,40,broken"))
        assertEquals(original.copy(rotation = AimRotation.ZERO), AimGeometry.decode(original.encode().substringBeforeLast(';')))
    }

    @Test
    fun clockwiseMappingAndPreviewInverseAgreeForEveryRotation() {
        val expectedCorners = listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f)
        for ((index, rotation) in AimRotation.entries.withIndex()) {
            val corner = rotation.map(0f, 0f)
            assertEquals(expectedCorners[index], corner.x to corner.y)
            val target = rotation.map(0.25f, 0.625f)
            assertEquals(AbsoluteAimMap.Fraction(0.25f, 0.625f), rotation.inverse.map(target.x, target.y))
        }
    }

    @Test
    fun trackpadConfigValidatesGeometryAndIndependentTriggerMapping() {
        val section = setOf(Export.Section.TRACKPAD)
        val geometry = AimGeometry(rotation = AimRotation.HALF).encode()
        val settings = sequenceOf(Prefs.TRACKPAD_AIM_GEOMETRY to geometry, Prefs.TRACKPAD_AIM_TRIGGERS to AimKeys.MOUSE.name)
        assertEquals(section, Export.stage(settings, section).affectedSections)
        assertTrue(runCatching {
            Export.stage(sequenceOf(Prefs.TRACKPAD_AIM_GEOMETRY to geometry.substringBeforeLast(';').plus(";45")), section)
        }.isFailure)
        assertTrue(runCatching {
            Export.stage(sequenceOf(Prefs.TRACKPAD_AIM_TRIGGERS to "invalid"), section)
        }.isFailure)
    }

    @Test
    fun tapAndShoulderCanHoldTheSameKeyIndependently() {
        val events = mutableListOf<Pair<Boolean, Boolean>>()
        val holds = AimKeyHolds { right, pressed -> events.add(right to pressed) }
        holds.update(false, AimKeyHolds.TAP, true)
        holds.update(true, AimKeyHolds.TAP, true)
        holds.update(false, AimKeyHolds.SHOULDER, true)
        holds.update(false, AimKeyHolds.TRIGGER, true)
        holds.update(false, AimKeyHolds.TAP, false)
        holds.update(true, AimKeyHolds.TAP, false)
        holds.update(false, AimKeyHolds.SHOULDER, false)
        assertEquals(listOf(false to true, true to true, true to false), events)
        holds.update(false, AimKeyHolds.TRIGGER, false)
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
