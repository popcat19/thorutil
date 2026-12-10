package dev.popcat19.thorutil.audio.dsp

import android.media.AudioAttributes
import android.media.AudioManager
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

    fun isBassOnlyChange(previous: DspTuning) = bass != previous.bass && copy(bass = previous.bass) == previous
    val postgain get() = (-7 + makeup.coerceIn(0, if (speaker) 13 else 7) - bass - (if (wide) 3 else 0)).coerceAtLeast(-15)
}

internal fun taperedBass(maximum: Int, index: Int, maxIndex: Int): Int {
    if (maxIndex <= 0) return 0
    val fraction = index.coerceIn(0, maxIndex).toDouble() / maxIndex
    return floor(maximum.coerceIn(0, 6) * ((0.9 - fraction) / 0.4).coerceIn(0.0, 1.0) + 1e-9).toInt()
}

internal class DspTransition(
    private val muted: () -> Boolean,
    private val index: () -> Int,
    private val setMuted: (Boolean) -> Unit,
    private val settle: () -> Unit = { Thread.sleep(120) },
    private val route: () -> List<Int> = { emptyList() },
    private val restoreIndex: (Int) -> Unit = {},
) {
    constructor(audio: AudioManager) : this(
        { audio.isStreamMute(AudioManager.STREAM_MUSIC) },
        { audio.getStreamVolume(AudioManager.STREAM_MUSIC) },
        { mute -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (mute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0) },
        route = { audio.getAudioDevicesForAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()).map { it.id }.sorted() },
        restoreIndex = { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) },
    )

    fun run(change: () -> Unit) {
        var restore = false
        val savedIndex = index()
        val savedRoute = route()
        try {
            if (!muted() && savedIndex > 0) {
                restore = true
                setMuted(true)
                check(muted()) { "Could not mute media before DSP change" }
                settle()
            }
            change()
        } finally {
            if (restore) {
                settle()
                if (savedRoute.isNotEmpty() && route() == savedRoute) {
                    if (muted()) setMuted(false)
                    if (index() == 0 && route() == savedRoute) restoreIndex(savedIndex)
                } else if (muted()) {
                    setMuted(false)
                }
            }
        }
    }
}
