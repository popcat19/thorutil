package dev.popcat19.thorutil.audio.dsp

import android.content.Context
import android.content.SharedPreferences
import dev.popcat19.thorutil.Prefs

// Purpose: Persist EQ settings, save live tuning and preserve pending edits on Undo.
internal data class DspConfig(
    val personal: String? = null,
    val personalEnabled: Boolean = false,
    val speaker: SpeakerBundle = SpeakerBundle.seed,
    val speakerEnabled: Boolean = false,
    val personalMakeup: Int = 0,
    val levels: Map<DspRoute, Int> = emptyMap(),
) {
    val requested get() = personalEnabled || speakerEnabled || DspRoute.outputs.any { level(it) > 100 }

    fun level(route: DspRoute) = if (route == DspRoute.UNKNOWN) 100 else (levels[route] ?: 100).coerceIn(OUTPUT_LEVEL)

    fun withLevel(route: DspRoute, value: Int): DspConfig {
        require(route != DspRoute.UNKNOWN)
        val next = value.coerceIn(OUTPUT_LEVEL)
        return copy(levels = if (next == 100) levels - route else levels + (route to next))
    }

    // Undo only the live edit. Keep independent changes, including any preset staged afterwards.
    fun undoSlider(current: DspConfig, previous: DspConfig): DspConfig {
        fun restore(value: Int, live: Int, old: Int) = if (value == live) old else value
        return copy(
            levels = previous.levels,
            personalMakeup = restore(personalMakeup, current.personalMakeup, previous.personalMakeup),
            speaker = speaker.copy(
                makeup = restore(speaker.makeup, current.speaker.makeup, previous.speaker.makeup),
                bass = restore(speaker.bass, current.speaker.bass, previous.speaker.bass),
                quietBassLift = restore(speaker.quietBassLift, current.speaker.quietBassLift, previous.speaker.quietBassLift),
            ),
        )
    }

    fun stagePersonal(source: String): DspConfig {
        DspPreset.apo(source)
        return copy(personal = source, personalEnabled = false)
    }
}

internal object DspStore {
    @Synchronized
    fun read(ctx: Context): DspConfig = read(Prefs.prefs(ctx))

    internal fun read(prefs: SharedPreferences): DspConfig = DspConfig(
        personal = prefs.getString("dsp_personal_source", null),
        personalEnabled = prefs.getBoolean("dsp_personal_enabled", false),
        personalMakeup = prefs.getInt("dsp_personal_makeup", 0).coerceIn(PERSONAL_MAKEUP),
        levels = buildMap {
            for (route in DspRoute.outputs) {
                val level = prefs.getInt(route.levelKey, 100).coerceIn(OUTPUT_LEVEL)
                if (level > 100) put(route, level)
            }
        },
        speaker = SpeakerBundle(
            prefs.getString("dsp_speaker_source", null) ?: SpeakerBundle.seed.graphic,
            prefs.getInt("dsp_makeup", SpeakerBundle.seed.makeup).coerceIn(SPEAKER_MAKEUP),
            prefs.getInt("dsp_bass", SpeakerBundle.seed.bass).coerceIn(SPEAKER_BASS),
            prefs.getBoolean("dsp_wide", SpeakerBundle.seed.wide),
            prefs.getInt("dsp_quiet_bass_lift", 0).coerceIn(QUIET_BASS_LIFT),
        ),
        speakerEnabled = prefs.getBoolean("dsp_speaker_enabled", false),
    )

    fun requested(ctx: Context): Boolean = read(ctx).requested

    @Synchronized
    fun save(ctx: Context, config: DspConfig) {
        config.personal?.let(DspPreset::apo)
        require(!config.personalEnabled || config.personal != null) { "Import personal EQ first" }
        config.speaker.validate()
        val editor = Prefs.prefs(ctx).edit()
            .putString("dsp_personal_source", config.personal)
            .putBoolean("dsp_personal_enabled", config.personalEnabled)
            .putString("dsp_speaker_source", config.speaker.graphic)
            .putBoolean("dsp_speaker_enabled", config.speakerEnabled)
            .putBoolean("dsp_wide", config.speaker.wide)
        writeSliders(editor, config)
    }

    // Slider gestures must not compile EQ text or persist staged curves and switches.
    @Synchronized
    fun saveSliders(ctx: Context, config: DspConfig) = writeSliders(Prefs.prefs(ctx).edit(), config)

    private fun writeSliders(editor: SharedPreferences.Editor, config: DspConfig) {
        for (route in DspRoute.outputs) editor.putInt(route.levelKey, config.level(route))
        editor.putInt("dsp_personal_makeup", config.personalMakeup.coerceIn(PERSONAL_MAKEUP))
            .putInt("dsp_makeup", config.speaker.makeup.coerceIn(SPEAKER_MAKEUP))
            .putInt("dsp_bass", config.speaker.bass.coerceIn(SPEAKER_BASS))
            .putInt("dsp_quiet_bass_lift", config.speaker.quietBassLift.coerceIn(QUIET_BASS_LIFT))
            .apply()
    }
}
