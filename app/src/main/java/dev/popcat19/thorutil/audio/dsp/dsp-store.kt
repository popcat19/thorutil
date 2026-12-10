package dev.popcat19.thorutil.audio.dsp

import android.content.Context
import dev.popcat19.thorutil.Prefs

internal fun speakerWideDefault(explicit: Boolean?, speakerEnabled: Boolean) = explicit ?: speakerEnabled

internal object DspStore {
    enum class Layer(val key: String) { PERSONAL("dsp_personal"), SPEAKER("dsp_speaker") }

    fun enabled(ctx: Context, layer: Layer) = Prefs.prefs(ctx).getBoolean(layer.key + "_enabled", false)
    fun setEnabled(ctx: Context, layer: Layer, enabled: Boolean) {
        Prefs.prefs(ctx).edit().putBoolean(layer.key + "_enabled", enabled).apply()
    }
    fun requested(ctx: Context) = Layer.entries.any { enabled(ctx, it) } || bass(ctx) > 0 || wide(ctx)
    fun makeup(ctx: Context) = Prefs.prefs(ctx).getInt("dsp_makeup", 0).coerceIn(0, 13)
    fun setMakeup(ctx: Context, value: Int) = Prefs.prefs(ctx).edit().putInt("dsp_makeup", value.coerceIn(0, 13)).apply()
    fun bass(ctx: Context) = Prefs.prefs(ctx).getInt("dsp_bass", 0).coerceIn(0, 6)
    fun setBass(ctx: Context, value: Int) = Prefs.prefs(ctx).edit().putInt("dsp_bass", value.coerceIn(0, 6)).apply()
    fun wide(ctx: Context): Boolean {
        val prefs = Prefs.prefs(ctx)
        val explicit = if (prefs.contains("dsp_wide")) prefs.getBoolean("dsp_wide", false) else null
        return speakerWideDefault(explicit, enabled(ctx, Layer.SPEAKER))
    }
    fun setWide(ctx: Context, value: Boolean) = Prefs.prefs(ctx).edit().putBoolean("dsp_wide", value).apply()
    fun source(ctx: Context, layer: Layer) = Prefs.prefs(ctx).getString(layer.key + "_source", null)
        ?: if (layer == Layer.SPEAKER) SPEAKER_CURVE else null

    private const val SPEAKER_CURVE = "GraphicEQ: 70 -32; 110 -4.5; 120 -4; 200 -4; 300 -5; 444 -9; 600 -13.5; 700 -17; 850 -17; 1200 -18.5; 1860 -20; 2800 -19.5; 3800 -21.5; 5000 -13; 7000 -6; 9050 -0.5; 11000 0.5; 12000 -0.5; 16000 -3;"
    fun import(ctx: Context, layer: Layer, text: String) {
        compile(layer, text)
        Prefs.prefs(ctx).edit().putString(layer.key + "_source", text).putBoolean(layer.key + "_enabled", false).apply()
    }
    fun compile(layer: Layer, text: String) = when (layer) {
        Layer.PERSONAL -> DspPreset.apo(text)
        Layer.SPEAKER -> DspPreset.graphic(text)
    }
}
