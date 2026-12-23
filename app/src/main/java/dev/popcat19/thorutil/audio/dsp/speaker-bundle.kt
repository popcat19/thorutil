package dev.popcat19.thorutil.audio.dsp

import org.json.JSONObject
import java.io.StringReader
import org.xml.sax.InputSource
import javax.xml.parsers.DocumentBuilderFactory

// Purpose: Validate and import data-only speaker bundles without changing output levels.
internal data class SpeakerBundle(
    val graphic: String,
    val makeup: Int,
    val bass: Int,
    val wide: Boolean,
    val quietBassLift: Int = 0,
) {
    fun validate() {
        DspPreset.graphic(graphic)
        require(makeup in SPEAKER_MAKEUP && bass in SPEAKER_BASS && quietBassLift in QUIET_BASS_LIFT) {
            "Expected makeup $SPEAKER_MAKEUP, bass $SPEAKER_BASS and quiet lift $QUIET_BASS_LIFT dB"
        }
    }

    fun json(): String = JSONObject().put("format", "thorutil-speaker-1")
        .put("graphicEq", graphic).put("makeupDb", makeup).put("bassDb", bass).put("stereoWide", wide)
        .put("quietBassLiftDb", quietBassLift).toString(2)

    companion object {
        val seed = SpeakerBundle("GraphicEQ: 70 -32; 110 -4.5; 120 -4; 200 -4; 300 -5; 444 -9; 600 -13.5; 700 -17; 850 -17; 1200 -18.5; 1860 -20; 2800 -19.5; 3800 -21.5; 5000 -13; 7000 -6; 9050 -0.5; 11000 0.5; 12000 -0.5; 16000 -3;", 8, 4, true)
        const val MAX_BYTES = 256 * 1024

        fun fromJson(text: String): SpeakerBundle {
            val json = JSONObject(text)
            require(json.getString("format") == "thorutil-speaker-1") { "Unknown speaker bundle format" }
            require(json.get("makeupDb") is Int && json.get("bassDb") is Int && json.get("stereoWide") is Boolean) { "Invalid tuning values" }
            val quietBassLift = if (json.has("quietBassLiftDb")) json.get("quietBassLiftDb") else 0
            require(quietBassLift is Int) { "Invalid quiet bass lift" }
            return SpeakerBundle(
                json.getString("graphicEq"), json.getInt("makeupDb"), json.getInt("bassDb"),
                json.getBoolean("stereoWide"), quietBassLift,
            ).also { it.validate() }
        }
    }
}

internal data class SpeakerImport(val bundle: SpeakerBundle, val notes: List<String>)

internal fun importSpeaker(bytes: ByteArray): SpeakerImport {
    require(bytes.size <= SpeakerBundle.MAX_BYTES) { "Bundle too large" }
    if (bytes.toString(Charsets.UTF_8).trimStart().startsWith('{')) {
        return SpeakerImport(SpeakerBundle.fromJson(bytes.toString(Charsets.UTF_8)), emptyList())
    }
    return importManager(tarEntries(bytes))
}

internal fun tarEntries(bytes: ByteArray): Map<String, ByteArray> {
    require(bytes.size <= SpeakerBundle.MAX_BYTES && bytes.size % 512 == 0) { "Invalid tar size" }
    val entries = linkedMapOf<String, ByteArray>()
    var offset = 0
    fun field(start: Int, length: Int) = bytes.copyOfRange(offset + start, offset + start + length).toString(Charsets.US_ASCII).trim('\u0000', ' ')
    while (offset + 512 <= bytes.size) {
        if ((offset until offset + 512).all { bytes[it] == 0.toByte() }) {
            require((offset until bytes.size).all { bytes[it] == 0.toByte() }) { "Unexpected trailing tar data" }
            return entries
        }
        require(field(257, 6) == "ustar") { "Expected plain USTAR archive" }
        val checksum = (offset until offset + 512).sumOf { if (it - offset in 148..155) 32 else bytes[it].toInt() and 255 }
        require(field(148, 8).toIntOrNull(8) == checksum) { "Invalid tar checksum" }
        val name = field(0, 100)
        require(name.matches(Regex("[a-zA-Z0-9_.-]{1,100}")) && field(345, 155).isEmpty()) { "Unsupported tar entry" }
        require(bytes[offset + 156] == '0'.code.toByte() || bytes[offset + 156] == 0.toByte()) { "Only regular tar entries supported" }
        val length = field(124, 12).toIntOrNull(8) ?: error("Invalid tar entry size")
        require(length in 0..16384 && offset + 512 + length <= bytes.size && name !in entries && entries.size < 32) { "Invalid or duplicate tar entry" }
        entries[name] = bytes.copyOfRange(offset + 512, offset + 512 + length)
        offset += 512 + ((length + 511) / 512) * 512
    }
    error("Missing tar terminator")
}

private fun xmlPrefs(bytes: ByteArray?): Map<String, String> {
    if (bytes == null) return emptyMap()
    val text = bytes.toString(Charsets.UTF_8)
    require(!text.contains("<!", ignoreCase = true)) { "Unsupported XML declaration" }
    val factory = DocumentBuilderFactory.newInstance().apply {
        setExpandEntityReferences(false)
    }
    val root = factory.newDocumentBuilder().parse(InputSource(StringReader(text))).documentElement
    require(root.tagName == "map") { "Expected Manager preference map" }
    val result = mutableMapOf<String, String>()
    for (i in 0 until root.childNodes.length) {
        val node = root.childNodes.item(i) as? org.w3c.dom.Element ?: continue
        require(node.tagName in setOf("string", "boolean", "float", "int") && node.getAttribute("name") !in result) { "Invalid preference entry" }
        result[node.getAttribute("name")] = if (node.tagName == "string") node.textContent else node.getAttribute("value")
    }
    return result
}

internal fun importManager(entries: Map<String, ByteArray>): SpeakerImport {
    val notes = mutableListOf<String>()
    val eq = xmlPrefs(entries["dsp_graphiceq.xml"])
    val graphic = DspPreset.graphic(checkNotNull(eq["geq_nodes"]) { "Manager archive has no GraphicEQ" })
    if (eq["geq_enable"] != "true") notes += "GraphicEQ was disabled in Manager; review before enabling."
    val gain = xmlPrefs(entries["dsp_output_control.xml"])
    val postgain = gain["output_postgain"]?.toDoubleOrNull() ?: -EQ_HEADROOM.toDouble()
    require(postgain.isFinite()) { "Invalid postgain" }
    val makeup = (postgain + EQ_HEADROOM).toInt().coerceIn(SPEAKER_MAKEUP)
    if ((makeup - EQ_HEADROOM).toDouble() != postgain) notes += "Postgain mapped from $postgain dB to ${makeup - EQ_HEADROOM} dB before headroom."
    val bassPrefs = xmlPrefs(entries["dsp_bass.xml"])
    val rawBass = if (bassPrefs["bass_enable"] == "true") bassPrefs["bass_max_gain"]?.toDoubleOrNull() ?: 0.0 else 0.0
    require(rawBass.isFinite()) { "Invalid bass gain" }
    val bass = rawBass.toInt().coerceIn(SPEAKER_BASS)
    if (bass.toDouble() != rawBass) notes += "Bass limited to $bass dB."
    val script = entries["liveprog"]?.toString(Charsets.UTF_8).orEmpty()
    val matrix = script.substringAfter("@init", "").filterNot(Char::isWhitespace)
    val wide = xmlPrefs(entries["dsp_liveprog.xml"])["liveprog_enable"] == "true" &&
        matrix == "width=2;@samplecoef_S=width*0.5;m=(spl0+spl1)*0.5;s=(spl1-spl0)*coef_S;spl0=m-s;spl1=m+s;"
    notes += if (wide) "Recognized width-2 matrix; uses ThorUtil's fixed program." else "LiveProg and built-in widening were not imported."
    notes += "Other Manager stages, including parametric EQ and limiter settings, are not imported. Personal EQ is unchanged."
    return SpeakerImport(SpeakerBundle(graphic, makeup, bass, wide).also { it.validate() }, notes)
}
