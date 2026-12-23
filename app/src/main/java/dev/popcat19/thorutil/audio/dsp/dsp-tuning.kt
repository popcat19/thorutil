package dev.popcat19.thorutil.audio.dsp

import java.util.Locale
import kotlin.math.floor
import kotlin.math.log10

// Purpose: Calculate bounded route gains and identify compatible live updates.
internal const val EQ_HEADROOM = 7
internal val OUTPUT_LEVEL = 100..200
internal val PERSONAL_MAKEUP = 0..8
internal val SPEAKER_MAKEUP = 0..14
internal val SPEAKER_BASS = 0..6
internal val QUIET_BASS_LIFT = 0..4

internal fun boostDb(level: Int) = (20 * log10(level.coerceIn(OUTPUT_LEVEL) / 100.0)).toFloat()
internal fun Float.asDb() = String.format(Locale.US, "%+.1f dB", this)

internal data class DspTuning(
    val personal: Boolean,
    val speaker: Boolean,
    val makeup: Int,
    val bass: Int,
    val wide: Boolean,
    val bassRequested: Boolean = bass > 0,
    val quietBassLift: Int = 0,
    val level: Int = 100,
) {
    val enabled get() = personal || speaker || bassRequested || wide || level > 100

    fun isParameterOnlyChange(previous: DspTuning) = enabled == previous.enabled && copy(
        bass = previous.bass,
        makeup = previous.makeup,
        bassRequested = previous.bassRequested,
        quietBassLift = previous.quietBassLift,
        level = previous.level,
    ) == previous

    private val baseBass get() = bass.coerceIn(SPEAKER_BASS)
    val bassLimit get() = if (bassRequested) baseBass + quietBassLift.coerceIn(QUIET_BASS_LIFT) else 0

    // Preserve the existing EQ headroom at 100%. Boost alone starts at unity, before the limiter.
    val postgain: Float get() {
        val base = when {
            speaker -> makeup.coerceIn(SPEAKER_MAKEUP) - EQ_HEADROOM - baseBass - (if (wide) 3 else 0)
            personal -> makeup.coerceIn(PERSONAL_MAKEUP) - EQ_HEADROOM
            else -> 0
        }
        return (base.coerceAtLeast(-15) + boostDb(level)).coerceIn(-15f, 15f)
    }
}

internal fun DspConfig.canRetune(latest: DspConfig, prepared: DspTuning, fresh: DspTuning): Boolean =
    fresh.enabled && fresh.isParameterOnlyChange(prepared) &&
        (!fresh.personal || latest.personal == personal) &&
        (!fresh.speaker || latest.speaker.graphic == speaker.graphic)

internal fun DspConfig.tuning(route: DspRoute, index: Int, maxIndex: Int): DspTuning {
    val speakers = route == DspRoute.SPEAKER && speakerEnabled
    val personal = personalEnabled && route != DspRoute.UNKNOWN
    val withBass = speakers && speaker.bass > 0
    return DspTuning(
        personal = personal,
        speaker = speakers,
        makeup = when {
            speakers -> speaker.makeup
            personal -> personalMakeup
            else -> 0
        },
        bass = if (withBass) taperedBass(speaker.bass, index, maxIndex) else 0,
        wide = speakers && speaker.wide,
        bassRequested = withBass,
        quietBassLift = if (withBass) quietBassLift(speaker.quietBassLift, index, maxIndex) else 0,
        level = level(route),
    )
}

internal fun quietBassLift(maximum: Int, index: Int, maxIndex: Int): Int {
    if (index <= 0 || maxIndex <= 0) return 0
    val fraction = index.toDouble() / maxIndex
    return floor(maximum.coerceIn(QUIET_BASS_LIFT) * ((0.5 - fraction) / 0.25).coerceIn(0.0, 1.0) + 1e-9).toInt()
}

internal fun taperedBass(maximum: Int, index: Int, maxIndex: Int): Int {
    if (maxIndex <= 0) return 0
    val fraction = index.coerceIn(0, maxIndex).toDouble() / maxIndex
    return floor(maximum.coerceIn(SPEAKER_BASS) * ((0.9 - fraction) / 0.4).coerceIn(0.0, 1.0) + 1e-9).toInt()
}
