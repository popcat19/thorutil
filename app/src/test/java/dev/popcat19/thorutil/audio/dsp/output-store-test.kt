package dev.popcat19.thorutil.audio.dsp

import android.app.Application
import dev.popcat19.thorutil.Prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// Purpose: Verify per-output gain persistence, resets and legacy preference bounds.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OutputStoreTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val prefs get() = Prefs.prefs(ctx)

    @Before fun clearPrefs() {
        prefs.edit().clear().apply()
    }

    @Test fun emptyStoreDefaultsToUnityForEveryRoute() {
        val config = DspStore.read(ctx)
        assertEquals(0, config.personalMakeup)
        assertTrue(config.levels.isEmpty())
        for (route in DspRoute.entries) assertEquals(route.name, 100, config.level(route))
    }

    @Test fun outputLevelsRoundTripUnderDistinctKeysAlongsideBothPresets() {
        val config = DspConfig(
            personal = DspPreset.personalSeed,
            personalEnabled = true,
            personalMakeup = 8,
            speaker = SpeakerBundle.seed.copy(makeup = 14, bass = 6, quietBassLift = 4),
            speakerEnabled = true,
            levels = mapOf(
                DspRoute.SPEAKER to 101,
                DspRoute.WIRED to 120,
                DspRoute.USB to 135,
                DspRoute.BLUETOOTH to 160,
                DspRoute.HDMI to 200,
            ),
        )
        DspStore.save(ctx, config)
        assertEquals(8, prefs.getInt("dsp_personal_makeup", -1))
        assertEquals(101, prefs.getInt("dsp_level_speaker", -1))
        assertEquals(120, prefs.getInt("dsp_level_wired", -1))
        assertEquals(135, prefs.getInt("dsp_level_usb", -1))
        assertEquals(160, prefs.getInt("dsp_level_bluetooth", -1))
        assertEquals(200, prefs.getInt("dsp_level_hdmi", -1))

        val restored = DspStore.read(ctx)
        assertEquals(config, restored)
        for ((route, level) in config.levels) assertEquals(route.name, level, restored.level(route))
        assertEquals(100, restored.level(DspRoute.UNKNOWN))
    }

    @Test fun readClampsPersistedValuesAndOmitsUnityLevels() {
        prefs.edit()
            .putInt("dsp_level_speaker", 99)
            .putInt("dsp_level_wired", 100)
            .putInt("dsp_level_usb", 201)
            .putInt("dsp_level_bluetooth", 151)
            .putInt("dsp_level_hdmi", -1)
            .putInt("dsp_personal_makeup", 9)
            .putInt("dsp_makeup", 15)
            .putInt("dsp_bass", 7)
            .putInt("dsp_quiet_bass_lift", 5)
            .apply()

        val config = DspStore.read(ctx)
        assertEquals(mapOf(DspRoute.USB to 200, DspRoute.BLUETOOTH to 151), config.levels)
        assertEquals(100, config.level(DspRoute.SPEAKER))
        assertEquals(100, config.level(DspRoute.HDMI))
        assertEquals(8, config.personalMakeup)
        assertEquals(14, config.speaker.makeup)
        assertEquals(6, config.speaker.bass)
        assertEquals(4, config.speaker.quietBassLift)
    }

    @Test fun liveEditsKeepSavedSourcesAndSwitchesWhileUpdatingEverySlider() {
        val original = DspConfig(personal = DspPreset.personalSeed, personalEnabled = true, speakerEnabled = true)
        DspStore.save(ctx, original)
        val pending = original.copy(
            personal = null, personalEnabled = false, speakerEnabled = false,
            speaker = original.speaker.copy(graphic = "GraphicEQ: 80 -4; 120 0;", wide = false),
        )
        val next = pending.withLevel(DspRoute.BLUETOOTH, 128).copy(
            personalMakeup = 7,
            speaker = pending.speaker.copy(makeup = 12, bass = 5, quietBassLift = 2),
        )
        DspStore.saveSliders(ctx, next)
        assertEquals(original.withLevel(DspRoute.BLUETOOTH, 128).copy(
            personalMakeup = 7,
            speaker = original.speaker.copy(makeup = 12, bass = 5, quietBassLift = 2),
        ), DspStore.read(ctx))
        DspStore.save(ctx, next)
        assertEquals(next, DspStore.read(ctx))
    }

    @Test fun negativePersistedGainsClampToZero() {
        prefs.edit()
            .putInt("dsp_personal_makeup", -1)
            .putInt("dsp_makeup", -1)
            .putInt("dsp_bass", -1)
            .putInt("dsp_quiet_bass_lift", -1)
            .apply()

        val config = DspStore.read(ctx)
        assertEquals(0, config.personalMakeup)
        assertEquals(0, config.speaker.makeup)
        assertEquals(0, config.speaker.bass)
        assertEquals(0, config.speaker.quietBassLift)
    }

    @Test fun resettingOneOutputPreservesOtherOutputsPresetsAndUnrelatedPrefs() {
        prefs.edit().putString("unrelated", "keep").apply()
        val config = DspConfig(
            personal = DspPreset.personalSeed,
            personalMakeup = 3,
            speaker = SpeakerBundle.seed.copy(wide = false),
            levels = mapOf(DspRoute.WIRED to 125, DspRoute.USB to 175),
        )
        DspStore.save(ctx, config)
        val reset = config.withLevel(DspRoute.WIRED, 100)
        DspStore.save(ctx, reset)
        assertEquals(reset, DspStore.read(ctx))
        assertEquals(100, DspStore.read(ctx).level(DspRoute.WIRED))

        DspStore.save(ctx, DspConfig())
        assertEquals(DspConfig(), DspStore.read(ctx))
        assertEquals("keep", prefs.getString("unrelated", null))
    }
}
