package dev.popcat19.thorutil.audio.dsp

import android.content.Context
import android.content.SharedPreferences
import dev.popcat19.thorutil.Prefs

internal data class DspConfig(
    val personal: String? = null,
    val personalEnabled: Boolean = false,
    val speaker: SpeakerBundle = SpeakerBundle.seed,
    val speakerEnabled: Boolean = false,
) {
    val requested get() = personalEnabled || speakerEnabled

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
        speaker = SpeakerBundle(
            prefs.getString("dsp_speaker_source", null) ?: SpeakerBundle.seed.graphic,
            prefs.getInt("dsp_makeup", SpeakerBundle.seed.makeup).coerceIn(0, 13),
            prefs.getInt("dsp_bass", SpeakerBundle.seed.bass).coerceIn(0, 6),
            prefs.getBoolean("dsp_wide", SpeakerBundle.seed.wide),
            prefs.getInt("dsp_quiet_bass_lift", 0).coerceIn(0, MAX_QUIET_BASS_LIFT),
        ),
        speakerEnabled = prefs.getBoolean("dsp_speaker_enabled", false),
    )

    fun requested(ctx: Context): Boolean = read(ctx).requested

    @Synchronized
    fun save(ctx: Context, config: DspConfig) {
        config.personal?.let(DspPreset::apo)
        require(!config.personalEnabled || config.personal != null) { "Import personal EQ first" }
        config.speaker.validate()
        Prefs.prefs(ctx).edit()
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
