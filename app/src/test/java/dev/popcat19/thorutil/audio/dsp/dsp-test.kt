package dev.popcat19.thorutil.audio.dsp

import android.media.AudioDeviceInfo
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Purpose: Verify EQ parsing, route policy, bounded gains and effect ownership.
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
        assertEquals(DspRoute.BLUETOOTH, routePolicy(listOf(b), listOf(s,b), true))
        assertEquals(DspRoute.UNKNOWN, routePolicy(listOf(s), listOf(s,b), true))
        assertEquals(DspRoute.UNKNOWN, routePolicy(listOf(s,b), listOf(s,b), true))
        assertEquals(DspRoute.UNKNOWN, routePolicy(listOf(s), listOf(s), false))
        assertEquals(DspRoute.UNKNOWN, routePolicy(emptyList(), listOf(s), true))
    }

    @Test fun seededBundleIsInactiveUntilSpeakerEnabled() {
        val config = DspConfig()
        assertFalse(config.requested)
        assertEquals(8, config.speaker.makeup)
        assertEquals(4, config.speaker.bass)
        assertTrue(config.speaker.wide)
        config.speaker.validate()
        assertTrue(config.copy(speakerEnabled = true).requested)
    }

    @Test fun bundledPersonalApoStagesInactiveAndLeavesSpeakerBundleUntouched() {
        val saved = DspConfig(personal = "Preamp: 0 dB", speaker = SpeakerBundle.seed.copy(wide = false))
        val staged = saved.stagePersonal(DspPreset.personalSeed)
        assertEquals(DspPreset.personalSeed, staged.personal)
        assertFalse(staged.requested)
        assertEquals(saved.speaker, staged.speaker)
        assertEquals("Preamp: 0 dB", saved.personal)
        val enabled = staged.copy(personalEnabled = true)
        assertTrue(enabled.requested)
        assertFalse(enabled.speakerEnabled)
        val fromActive = saved.copy(personalEnabled = true, speakerEnabled = true).stagePersonal(DspPreset.personalSeed)
        assertFalse(fromActive.personalEnabled)
        assertTrue(fromActive.speakerEnabled)
        val payload = DspPreset.apo(DspPreset.personalSeed).lines()
        assertEquals(listOf("SR_44100", "SR_48000"), payload.map { it.substringBefore(':') })
        assertTrue(payload.all { it.substringAfter(':').split(',').size == 50 })
    }

    @Test fun managerImportClampsGainAndNeverImportsArbitraryPrograms() {
        val entries = mapOf(
            "dsp_graphiceq.xml" to "<map><string name=\"geq_nodes\">GraphicEQ: 100 -4; 1000 -8;</string><boolean name=\"geq_enable\" value=\"true\"/></map>".toByteArray(),
            "dsp_output_control.xml" to "<map><float name=\"output_postgain\" value=\"15.0\"/></map>".toByteArray(),
            "dsp_bass.xml" to "<map><boolean name=\"bass_enable\" value=\"true\"/><float name=\"bass_max_gain\" value=\"10\"/></map>".toByteArray(),
            "dsp_liveprog.xml" to "<map><boolean name=\"liveprog_enable\" value=\"true\"/></map>".toByteArray(),
            "liveprog" to "@init\nwidth=9;\n@sample\nspl0=0;".toByteArray(),
        )
        val result = importManager(entries)
        assertEquals(14, result.bundle.makeup)
        assertEquals(6, result.bundle.bass)
        assertFalse(result.bundle.wide)
        assertTrue(result.notes.any { it.contains("Postgain") })
        assertTrue(runCatching { importManager(entries + ("dsp_graphiceq.xml" to "<!DOCTYPE map><map/>".toByteArray())) }.isFailure)
    }

    @Test fun parsesPlainTarAndRejectsCorruption() {
        val data = "<map><string name=\"geq_nodes\">GraphicEQ: 100 -4; 1000 -8;</string></map>".toByteArray()
        val tar = ByteArray(2048)
        fun field(offset: Int, text: String) { text.toByteArray(Charsets.US_ASCII).copyInto(tar, offset) }
        field(0, "dsp_graphiceq.xml")
        field(124, data.size.toString(8))
        field(156, "0")
        field(257, "ustar")
        field(148, "        ")
        val checksum = tar.take(512).sumOf { it.toInt() and 255 }
        field(148, checksum.toString(8).padStart(6, '0') + "\u0000 ")
        data.copyInto(tar, 512)
        assertArrayEquals(data, tarEntries(tar)["dsp_graphiceq.xml"])
        assertEquals("GraphicEQ: 100.0 -4.0; 1000.0 -8.0;", importSpeaker(tar).bundle.graphic)
        tar[0] = 'x'.code.toByte()
        assertTrue(runCatching { tarEntries(tar) }.isFailure)
        assertTrue(runCatching { tarEntries(ByteArray(513)) }.isFailure)
        assertTrue(runCatching { tarEntries(ByteArray(512) { 1 }) }.isFailure)
    }

    @Test fun volumeTaperDoesNotRequireEffectSwitch() {
        val low = DspTuning(true, true, 7, 3, true, bassRequested = true)
        val high = low.copy(bass = 0)
        assertTrue(high.isParameterOnlyChange(low))
        assertTrue(low.isParameterOnlyChange(high))
        assertTrue(high.enabled)
        assertFalse(high.copy(wide = false).isParameterOnlyChange(low))
        assertTrue(high.copy(bassRequested = false).isParameterOnlyChange(low))
        assertTrue(high.copy(makeup = 8).isParameterOnlyChange(low))
        assertTrue(DspTuning(false, false, 0, 0, false, bassRequested = true).enabled)
    }

    @Test fun quietBassLiftSpendsHeadroomOnlyAtLowVolume() {
        assertEquals(0, quietBassLift(3, 0, 15))
        assertEquals(4, quietBassLift(9, 3, 15))
        assertEquals(2, quietBassLift(3, 5, 15))
        assertEquals(1, quietBassLift(3, 6, 15))
        assertEquals(0, quietBassLift(3, 8, 15))
        assertEquals(0, quietBassLift(3, 15, 15))
        assertEquals(0, quietBassLift(3, 1, 0))
        assertEquals(0, quietBassLift(0, 3, 15))
        val stock = DspTuning(personal = false, speaker = true, makeup = 8, bass = 4, wide = true)
        val lifted = stock.copy(quietBassLift = 3)
        assertEquals(4, stock.bassLimit)
        assertEquals(7, lifted.bassLimit)
        assertEquals(stock.postgain, lifted.postgain)
        assertTrue(lifted.isParameterOnlyChange(stock))
        assertEquals(0, SpeakerBundle.seed.quietBassLift)
        assertTrue(runCatching { SpeakerBundle.seed.copy(quietBassLift = 5).validate() }.isFailure)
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
        assertEquals(-7f, DspTuning(true, true, 0, 0, false).postgain, 0f)
        assertEquals(1f, DspTuning(true, false, 13, 0, false).postgain, 0f)
        assertEquals(6f, DspTuning(true, true, 13, 0, false).postgain, 0f)
        assertEquals(-6f, DspTuning(true, true, 7, 3, true).postgain, 0f)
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
