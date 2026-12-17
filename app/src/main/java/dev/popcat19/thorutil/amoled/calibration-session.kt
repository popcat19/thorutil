// Purpose: Keep SDM attached only while the lower controls send fresh preview requests.
package dev.popcat19.thorutil.amoled

import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread

internal data class Curve(
    val enabled: Boolean = false,
    val red: Int = 0,
    val green: Int = 6,
    val blue: Int = 0,
    val cutoff: Int = 96,
) {
    fun packet(): ByteArray {
        require(red in 0..24 && green in 0..24 && blue in 0..24)
        require(cutoff in 48..160 && cutoff % 4 == 0)
        return byteArrayOf(if (enabled) 1 else 0, cutoff.toByte(), red.toByte(), green.toByte(), blue.toByte())
    }
}

internal class CalibrationSession(private val libraryDir: String) {
    private data class Pulse(val curve: Curve, val at: Long = SystemClock.elapsedRealtime())
    @Volatile private var pulse: Pulse? = null
    @Volatile private var closed = false
    @Volatile var verified: Curve? = null
        private set

    fun update(curve: Curve) { pulse = Pulse(curve) }
    fun close() { closed = true }

    fun start(ended: (Boolean) -> Unit) {
        thread(name = "upper-gamma") {
            val binary = File(libraryDir, "libthorgamma.so")
            val vendor = "/vendor/lib64:/apex/com.android.vndk.v33/lib64"
            var restored = false
            try {
                val proc = ProcessBuilder("su", "-c", "export LD_LIBRARY_PATH=$vendor; exec '${binary.absolutePath}'")
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start()
                try {
                    proc.outputStream.use { output ->
                        proc.inputStream.use { input ->
                            while (!closed) {
                                val current = pulse ?: break
                                if (SystemClock.elapsedRealtime() - current.at > 900) break
                                output.write(current.curve.packet())
                                output.flush()
                                if (input.read() != 'Y'.code) break
                                verified = current.curve
                                Thread.sleep(80)
                            }
                        }
                    }
                } finally {
                    // Never kill the writer during rollback. EOF triggers disable and readback.
                    restored = proc.waitFor() == 0
                }
            } catch (e: IOException) {
                Log.w("ThorGamma", "Preview connection closed", e)
            } finally {
                ended(restored)
            }
        }
    }
}
