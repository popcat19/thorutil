// Purpose: Verify daily strength, import bounds and portable round trips.
package dev.popcat19.thorutil.amoled

import org.junit.Assert.*
import org.junit.Test

class GammaProfileTest {
    private val profile = GammaProfile("Evening", Curve(), Fade())

    @Test fun linearFade() {
        assertEquals(100, profile.fade.strength(2f))
        assertEquals(50, profile.fade.strength(6f))
        assertEquals(0, profile.fade.strength(10f))
        assertNull(profile.at(0))
        assertNull(profile.at(255))
        assertEquals(100, profile.at(1)?.strength)
        assertEquals(51, profile.at(16)?.strength)
        assertEquals(51.toByte(), profile.at(16)?.packet()?.last())
    }

    @Test fun monotonicAcrossBrightness() {
        for (full in 0..99 step 3) for (off in full + 1..100 step 5) {
            val candidate = profile.copy(fade = Fade(full, off))
            var previous = 100
            for (level in 1..255) {
                val strength = candidate.at(level)?.strength ?: 0
                assertTrue(strength in 0..previous)
                previous = strength
            }
            assertEquals(0, previous)
        }
    }

    @Test fun exportRoundTrip() {
        val candidate = GammaProfile("Night \"A\" ✓", Curve(false, 24, 2, 4, 160), Fade(0, 100))
        assertEquals(candidate, GammaProfile.parse(candidate.json()))
        assertEquals("Evening (3)", profile.unique(setOf("Evening", "Evening (2)")).name)
    }

    @Test fun rejectInvalidProfile() {
        val json = profile.json()
        for (invalid in listOf(json + "{}", json.replace("v1", "v2"), json.replace("\"green\": 6", "\"green\": 25"),
            json.replace("96", "95"), json.replace("\"red\"", "\"blue\""), json.replace("Evening", " "),
            json.replace("\"offPercent\": 10", "\"offPercent\": 1"), json.replace("96", "96.5"),
            json.replace("{", "{\"enabled\":true,"), " ".repeat(4097) + json)) {
            assertTrue(runCatching { GammaProfile.parse(invalid) }.isFailure)
        }
    }
}
