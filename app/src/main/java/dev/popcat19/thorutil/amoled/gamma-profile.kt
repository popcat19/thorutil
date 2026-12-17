// Purpose: Validate portable upper-panel presets and interpolate correction against OS brightness.
package dev.popcat19.thorutil.amoled

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.io.StringWriter
import kotlin.math.roundToInt

internal data class Fade(val full: Int = 2, val off: Int = 10) {
    init { require(full in 0..99 && off in (full + 1)..100) }

    fun strength(percent: Float): Int =
        (100f * (off - percent) / (off - full)).coerceIn(0f, 100f).roundToInt()
}

internal data class GammaProfile(val name: String, val curve: Curve, val fade: Fade) {
    init {
        require(name.isNotBlank() && name.length <= 48 && name == name.trim() && name.none { it.isISOControl() })
        require(!curve.enabled && curve.strength == 100)
        curve.packet()
    }

    fun at(setting: Int): Curve? {
        if (setting !in 1..255) return null
        val strength = fade.strength((setting - 1) * 100f / 254)
        return if (strength == 0) null else curve.copy(enabled = true, strength = strength)
    }

    fun unique(existing: Set<String>): GammaProfile {
        if (name !in existing) return this
        val base = name.take(36).trimEnd()
        val next = generateSequence(2) { it + 1 }.map { "$base ($it)" }.first { it !in existing }
        return copy(name = next)
    }

    fun json(): String {
        val out = StringWriter()
        JsonWriter(out).use { writer ->
            writer.setIndent("  ")
            writer.beginObject()
            writer.name("format").value(FORMAT)
            writer.name("name").value(name)
            writer.name("red").value(curve.red)
            writer.name("green").value(curve.green)
            writer.name("blue").value(curve.blue)
            writer.name("cutoff").value(curve.cutoff)
            writer.name("fullPercent").value(fade.full)
            writer.name("offPercent").value(fade.off)
            writer.endObject()
        }
        return out.toString()
    }

    companion object {
        private const val FORMAT = "thorutil.upper-gamma.v1"
        const val MAX_BYTES = 4096

        fun parse(text: String): GammaProfile {
            require(text.length <= MAX_BYTES)
            val strings = mutableMapOf<String, String>()
            val ints = mutableMapOf<String, Int>()
            JsonReader(text.reader()).use { reader ->
                reader.strictness = Strictness.STRICT
                reader.beginObject()
                while (reader.hasNext()) {
                    val key = reader.nextName()
                    require(key !in strings && key !in ints)
                    when (key) {
                        "format", "name" -> {
                            require(reader.peek() == JsonToken.STRING)
                            strings[key] = reader.nextString()
                        }
                        "red", "green", "blue", "cutoff", "fullPercent", "offPercent" -> {
                            require(reader.peek() == JsonToken.NUMBER)
                            ints[key] = reader.nextString().toInt()
                        }
                        else -> error("Unknown profile field")
                    }
                }
                reader.endObject()
                require(reader.peek() == JsonToken.END_DOCUMENT)
            }
            require(strings["format"] == FORMAT)
            return GammaProfile(
                strings.getValue("name"),
                Curve(red = ints.getValue("red"), green = ints.getValue("green"),
                    blue = ints.getValue("blue"), cutoff = ints.getValue("cutoff")),
                Fade(ints.getValue("fullPercent"), ints.getValue("offPercent")),
            )
        }
    }
}
