package dev.popcat19.thorutil.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVolumeCodecTest {
    @Test
    fun percentToGainFollowsQuadraticPerceptualCurveAndClamps() {
        assertEquals(0f, AppVolumeCodec.percentToGain(-10), 1e-6f)
        assertEquals(0f, AppVolumeCodec.percentToGain(0), 1e-6f)
        assertEquals(0.01f, AppVolumeCodec.percentToGain(10), 1e-5f)
        assertEquals(0.25f, AppVolumeCodec.percentToGain(50), 1e-5f)
        assertEquals(1f, AppVolumeCodec.percentToGain(100), 1e-6f)
        assertEquals(1f, AppVolumeCodec.percentToGain(150), 1e-6f)
    }

    @Test
    fun stepPercentMovesInTenPercentIncrementsAndPreservesMuteMemory() {
        var cur = AppVolumeEntry(100, muted = false)
        cur = AppVolumeCodec.stepPercent(cur, -1)
        assertEquals(90, cur.effectivePercent)
        assertFalse(cur.muted)

        cur = AppVolumeCodec.stepPercent(AppVolumeEntry(10, muted = false), -1)
        assertEquals(0, cur.effectivePercent)
        assertTrue(cur.muted)
        assertEquals(10, cur.percent)

        // Stepping up from mute goes to 10% unmuted.
        cur = AppVolumeCodec.stepPercent(cur, 1)
        assertEquals(10, cur.effectivePercent)
        assertFalse(cur.muted)

        // Stepping above 100 clamps to 100 (default).
        cur = AppVolumeCodec.stepPercent(AppVolumeEntry(95, muted = false), 1)
        assertEquals(100, cur.effectivePercent)
        assertTrue(cur.isDefault)
    }

    @Test
    fun toggleMuteAndSetPercentPreserveNonZeroLevel() {
        val base = AppVolumeEntry(60, muted = false)
        val muted = AppVolumeCodec.toggleMute(base)
        assertTrue(muted.muted)
        assertEquals(0, muted.effectivePercent)
        assertEquals(60, muted.percent)

        val unmuted = AppVolumeCodec.toggleMute(muted)
        assertFalse(unmuted.muted)
        assertEquals(60, unmuted.effectivePercent)

        val zeroed = AppVolumeCodec.setPercent(base, 0)
        assertTrue(zeroed.muted)
        assertEquals(60, zeroed.percent)
        assertEquals(60, AppVolumeCodec.toggleMute(zeroed).effectivePercent)
    }

    @Test
    fun encodeAndDecodeRoundTripDropsDefaultsAndSupportsNumericFallback() {
        val src = mapOf(
            "com.game.loud" to AppVolumeEntry(40, muted = false),
            "com.music.bg" to AppVolumeEntry(70, muted = true),
            "com.default.full" to AppVolumeEntry(100, muted = false),
        )
        val json = AppVolumeCodec.encode(src)
        assertFalse(json.contains("com.default.full"))

        val decoded = AppVolumeCodec.decode(json)
        assertEquals(2, decoded.size)
        assertEquals(AppVolumeEntry(40, muted = false), decoded["com.game.loud"])
        assertEquals(AppVolumeEntry(70, muted = true), decoded["com.music.bg"])

        val numeric = AppVolumeCodec.decode("""{"com.a":50,"com.b":0,"com.c":100}""")
        assertEquals(2, numeric.size)
        assertEquals(AppVolumeEntry(50, muted = false), numeric["com.a"])
        assertEquals(AppVolumeEntry(100, muted = true), numeric["com.b"])
        assertNull(numeric["com.c"])

        assertTrue(AppVolumeCodec.decode("").isEmpty())
        assertTrue(AppVolumeCodec.decode("not json").isEmpty())
    }

    @Test
    fun formatBadgeCoversMutedPlayingAndIdleStates() {
        assertNull(AppVolumeCodec.formatBadge(null, playing = false))
        assertNull(AppVolumeCodec.formatBadge(AppVolumeEntry(100, false), playing = false))
        assertEquals("♪", AppVolumeCodec.formatBadge(null, playing = true))
        assertEquals("♪ 60%", AppVolumeCodec.formatBadge(AppVolumeEntry(60, false), playing = true))
        assertEquals("60%", AppVolumeCodec.formatBadge(AppVolumeEntry(60, false), playing = false))
        assertEquals("MUTE", AppVolumeCodec.formatBadge(AppVolumeEntry(60, true), playing = true))
        assertEquals("MUTE", AppVolumeCodec.formatBadge(AppVolumeEntry(60, true), playing = false))
    }

    @Test
    fun snapPercentSnapsAndClamps() {
        assertEquals(0, AppVolumeCodec.snapPercent(-3f, 5))
        assertEquals(5, AppVolumeCodec.snapPercent(7f, 5))
        assertEquals(10, AppVolumeCodec.snapPercent(8f, 5))
        assertEquals(100, AppVolumeCodec.snapPercent(104f, 5))
    }
}
