package dev.popcat19.thorutil.audio.dsp

import android.media.audiofx.AudioEffect
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

// Purpose: Own the JamesDSP effect and serialize parameter commands.
internal class DspEffect : AutoCloseable {
    private val set = AudioEffect::class.java.getMethod("setParameter", ByteArray::class.java, ByteArray::class.java)
    private val effect = AudioEffect::class.java.getConstructor(
        UUID::class.java, UUID::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
    ).newInstance(UUID.fromString("ec7178ec-e5e1-4432-a3f4-4657e6795210"), UUID.fromString(UUID_STRING), 0, 0)
    private var wideLoaded = false
    val id get() = effect.id
    val hasControl get() = effect.hasControl()
    val enabled get() = effect.enabled

    init {
        try {
            check(hasControl && !enabled && effect.descriptor.uuid.toString() == UUID_STRING) { "DSP already controlled" }
        } catch (e: Exception) {
            effect.release()
            throw e
        }
    }

    private fun bytes(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
    private fun param(id: Int, data: ByteArray) {
        check(hasControl) { "DSP control lost" }
        check(set.invoke(effect, bytes(4).putInt(id).array(), data) == 0) { "DSP parameter rejected: $id" }
    }
    private fun flag(id: Int, on: Boolean) = param(id, bytes(2).putShort(if (on) 1 else 0).array())
    private fun disable() { check(effect.setEnabled(false) == 0) { "DSP disable failed" } }
    private fun load(payload: String, commit: Int) {
        val data = payload.toByteArray(Charsets.US_ASCII)
        val chunks = (data.size + 256) / 256
        val padded = data.copyOf(chunks * 256)
        param(8888, bytes(8).putInt(chunks).putInt(256).array())
        repeat(chunks) { param(12001, padded.copyOfRange(it * 256, (it + 1) * 256)) }
        flag(commit, true)
    }

    fun configure(personal: String?, speaker: String?) {
        disable()
        param(1500, bytes(12).putFloat(-0.1f).putFloat(60f).putFloat(-EQ_HEADROOM.toFloat()).array())
        for (id in intArrayOf(1200, 1201, 1202, 1203, 1204, 1205, 1206, 1208, 1210, 1212, 1213)) flag(id, false)
        personal?.let { load(it, 10009) }
        speaker?.let { load(it, 10006) }
    }

    fun prepare(tuning: DspTuning) {
        disable()
        flag(1212, tuning.personal)
        flag(1210, tuning.speaker)
        updateParameters(tuning)
        flag(1204, false)
        if (tuning.wide && !wideLoaded) {
            load(WIDE_PROGRAM, 10010)
            wideLoaded = true
        }
        flag(1213, tuning.wide)
    }

    fun enable() {
        check(hasControl && effect.setEnabled(true) == 0 && enabled) { "DSP enable failed" }
    }

    fun updateParameters(tuning: DspTuning) {
        param(112, bytes(2).putShort(tuning.bassLimit.toShort()).array())
        flag(1201, tuning.bassRequested)
        param(1500, bytes(12).putFloat(-0.1f).putFloat(60f).putFloat(tuning.postgain).array())
    }

    override fun close() {
        try { if (hasControl) disable() } finally { effect.release() }
    }

    companion object {
        const val UUID_STRING = "f27317f4-c984-4de6-9a90-545759495bf2"
        // Fixed mid/side transform matching the Thor preset's width-2 LiveProg.
        private const val WIDE_PROGRAM = "@init\nwidth = 2;\n@sample\ncoef_S = width * 0.5;\nm = (spl0 + spl1) * 0.5;\ns = (spl1 - spl0) * coef_S;\nspl0 = m - s;\nspl1 = m + s;\n"
    }
}
