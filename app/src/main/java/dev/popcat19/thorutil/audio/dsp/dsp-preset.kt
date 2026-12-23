package dev.popcat19.thorutil.audio.dsp

import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

// Purpose: Provide the bundled Personal APO and validate and compile supported EQ text.
internal object DspPreset {
    const val MAX_BYTES = 8192
    val personalSeed = """
        Preamp: 0 db
        Filter 1: ON PK Fc 29.952623 Hz Gain 2 dB Q 1.5047603
        Filter 2: ON PK Fc 59.76334 Hz Gain 2 dB Q 1.5047603
        Filter 3: ON PK Fc 119.24354 Hz Gain 2.0000002 dB Q 1.5047603
        Filter 4: ON PK Fc 237.92215 Hz Gain 0 dB Q 1.5047603
        Filter 5: ON PK Fc 474.71707 Hz Gain -3.9999998 dB Q 1.5047603
        Filter 6: ON PK Fc 947.1851 Hz Gain -8 dB Q 1.5047603
        Filter 7: ON PK Fc 1889.8828 Hz Gain -6 dB Q 1.5047603
        Filter 8: ON PK Fc 3770.8118 Hz Gain -8 dB Q 1.5047603
        Filter 9: ON PK Fc 7523.759 Hz Gain -6 dB Q 1.5047603
        Filter 10: ON PK Fc 15011.872 Hz Gain 0 dB Q 1.5047603
    """.trimIndent()

    private val bell = Regex("Filter \\d+: ON PK Fc (\\S+) Hz Gain (\\S+) dB Q (\\S+)", RegexOption.IGNORE_CASE)
    private val preamp = Regex("Preamp: 0(?:\\.0+)? dB", RegexOption.IGNORE_CASE)
    private data class Band(val hz: Double, val gain: Double, val q: Double)

    fun apo(text: String): String {
        require(text.length <= MAX_BYTES) { "Preset too large" }
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith('#') }.toList()
        require(lines.isNotEmpty() && preamp.matches(lines.first())) { "Only zero-preamp APO presets are supported" }
        val bands = lines.drop(1).map { line ->
            val m = bell.matchEntire(line) ?: error("Only enabled PK bell filters are supported")
            val (hz, gain, q) = m.destructured
            Band(hz.toDouble(), gain.toDouble(), q.toDouble()).also {
                require(it.hz in 20.0..20000.0 && it.gain in -24.0..6.0 && it.q in 0.1..12.0) { "Filter outside supported range" }
            }
        }
        require(bands.size in 1..16 && bands.sumOf { it.gain.coerceAtLeast(0.0) } <= 6.000001) { "Too many filters or too much boost" }
        return listOf(44100, 48000).joinToString("\n") { rate ->
            "SR_$rate:" + bands.flatMap { (hz, gain, q) ->
                val w = 2 * PI * hz / rate
                val a = 10.0.pow(gain / 40)
                val alpha = sin(w) / (2 * q)
                val c = -2 * cos(w)
                val d = 1 + alpha / a
                listOf((1 + alpha * a) / d, c / d, (1 - alpha * a) / d, -c / d, -(1 - alpha / a) / d)
            }.joinToString(",") { String.format(Locale.US, "%.17f", it) }
        }
    }

    fun graphic(text: String): String {
        require(text.length <= MAX_BYTES && text.trim().startsWith("GraphicEQ:", ignoreCase = true)) { "Expected GraphicEQ text" }
        val nodes = text.trim().substringAfter(':').split(';').map { it.trim() }.filter { it.isNotEmpty() }.map {
            val parts = it.split(Regex("\\s+"))
            require(parts.size == 2) { "Invalid GraphicEQ node" }
            val hz = parts[0].toDouble()
            val gain = parts[1].toDouble()
            require(hz in 20.0..20000.0 && gain in -40.0..1.0) { "Speaker node outside supported range" }
            hz to gain
        }
        require(nodes.size in 2..128 && nodes.zipWithNext().all { (a, b) -> a.first < b.first }) { "Expected ordered GraphicEQ nodes" }
        return "GraphicEQ: " + nodes.joinToString("; ") { (hz, gain) -> "$hz $gain" } + ";"
    }
}
