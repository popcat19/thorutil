package dev.popcat19.thorutil.audio.dsp

import android.media.AudioDeviceInfo
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class DspTest {
    @Test fun bellHasExpectedCenterGainAtBothRates() {
        val payload = DspPreset.apo("Preamp: 0 db\nFilter 1: ON PK Fc 947.1851 Hz Gain -8 dB Q 1.5047603")
        for ((index, rate) in listOf(44100, 48000).withIndex()) {
            val (b0, b1, b2, a1, a2) = payload.lines()[index].substringAfter(':').split(',').map(String::toDouble)
            val w = 2 * PI * 947.1851 / rate
            val num = hypot(b0 + b1 * cos(w) + b2 * cos(2*w), b1 * sin(w) + b2 * sin(2*w))
            val den = hypot(1 - a1 * cos(w) - a2 * cos(2*w), a1 * sin(w) + a2 * sin(2*w))
            assertEquals(-8.0, 20 * kotlin.math.log10(num / den), 1e-6)
        }
    }

    @Test fun acceptsRoundedThreeBandBoost() {
        val text = "Preamp: 0 db\n" + listOf(30, 60, 120).mapIndexed { i, hz ->
            "Filter ${i + 1}: ON PK Fc $hz Hz Gain 2.0000002 dB Q 1.5047603"
        }.joinToString("\n")
        assertEquals(15, DspPreset.apo(text).lines().first().substringAfter(':').split(',').size)
    }

    @Test fun rejectsUnsupportedOrOutOfRangeData() {
        for (line in listOf("Filter 1: ON LS Fc 100 Hz Gain 2 dB Q 1", "Filter 1: ON PK Fc NaN Hz Gain 2 dB Q 1", "Filter 1: ON PK Fc 100 Hz Gain 12 dB Q 1", "Include: other.txt")) {
            assertTrue(runCatching { DspPreset.apo("Preamp: 0 dB\n$line") }.isFailure)
        }
        assertTrue(runCatching { DspPreset.graphic("GraphicEQ: 100 1; 80 -2") }.isFailure)
        assertTrue(runCatching { DspPreset.graphic("GraphicEQ: 100 15; 900 -2") }.isFailure)
        assertEquals("GraphicEQ: 100.0 -4.0; 200.0 0.5;", DspPreset.graphic("GraphicEQ: 100 -4; 200 0.5;"))
    }

    @Test fun routeFailsClosedWithAmbiguousOrUnavailableOutput() {
        val s = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        val b = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        assertEquals(DspRoute.SPEAKER, routePolicy(listOf(s), listOf(s), true))
        assertEquals(DspRoute.EXTERNAL, routePolicy(listOf(b), listOf(s,b), true))
        assertEquals(DspRoute.UNKNOWN, routePolicy(listOf(s), listOf(s,b), true))
        assertEquals(DspRoute.UNKNOWN, routePolicy(listOf(s,b), listOf(s,b), true))
        assertEquals(DspRoute.UNKNOWN, routePolicy(listOf(s), listOf(s), false))
        assertEquals(DspRoute.UNKNOWN, routePolicy(emptyList(), listOf(s), true))
    }

    @Test fun transitionsRestoreMuteOnSuccessAndFailure() {
        for (original in listOf(false, true)) for (fails in listOf(false, true)) {
            var muted = original
            val calls = mutableListOf<Boolean>()
            val transition = DspTransition({ muted }, { 8 }, { muted = it; calls += it }, {})
            val result = runCatching { transition.run { assertTrue(muted); if (fails) error("failed") } }
            assertEquals(fails, result.isFailure)
            assertEquals(original, muted)
            assertEquals(if (original) emptyList<Boolean>() else listOf(true, false), calls)
        }
    }

    @Test fun restoresIndexOverwrittenByFirmwareOnlyOnSameRoute() {
        for (switchRoute in listOf(false, true)) {
            var muted = false
            var index = 13
            var route = listOf(2)
            val restored = mutableListOf<Int>()
            val transition = DspTransition(
                { muted }, { index }, { mute -> muted = mute; if (mute) index = 0 }, {},
                { route }, { index = it; restored += it },
            )
            transition.run { if (switchRoute) route = listOf(8) }
            assertFalse(muted)
            assertEquals(if (switchRoute) emptyList<Int>() else listOf(13), restored)
        }
    }

    @Test fun refusesEffectChangeWhenMuteFails() {
        var changed = false
        val transition = DspTransition({ false }, { 8 }, {}, {})
        assertTrue(runCatching { transition.run { changed = true } }.isFailure)
        assertFalse(changed)
    }

    @Test fun stereoDefaultsToSpeakerLayerUnlessExplicitlySet() {
        assertFalse(speakerWideDefault(null, false))
        assertTrue(speakerWideDefault(null, true))
        assertFalse(speakerWideDefault(false, true))
        assertTrue(speakerWideDefault(true, false))
    }

    @Test fun volumeTaperDoesNotRequireEffectSwitch() {
        val low = DspTuning(true, true, 7, 3, true, bassRequested = true)
        val high = low.copy(bass = 0)
        assertTrue(high.isBassOnlyChange(low))
        assertTrue(low.isBassOnlyChange(high))
        assertTrue(high.enabled)
        assertFalse(high.copy(wide = false).isBassOnlyChange(low))
        assertFalse(high.copy(bassRequested = false).isBassOnlyChange(low))
        assertFalse(high.copy(makeup = 8).isBassOnlyChange(low))
        assertTrue(DspTuning(false, false, 0, 0, false, bassRequested = true).enabled)
    }

    @Test fun bassTapersAndGainStaysBounded() {
        assertEquals(3, taperedBass(3, 5, 15))
        assertEquals(6, taperedBass(6, 5, 15))
        assertEquals(6, taperedBass(99, 5, 15))
        assertEquals(0, taperedBass(6, 15, 15))
        assertEquals(0, taperedBass(3, 0, 0))
        for (max in listOf(15, 25)) {
            val gains = (0..max).map { taperedBass(6, it, max) }
            assertTrue(gains.zipWithNext().all { (a,b) -> a >= b })
        }
        assertEquals(-7, DspTuning(true, true, 0, 0, false).postgain)
        assertEquals(0, DspTuning(true, false, 13, 0, false).postgain)
        assertEquals(6, DspTuning(true, true, 13, 0, false).postgain)
        assertEquals(-6, DspTuning(true, true, 7, 3, true).postgain)
    }

    @Test fun conflictingClientsAreIdentified() {
        val dump = """
            Effect ID 35:
                - name: JamesDSP v4.01
                2 Clients:
                    Pid Priority Ctrl Locked client server
                    1234 0 yes yes 0 0
                    5678${'\t'}0 no yes 0 0
                Status Engine:
                    000 other
            Effect ID 36:
                - name: Equalizer
                1 Clients:
                    Pid Priority Ctrl Locked client server
                    9012 0 yes yes 0 0
        """.trimIndent()
        assertEquals(listOf(1234, 5678), jamesDspClientPids(dump))
    }

    @Test fun stopActionIsScopedToJamesDsp() {
        assertTrue(DspController.canStopJamesDsp("DSP stopped: JamesDSP controller (james.dsp) is running; stop it first"))
        assertFalse(DspController.canStopJamesDsp("DSP stopped: backend not installed"))
        assertTrue(DspController.stopJamesDsp { command ->
            assertEquals("am force-stop --user current james.dsp && ! pidof james.dsp >/dev/null", command)
            dev.popcat19.thorutil.Priv.Result(0, "")
        })
        assertFalse(DspController.stopJamesDsp { dev.popcat19.thorutil.Priv.Result(1, "") })
    }

    @Test fun ownershipRequiresExactlyOneControllingClient() {
        val dump = """
            Effect ID 35:
                - name: JamesDSP v4.01
                1 Clients:
                    Pid Priority Ctrl Locked client server
                    1234 0 yes yes 0 0
        """.trimIndent()
        assertTrue(ownsEffect(dump, 35, 1234))
        assertFalse(ownsEffect(dump, 36, 1234))
        assertFalse(ownsEffect(dump, 35, 1235))
        assertFalse(ownsEffect(dump.replace("1 Clients:", "2 Clients:"), 35, 1234))
        assertFalse(ownsEffect(dump.replace("0 yes yes", "0 no yes"), 35, 1234))
    }
}
