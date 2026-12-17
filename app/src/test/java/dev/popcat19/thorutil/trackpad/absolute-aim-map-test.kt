package dev.popcat19.thorutil.trackpad

import dev.popcat19.thorutil.Export
import dev.popcat19.thorutil.Prefs
import kotlin.math.abs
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
    fun tapBackgroundMapsAcrossTheConfiguredRectangle() {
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
    fun defaultAimKeepsTheTopCenteredSquareWithTapsAlongsideAndBelow() {
        val area = AbsoluteAimMap.bottomArea(1240, 1080, AimGeometry().bottomSquare, false, AimRotation())
        assertEquals(AbsoluteAimMap.Region(215, 0, 810, 810), area.region)
        assertTrue(area.contains(area.local(620f, 405f)))
        assertFalse(area.contains(area.local(100f, 405f)))
        assertFalse(area.contains(area.local(620f, 950f)))
    }

    @Test
    fun aimAreaAspectFollowsTheTopPlayfieldCropRatio() {
        val placement = AbsoluteAimMap.Placement(50, 50)
        val landscape = AbsoluteAimMap.bottomArea(1240, 1080, placement, false, AimRotation(), 16f / 9f)
        assertEquals(540, landscape.region.width)
        assertEquals(304, landscape.region.height)
        val portrait = AbsoluteAimMap.bottomArea(1240, 1080, placement, false, AimRotation(), 9f / 16f)
        assertEquals(540, portrait.region.width)
        assertEquals(960, portrait.region.height)
        val geometry = AimGeometry(playfield = AbsoluteAimMap.Placement(50, 40))
        val (primary, second) = geometry.bottomAreas(1240, 1080, AimTapMode.KEYBOARD, true, false, 5f / 4f)
        assertEquals(primary.region.width.toFloat() / primary.region.height, 1.25f, 0.01f)
        assertEquals(second.region.width.toFloat() / second.region.height, 1.25f, 0.01f)
    }

    @Test
    fun rotationFitsBothForegroundShapesOnTheDisplay() {
        val random = Random(41)
        repeat(1_000) {
            val width = random.nextInt(2, 2000)
            val height = random.nextInt(2, 2000)
            val placement = AbsoluteAimMap.Placement(random.nextInt(5, 101), random.nextInt(5, 101), random.nextInt(101), random.nextInt(101))
            val rotation = AimRotation(random.nextInt(360))
            val aim = AbsoluteAimMap.bottomArea(width, height, placement, random.nextBoolean(), rotation).region
            val halfWidth = (aim.width * abs(rotation.cosine) + aim.height * abs(rotation.sine)) / 2f
            val halfHeight = (aim.width * abs(rotation.sine) + aim.height * abs(rotation.cosine)) / 2f
            val centerX = aim.left + aim.width / 2f
            val centerY = aim.top + aim.height / 2f
            assertTrue(centerX - halfWidth >= -1f && centerX + halfWidth <= width + 1f)
            assertTrue(centerY - halfHeight >= -1f && centerY + halfHeight <= height + 1f)
        }
    }

    @Test
    fun buttonsOnlyDefaultsToCenteredAimWithTrackpadMarginAndCanResize() {
        val defaults = AimGeometry()
        val centered = AbsoluteAimMap.bottomArea(1240, 1080, defaults.bottomButtons, true, AimRotation())
        assertEquals(AbsoluteAimMap.Region(155, 135, 930, 810), centered.region)
        val smaller = defaults.bottomButtons.copy(width = 50, height = 25, x = 100, y = 0)
        val area = AbsoluteAimMap.bottomArea(1240, 1080, smaller, true, AimRotation())
        assertEquals(AbsoluteAimMap.Region(620, 0, 620, 270), area.region)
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
            rotation = AimRotation(137),
            secondSquare = AbsoluteAimMap.Placement(54, 54, 30, 50),
            secondButtons = AbsoluteAimMap.Placement(60, 80, 10, 20),
            secondRotation = AimRotation(19),
            invertSecondRotation = true,
        )
        assertEquals(original, AimGeometry.decode(original.encode()))
        assertEquals(null, AimGeometry.decode(original.encode() + ";"))
        assertEquals(null, AimGeometry.placement("10,20,30,40,broken"))
        val legacyRegions = original.encode().split(';').take(4).joinToString(";")
        val legacy = checkNotNull(AimGeometry.decode(legacyRegions))
        assertEquals(AimRotation(), legacy.rotation)
        assertEquals(legacy.bottomSquare, legacy.secondSquare)
        assertEquals(legacy.bottomButtons, legacy.secondButtons)
        assertEquals(AimRotation(90), AimGeometry.decode("$legacyRegions;90")?.secondRotation)
    }

    @Test
    fun rotatedForegroundMapsLocalAxesAndLeavesTheBoundingCornersTappable() {
        val region = AbsoluteAimMap.Region(50, 50, 100, 100)
        val area = AbsoluteAimMap.AimArea(region, AimRotation(45))
        assertFalse(area.contains(area.local(51f, 51f)))
        assertTrue(area.contains(area.local(100f, 40f)))
        val right = area.local(100f + 25f * area.rotation.cosine, 100f - 25f * area.rotation.sine)
        assertEquals(0.75f, right.x, 0.00001f)
        assertEquals(0.5f, right.y, 0.00001f)
        val quarterTurn = AbsoluteAimMap.AimArea(region, AimRotation(90))
        assertEquals(AbsoluteAimMap.Fraction(0.75f, 0.5f), quarterTurn.local(100f, 75f))
    }

    @Test
    fun gyroOffsetFollowsTouchPersistsAfterReleaseAndResetsOnAnchor() {
        val aim = AimPosition()
        aim.anchor(AbsoluteAimMap.Fraction(0.25f, 0.5f))
        assertEquals(AbsoluteAimMap.Fraction(0.5f, 0.5f), aim.nudge(0.25f, 0f))
        assertEquals(AbsoluteAimMap.Fraction(0.75f, 0.25f), aim.follow(AbsoluteAimMap.Fraction(0.5f, 0.25f)))
        assertEquals(AbsoluteAimMap.Fraction(1f, 0f), aim.nudge(0.5f, -0.5f))
        assertEquals(AbsoluteAimMap.Fraction(0.75f, 0.25f), aim.nudge(-0.25f, 0.25f))
        assertEquals(AbsoluteAimMap.Fraction(0.25f, 0.5f), aim.anchor(AbsoluteAimMap.Fraction(0.25f, 0.5f)))
    }

    @Test
    fun tapSlotsStayAssignedUntilTheirOwnFingerLiftsOrTheGestureCancels() {
        val events = mutableListOf<Pair<Int, Boolean>>()
        val taps = AimTapContacts { slot, pressed, _, _ -> events.add(slot to pressed) }
        taps.press(4, 0f, 0f)
        taps.press(8, 0.5f, 0f)
        taps.press(9, 1f, 0f)
        taps.lift(9)
        taps.lift(4)
        taps.press(6, 0f, 0.5f)
        taps.cancel()
        assertEquals(listOf(0 to true, 1 to true, 0 to false, 0 to true, 0 to false, 1 to false), events)
    }

    @Test
    fun tapContactCannotBecomeAimAfterCrossingAnAimArea() {
        val contact = AbsoluteAimContact()
        contact.markTap(12)
        assertFalse(contact.canEnter(12, -1))
        assertFalse(contact.canEnter(12, 0))
        contact.lift(12)
        assertFalse(contact.canEnter(12, 0))
        assertTrue(contact.start(12, 0))
    }

    @Test
    fun keyboardTapSlotsAlternateZAndXAcrossSuccessivePresses() {
        val events = mutableListOf<Pair<Boolean, Boolean>>()
        val holds = AimKeyHolds { right, pressed -> events.add(right to pressed) }
        val alternator = AimTapKeyAlternator(holds)
        alternator.update(0, true)
        alternator.update(1, true)
        alternator.update(1, false)
        alternator.update(0, false)
        alternator.update(1, true)
        alternator.update(1, false)
        assertEquals(
            listOf(false to true, true to true, true to false, false to false, false to true, false to false),
            events,
        )
    }

    @Test
    fun fingerAndShoulderKeepTheSharedTapHeldUntilBothRelease() {
        val events = mutableListOf<Pair<Int, Boolean>>()
        val taps = AimTapContacts { slot, pressed, _, _ -> events.add(slot to pressed) }
        taps.button(0, true, 0.25f)
        taps.press(4, 0f, 0f)
        taps.button(0, false, 0.25f)
        assertEquals(listOf(0 to true), events)
        taps.lift(4)
        taps.press(6, 0f, 0f)
        taps.button(0, true, 0.25f)
        taps.cancel()
        taps.button(0, false, 0.25f)
        assertEquals(listOf(0 to true, 0 to false, 0 to true, 0 to false), events)
    }

    @Test
    fun leftHandedModeSwapsTapButtonsAndMirrorsLayoutReversibly() {
        val geometry = AimGeometry(
            bottomSquare = AbsoluteAimMap.Placement(60, 60, 25, 0),
            playfield = AbsoluteAimMap.Placement(70, 70, 10, 30),
            rotation = AimRotation(35),
        )
        val mirrored = geometry.forHand(true)
        assertEquals(75, mirrored.bottomSquare.x)
        assertEquals(90, mirrored.playfield.x)
        assertEquals(0, mirrored.tapTarget.x)
        assertEquals(325, mirrored.rotation.degrees)
        assertEquals(geometry, mirrored.forHand(true))
        assertEquals(0, AimButton(false, false).tapSlot(enabled = true, leftHanded = false))
        assertEquals(1, AimButton(true, true).tapSlot(enabled = true, leftHanded = true))
        assertEquals(null, AimButton(false, true).tapSlot(enabled = true, leftHanded = true))
        assertTrue(AimButton(false, false).right(leftHanded = true))
    }

    @Test
    fun dualAreasHaveIndependentPlacementAndRotationAndSwapSidesForLeftHandedMode() {
        val geometry = AimGeometry(
            bottomSquare = AbsoluteAimMap.Placement(50, 50, 10, 0),
            secondSquare = AbsoluteAimMap.Placement(30, 30, 90, 100),
            rotation = AimRotation(34),
            secondRotation = AimRotation(12),
        )
        val (primary, second) = geometry.bottomAreas(1240, 1080, AimTapMode.KEYBOARD, dual = true, leftHanded = false)
        assertTrue(primary.region.left > 620)
        assertTrue(second.region.left + second.region.width < 620)
        assertTrue(primary.region.width > second.region.width)
        assertTrue(primary.region.top < second.region.top)
        assertEquals(AimRotation(12), second.rotation)
        val inverted = geometry.copy(invertSecondRotation = true)
        val (_, invertedSecond) = inverted.bottomAreas(1240, 1080, AimTapMode.KEYBOARD, true, false)
        assertEquals(AimRotation(326), invertedSecond.rotation)
        val (left, right) = inverted.forHand(true).bottomAreas(1240, 1080, AimTapMode.KEYBOARD, true, true)
        assertEquals(1240 - primary.region.left - primary.region.width, left.region.left)
        assertEquals(1240 - invertedSecond.region.left - invertedSecond.region.width, right.region.left)
        assertEquals(AimRotation(326), left.rotation)
        assertEquals(AimRotation(34), right.rotation)
    }

    @Test
    fun dualAimAveragesMovementAndKeepsPositionWhenThumbsJoinOrLeave() {
        fun point(x: Float) = AbsoluteAimMap.Fraction(x, 0.5f)
        val aim = AimPosition()
        val contact = AbsoluteAimContact(capacity = 2)
        val points = mutableMapOf(1 to point(0.25f), 2 to point(0.75f))
        fun center() = checkNotNull(contact.center { id, area ->
            assertEquals(id - 1, area)
            points[id]
        })
        contact.start(1)
        aim.anchor(center())
        assertFalse(contact.start(2, area = 0))
        assertTrue(contact.start(2, area = 1))
        assertFalse(contact.start(3, area = 1))
        aim.rebase(center())
        assertEquals(point(0.25f), aim.follow(center()))
        points[2] = point(1f)
        assertEquals(point(0.375f), aim.follow(center()))
        contact.lift(1)
        aim.rebase(center())
        assertEquals(point(0.375f), aim.follow(center()))
        points[2] = point(0.875f)
        assertEquals(point(0.25f), aim.follow(center()))
    }

    @Test
    fun trackpadConfigValidatesGeometryAndIndependentTriggerMapping() {
        val section = setOf(Export.Section.TRACKPAD)
        val geometry = AimGeometry(rotation = AimRotation(45)).encode()
        val settings = sequenceOf(
            Prefs.TRACKPAD_AIM_GEOMETRY to geometry, Prefs.TRACKPAD_AIM_TRIGGERS to AimKeys.MOUSE.name,
            Prefs.TRACKPAD_AIM_GYRO to true,
            Prefs.TRACKPAD_AIM_LEFT_HANDED to true,
            Prefs.TRACKPAD_AIM_BUTTON_TAPS to true,
            Prefs.TRACKPAD_AIM_DUAL to true,
        )
        assertEquals(section, Export.stage(settings, section).affectedSections)
        assertTrue(runCatching {
            Export.stage(sequenceOf(Prefs.TRACKPAD_AIM_GEOMETRY to geometry.substringBeforeLast(';').plus(";360")), section)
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
    fun outsideFingerCanSlideInWhenAimIsFree() {
        val contact = AbsoluteAimContact()
        assertFalse(contact.canEnter(8, area = -1))
        assertTrue(contact.canEnter(8, area = 0))
        contact.start(8)
        assertFalse(contact.canEnter(11, area = -1))
        assertFalse(contact.canEnter(11, area = 0))
        contact.lift(8)
        assertFalse(contact.canEnter(12, area = 0))
        assertTrue(contact.canEnter(11, area = 0))
        assertFalse(contact.canEnter(13, area = -1))
        contact.lift(13)
        assertFalse(contact.canEnter(13, area = 0))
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
