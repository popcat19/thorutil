package dev.popcat19.thorutil.audio.dsp

import android.content.Context
import dev.popcat19.thorutil.Prefs

internal object DspStore {
    enum class Layer(val key: String) { PERSONAL("dsp_personal"), SPEAKER("dsp_speaker") }

    fun enabled(ctx: Context, layer: Layer) = Prefs.prefs(ctx).getBoolean(layer.key + "_enabled", false)
    fun setEnabled(ctx: Context, layer: Layer, enabled: Boolean) {
        Prefs.prefs(ctx).edit().putBoolean(layer.key + "_enabled", enabled).apply()
    }
    fun requested(ctx: Context) = Layer.entries.any { enabled(ctx, it) }
    fun source(ctx: Context, layer: Layer) = Prefs.prefs(ctx).getString(layer.key + "_source", null)
    fun import(ctx: Context, layer: Layer, text: String) {
        compile(layer, text)
        Prefs.prefs(ctx).edit().putString(layer.key + "_source", text).putBoolean(layer.key + "_enabled", false).apply()
    }
    fun compile(layer: Layer, text: String) = when (layer) {
        Layer.PERSONAL -> DspPreset.apo(text)
        Layer.SPEAKER -> DspPreset.graphic(text)
    }
}
