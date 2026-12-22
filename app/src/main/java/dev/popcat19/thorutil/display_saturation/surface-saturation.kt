package dev.popcat19.thorutil.display_saturation

import android.os.Build
import dev.popcat19.thorutil.Priv
import kotlin.math.abs
import kotlin.math.roundToInt

// Purpose: Verify the live SurfaceFlinger saturation factor across both Thor panels.
internal class SurfaceSaturation(
    private val shell: (String) -> Priv.Result = {
        if (Priv.shizukuIsRoot()) Priv.sh(it) else Priv.shRoot(it)
    },
    private val supported: () -> Boolean = { Build.MODEL == "AYN Thor" && Build.VERSION.SDK_INT == 33 },
    private val pause: (Long) -> Unit = Thread::sleep,
) {
    fun read(): Int? {
        if (!supported()) return null
        val result = shell("dumpsys SurfaceFlinger | grep '^[[:space:]]*colorTransformMatrix='")
        if (result.code != 0) return null
        val matrices = result.out.trim().lines()
        if (matrices.size < 2) return null
        return matrices.map { decode(it.trim()) }.distinct().singleOrNull()
    }

    // A service call can exit zero even on permission denial. Check the parcel and both matrices.
    private fun write(level: Int): Boolean {
        require(level in 0..200)
        val result = shell("service call SurfaceFlinger 1022 f ${level / 100.0}")
        if (result.code != 0 || result.out.trim() != "Result: Parcel(NULL)") return false
        repeat(3) {
            pause(35L)
            if (read() == level) return true
        }
        return false
    }

    fun change(before: Int, level: Int) {
        require(before in 0..200 && level in 0..200 && supported())
        if (before == level) return
        if (!write(level)) {
            val restored = read() == before || write(before)
            error(if (restored) "Change failed. Kept $before%." else "Could not verify rollback to $before%. Check both screens.")
        }
    }

    private companion object {
        // Android 13 SurfaceFlinger::calculateColorMatrix. Night Light scales each row separately.
        val luminance = doubleArrayOf(0.213, 0.715, 0.072)

        fun decode(line: String): Int? {
            if (!line.startsWith("colorTransformMatrix=[[") || !line.endsWith("]]")) return null
            val rows = line.substringAfter("[[").dropLast(2).split("][").map { row ->
                row.split(',').map { it.toDoubleOrNull()?.takeIf(Double::isFinite) ?: return null }
            }
            if (rows.size != 4 || rows.any { it.size != 4 } || rows[3] != listOf(0.0, 0.0, 0.0, 1.0)) return null
            val gains = rows.take(3).map { it.sum() }
            if (gains.any { it !in 0.1..1.01 }) return null
            // With row gains removed, trace = 1 + 2s. Reject unrelated transforms and mixed profiles.
            val trace = (0..2).sumOf { rows[it][it] / gains[it] }
            val percent = ((trace - 1) * 50).roundToInt()
            if (percent !in 0..200) return null
            val s = percent / 100.0
            for (i in 0..2) {
                if (rows[i][3] != 0.0) return null
                for (j in 0..2) {
                    val entry = luminance[j] * (1 - s) + if (i == j) s else 0.0
                    if (abs(rows[i][j] - gains[i] * entry) > 0.002) return null
                }
            }
            return percent
        }
    }
}
