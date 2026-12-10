package dev.popcat19.thorutil.audio.dsp

import kotlin.math.floor

internal data class DspTuning(
    val personal: Boolean,
    val speaker: Boolean,
    val makeup: Int,
    val bass: Int,
    val wide: Boolean,
    val bassRequested: Boolean = bass > 0,
) {
    val enabled get() = personal || speaker || bassRequested || wide

    fun isParameterOnlyChange(previous: DspTuning) = enabled == previous.enabled && copy(bass = previous.bass, makeup = previous.makeup, bassRequested = previous.bassRequested) == previous
    val postgain get() = (-7 + makeup.coerceIn(0, if (speaker) 13 else 7) - bass - (if (wide) 3 else 0)).coerceAtLeast(-15)
}

internal fun taperedBass(maximum: Int, index: Int, maxIndex: Int): Int {
    if (maxIndex <= 0) return 0
    val fraction = index.coerceIn(0, maxIndex).toDouble() / maxIndex
    return floor(maximum.coerceIn(0, 6) * ((0.9 - fraction) / 0.4).coerceIn(0.0, 1.0) + 1e-9).toInt()
}
