// Purpose: Serialize SDM clients and restore the display when their heartbeat stops.
package dev.popcat19.thorutil.amoled

import android.os.SystemClock
import android.util.Log
import dev.popcat19.thorutil.Priv
import java.io.File
import kotlin.concurrent.thread

internal data class Curve(
    val enabled: Boolean = false,
    val red: Int = 0,
    val green: Int = 6,
    val blue: Int = 0,
    val cutoff: Int = 96,
    val strength: Int = 100,
) {
    fun packet(): ByteArray {
        require(red in 0..24 && green in 0..24 && blue in 0..24)
        require(cutoff in 48..160 && cutoff % 4 == 0)
        require(strength in 1..100)
        return byteArrayOf(if (enabled) 1 else 0, cutoff.toByte(), red.toByte(), green.toByte(), blue.toByte(), strength.toByte())
    }
}

internal class CalibrationSession(private val libraryDir: String, private val background: Boolean = false) {
    private companion object { val writer = Any() }
    private data class Pulse(val curve: Curve, val at: Long = SystemClock.elapsedRealtime())
    @Volatile private var pulse: Pulse? = null
    @Volatile private var closed = false
    @Volatile var verified: Curve? = null
        private set

    fun update(curve: Curve) { pulse = Pulse(curve) }
    fun close() { closed = true }

    fun start(ended: (Boolean) -> Unit) {
        thread(name = "upper-gamma") {
            val clean = synchronized(writer) {
                try {
                    closed || runClient()
                } catch (e: Exception) {
                    Log.w("ThorGamma", "Display helper unavailable", e)
                    false
                }
            }
            ended(clean)
        }
    }

    private fun runClient(): Boolean {
        val binary = File(libraryDir, "libthorgamma.so")
        val vendor = "/vendor/lib64:/apex/com.android.vndk.v33/lib64"
        val mode = if (background) " --profile" else ""
        val command = "export LD_LIBRARY_PATH=$vendor; exec '${binary.absolutePath}'$mode"
        val remote = if (Priv.shizukuIsRoot()) {
            runCatching { Priv.newShizukuProcess(arrayOf("sh", "-c", command)) }.getOrNull()
        } else null
        val proc = remote ?: ProcessBuilder("su", "-c", command).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        Log.i("ThorGamma", "${if (remote == null) "su" else "root Shizuku"} ${if (background) "profile" else "preview"}")
        val result: Int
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
                        Thread.sleep(if (background) 240 else 80)
                    }
                }
            }
        } finally {
            // EOF triggers disable and readback. Keep the writer lock until rollback completes.
            result = proc.waitFor()
        }
        return result == 0
    }
}
