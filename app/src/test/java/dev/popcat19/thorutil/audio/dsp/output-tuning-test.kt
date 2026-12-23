package dev.popcat19.thorutil.audio.dsp

import android.media.AudioDeviceInfo
import org.junit.Assert.*
import org.junit.Test

// Purpose: Check route isolation, output gain bounds and EQ headroom across the volume range.
class OutputTuningTest {
    @Test fun eachOutputCanBoostWithoutAnEqualizerAndNeverBoostsItsNeighbors() {
        val routes = mapOf(
            DspRoute.SPEAKER to listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER),
            DspRoute.WIRED to listOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES),
            DspRoute.USB to listOf(AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY),
            DspRoute.BLUETOOTH to listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER),
            DspRoute.HDMI to listOf(AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC),
        )
        assertEquals(DspRoute.outputs.toSet(), routes.keys)
        for ((route, types) in routes) {
            for (type in types) {
                assertEquals(route, routePolicy(listOf(type), listOf(type), true))
                assertEquals(DspRoute.UNKNOWN, routePolicy(listOf(type), emptyList(), true))
                assertEquals(DspRoute.UNKNOWN, routePolicy(listOf(type), listOf(type), false))
            }
            val config = DspConfig().withLevel(route, 150)
            assertTrue(config.requested)
            val low = config.tuning(route, 1, 15)
            assertTrue(low.enabled)
            assertEquals(3.521825f, low.postgain, 0.00001f)
            assertEquals(low, config.tuning(route, 15, 15))
            assertTrue(config.withLevel(route, 200).tuning(route, 15, 15).isParameterOnlyChange(low))
            for (other in DspRoute.entries - route) assertFalse(config.tuning(other, 15, 15).enabled)
            assertEquals(DspConfig(), config.withLevel(route, 100))
        }
    }

    @Test fun makeupDoesNotStackAndUnknownRoutesCannotInheritBoost() {
        val both = DspConfig(personal = DspPreset.personalSeed, personalEnabled = true, speakerEnabled = true)
        val compensated = both.copy(personalMakeup = 7)
        assertEquals(-7f, both.tuning(DspRoute.USB, 1, 15).postgain, 0f)
        assertEquals(0f, compensated.tuning(DspRoute.USB, 1, 15).postgain, 0f)
        assertEquals(-6f, compensated.tuning(DspRoute.SPEAKER, 1, 15).postgain, 0f)
        assertEquals(-2f, compensated.tuning(DspRoute.SPEAKER, 15, 15).postgain, 0f)
        val boosted = compensated.copy(levels = DspRoute.entries.associateWith { 200 })
        assertEquals(6.0206f, boosted.tuning(DspRoute.WIRED, 1, 15).postgain, 0.0001f)
        val unknown = boosted.tuning(DspRoute.UNKNOWN, 1, 15)
        assertFalse(unknown.enabled)
        assertEquals(100, unknown.level)
        assertEquals(0f, unknown.postgain, 0f)
        assertEquals(0, boosted.tuning(DspRoute.HDMI, 1, 15).bassLimit)
    }

    @Test fun newerSliderSamplesCanReuseTheEffectButNotAfterBypassOrAnEqChange() {
        val active = DspConfig(speakerEnabled = true)
        val prepared = active.tuning(DspRoute.SPEAKER, 3, 15)
        fun compatible(latest: DspConfig) = active.canRetune(latest, prepared, latest.tuning(DspRoute.SPEAKER, 3, 15))
        assertTrue(compatible(active.withLevel(DspRoute.SPEAKER, 151)))
        assertTrue(compatible(active.copy(speaker = active.speaker.copy(bass = 0))))
        assertFalse(compatible(active.copy(speaker = active.speaker.copy(graphic = "GraphicEQ: 100 -2; 200 0;"))))
        assertFalse(compatible(active.copy(speaker = active.speaker.copy(wide = false))))
        assertFalse(compatible(DspConfig()))
    }

    @Test fun undoLiveAdjustmentKeepsUnrelatedStagedEdits() {
        val saved = DspConfig(speakerEnabled = true)
        val live = saved.copy(speaker = saved.speaker.copy(makeup = 12))
        val draft = live.copy(speakerEnabled = false, speaker = live.speaker.copy(bass = 1, wide = false))
        val undone = draft.undoSlider(live, saved)
        assertEquals(draft.copy(speaker = draft.speaker.copy(makeup = saved.speaker.makeup)), undone)
        val imported = draft.copy(speaker = draft.speaker.copy(makeup = 2))
        assertEquals(imported, imported.undoSlider(live, saved))
        val boosted = saved.withLevel(DspRoute.USB, 142)
        assertEquals(draft, draft.withLevel(DspRoute.USB, 142).undoSlider(boosted, saved))
    }

    @Test fun boostIsMonotonicAndBoundedForEveryStepAndExtremeInputs() {
        assertEquals(0f, boostDb(Int.MIN_VALUE), 0f)
        assertEquals(6.0206f, boostDb(Int.MAX_VALUE), 0.0001f)
        for (level in 100 until 200) assertTrue(boostDb(level + 1) > boostDb(level))
        val random = kotlin.random.Random(408)
        repeat(1024) {
            val config = DspConfig(
                speakerEnabled = true,
                speaker = SpeakerBundle.seed.copy(makeup = random.nextInt(), bass = random.nextInt(),
                    quietBassLift = random.nextInt(), wide = random.nextBoolean()),
            ).withLevel(DspRoute.SPEAKER, random.nextInt())
            val tuning = config.tuning(DspRoute.SPEAKER, random.nextInt(16), 15)
            assertTrue(tuning.bassLimit in 0..10)
            assertTrue(tuning.level in 100..200)
            assertTrue(tuning.postgain in -15f..13.021f)
        }
    }
}
