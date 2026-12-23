package dev.popcat19.thorutil.audio.dsp

import android.content.Context
import android.content.SharedPreferences
import dev.popcat19.thorutil.Prefs

// Purpose: Persist staged EQ settings and independent, opt-in output levels.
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
        for (route in DspRoute.outputs) editor.putInt(route.levelKey, config.level(route))
        editor.putInt("dsp_personal_makeup", config.personalMakeup.coerceIn(PERSONAL_MAKEUP))
            .putString("dsp_personal_source", config.personal)
            .putBoolean("dsp_personal_enabled", config.personalEnabled)
            .putString("dsp_speaker_source", config.speaker.graphic)
            .putBoolean("dsp_speaker_enabled", config.speakerEnabled)
            .putInt("dsp_makeup", config.speaker.makeup)
            .putInt("dsp_bass", config.speaker.bass)
            .putBoolean("dsp_wide", config.speaker.wide)
            .putInt("dsp_quiet_bass_lift", config.speaker.quietBassLift)
            .apply()
    }
}
