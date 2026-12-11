package dev.popcat19.thorutil.ram_mode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RamPolicyTest {
    private val boot = "f40d75bc-b54f-4d8f-8d7e-86570e50f48a"

    @Test fun parkedAndOnlineMovableBlocksAreDistinctCandidates() {
        val parked = ramBlock("offline", "Movable Normal", "0")
        val movable = ramBlock("online", "Movable", "1")
        assertEquals(RamZone.OFFLINE, parked.zone)
        assertEquals(RamZone.MOVABLE, movable.zone)
        assertTrue(mayMoveToNormal(parked))
        assertTrue(mayMoveToNormal(movable))
        assertFalse(mayMoveToNormal(ramBlock("online", "Normal", "1")))
        assertFalse(mayMoveToNormal(ramBlock("online", "Movable", "0")))
        assertFalse(mayMoveToNormal(ramBlock("going-offline", "Movable", "1")))
        assertFalse(mayMoveToNormal(ramBlock("offline", "Movable", "1")))
    }

    @Test fun journalLimitsRestorationToKnownBootAndEligibleBlocks() {
        val blocks = mapOf(383 to RamZone.OFFLINE, 360 to RamZone.MOVABLE)
        val journal = RamJournal(boot, "com.example.Game_2", blocks)
        assertEquals(journal, RamJournal.decode(journal.encode()))
        assertEquals(RamJournal(boot, DROIDDECK, blocks), RamJournal.decode("$boot\n360=MOVABLE\n383=OFFLINE"))
        assertNull(RamJournal.decode("$boot\napp=com.example;id\n360=MOVABLE"))
        assertNull(RamJournal.decode("$boot\napp=\n360=MOVABLE"))
        assertNull(RamJournal.decode("$boot\n359=MOVABLE"))
        assertNull(RamJournal.decode("$boot\n384=OFFLINE"))
        assertNull(RamJournal.decode("$boot\n360=NORMAL"))
        assertNull(RamJournal.decode("$boot\n360=MOVABLE\n360=OFFLINE"))
        assertNull(RamJournal.decode("not-a-boot\n360=OFFLINE"))
    }

    @Test fun restorationHonorsBaselineAndFirmwareParking() {
        assertTrue(alreadyRestored(RamZone.OFFLINE, RamZone.OFFLINE))
        assertTrue(alreadyRestored(RamZone.OFFLINE, RamZone.MOVABLE))
        assertTrue(alreadyRestored(RamZone.MOVABLE, RamZone.MOVABLE))
        assertFalse(alreadyRestored(RamZone.MOVABLE, RamZone.OFFLINE))
        assertFalse(alreadyRestored(RamZone.MOVABLE, RamZone.NORMAL))
        assertFalse(alreadyRestored(RamZone.MOVABLE, null))
    }
}
