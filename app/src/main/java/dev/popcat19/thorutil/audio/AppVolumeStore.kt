package dev.popcat19.thorutil.audio

import android.content.Context
import dev.popcat19.thorutil.Prefs
import kotlin.math.pow
import kotlin.math.roundToInt

data class AppVolumeEntry(
    val percent: Int,
    val muted: Boolean = false,
) {
    val effectivePercent: Int
        get() = if (muted) 0 else percent.coerceIn(0, 100)

    val isDefault: Boolean
        get() = !muted && percent >= 100
}

// Pure persistence & math helpers for per-app volume levels (Android-free codec for unit tests).
object AppVolumeCodec {
    const val DEFAULT_PERCENT = 100
    const val HW_STEP = 10

    // Perceptual quadratic gain curve: 100% -> 1.0, 50% -> 0.25 (-12 dB), 10% -> 0.01 (-40 dB), 0% -> 0.
    fun percentToGain(percent: Int): Float {
        val clamped = percent.coerceIn(0, 100)
        if (clamped == 0) return 0f
        if (clamped == 100) return 1f
        val norm = clamped / 100f
        return norm.pow(2f).coerceIn(0f, 1f)
    }

    fun stepPercent(current: AppVolumeEntry, deltaSteps: Int, stepSize: Int = HW_STEP): AppVolumeEntry {
        val base = current.effectivePercent
        val next = (base + deltaSteps * stepSize).coerceIn(0, 100)
        return if (next == 0) {
            // Preserve last non-zero level when muting down to 0 so unmute restores cleanly.
            val remember = current.percent.takeIf { it > 0 } ?: stepSize
            AppVolumeEntry(percent = remember.coerceIn(1, 100), muted = true)
        } else {
            AppVolumeEntry(percent = next, muted = false)
        }
    }

    fun toggleMute(current: AppVolumeEntry): AppVolumeEntry = if (current.muted || current.percent == 0) {
        val restore = current.percent.takeIf { it > 0 } ?: DEFAULT_PERCENT
        AppVolumeEntry(percent = restore.coerceIn(1, 100), muted = false)
    } else {
        AppVolumeEntry(percent = current.percent.coerceIn(1, 100), muted = true)
    }

    fun setPercent(current: AppVolumeEntry, percent: Int): AppVolumeEntry {
        val clamped = percent.coerceIn(0, 100)
        return if (clamped == 0) {
            val remember = current.percent.takeIf { it > 0 } ?: DEFAULT_PERCENT
            AppVolumeEntry(percent = remember.coerceIn(1, 100), muted = true)
        } else {
            AppVolumeEntry(percent = clamped, muted = false)
        }
    }

    private val ENTRY_OBJ_RX = Regex(""""([^"\\]+)"\s*:\s*\{\s*"p"\s*:\s*(\d+)\s*,\s*"m"\s*:\s*(true|false)\s*\}""")
    private val ENTRY_NUM_RX = Regex(""""([^"\\]+)"\s*:\s*(\d+)""")

    fun decode(json: String): LinkedHashMap<String, AppVolumeEntry> {
        val out = LinkedHashMap<String, AppVolumeEntry>()
        if (json.isBlank()) return out
        for (m in ENTRY_OBJ_RX.findAll(json)) {
            val pkg = m.groupValues[1].trim()
            if (pkg.isEmpty()) continue
            val pct = m.groupValues[2].toIntOrNull()?.coerceIn(0, 100) ?: continue
            val muted = m.groupValues[3] == "true" || pct == 0
            val entry = AppVolumeEntry(
                percent = if (pct == 0) DEFAULT_PERCENT else pct,
                muted = muted,
            )
            if (!entry.isDefault) out[pkg] = entry
        }
        for (m in ENTRY_NUM_RX.findAll(json)) {
            val pkg = m.groupValues[1].trim()
            if (pkg.isEmpty() || pkg == "p" || pkg in out) continue
            val pct = m.groupValues[2].toIntOrNull()?.coerceIn(0, 100) ?: continue
            val entry = if (pct == 0) {
                AppVolumeEntry(DEFAULT_PERCENT, muted = true)
            } else {
                AppVolumeEntry(pct, muted = false)
            }
            if (!entry.isDefault) out[pkg] = entry
        }
        return out
    }

    fun encode(map: Map<String, AppVolumeEntry>): String {
        val sb = StringBuilder(64).append('{')
        var first = true
        for (pkg in map.keys.sorted()) {
            val entry = map[pkg] ?: continue
            if (entry.isDefault) continue
            val safe = pkg.filter { it != '"' && it != '\\' && it >= ' ' }
            if (safe.isEmpty()) continue
            if (!first) sb.append(',')
            first = false
            sb.append('"').append(safe).append("\":{\"p\":")
                .append(entry.percent.coerceIn(1, 100))
                .append(",\"m\":")
                .append(entry.muted)
                .append('}')
        }
        sb.append('}')
        return sb.toString()
    }

    fun formatBadge(entry: AppVolumeEntry?, playing: Boolean): String? {
        val effective = entry?.effectivePercent ?: DEFAULT_PERCENT
        return when {
            entry != null && entry.muted -> "MUTE"
            effective < 100 -> if (playing) "♪ $effective%" else "$effective%"
            playing -> "♪"
            else -> null
        }
    }

    fun snapPercent(raw: Float, step: Int = 5): Int =
        ((raw / step).roundToInt() * step).coerceIn(0, 100)
}

object AppVolumeStore {
    private val lock = Any()
    private var cache: LinkedHashMap<String, AppVolumeEntry>? = null

    private fun mapLocked(ctx: Context): LinkedHashMap<String, AppVolumeEntry> {
        cache?.let { return it }
        return AppVolumeCodec.decode(Prefs.appVolumeLevels(ctx)).also { cache = it }
    }

    fun reload(ctx: Context): Map<String, AppVolumeEntry> = synchronized(lock) {
        val fresh = AppVolumeCodec.decode(Prefs.appVolumeLevels(ctx))
        cache = fresh
        LinkedHashMap(fresh)
    }

    fun all(ctx: Context): Map<String, AppVolumeEntry> = synchronized(lock) {
        LinkedHashMap(mapLocked(ctx))
    }

    fun get(ctx: Context, pkg: String): AppVolumeEntry = synchronized(lock) {
        mapLocked(ctx)[pkg] ?: AppVolumeEntry(AppVolumeCodec.DEFAULT_PERCENT, muted = false)
    }

    fun getOrNull(ctx: Context, pkg: String): AppVolumeEntry? = synchronized(lock) {
        mapLocked(ctx)[pkg]
    }

    fun put(ctx: Context, pkg: String, entry: AppVolumeEntry): AppVolumeEntry = synchronized(lock) {
        val m = mapLocked(ctx)
        if (entry.isDefault) m.remove(pkg) else m[pkg] = entry
        Prefs.setAppVolumeLevels(ctx, AppVolumeCodec.encode(m))
        if (entry.isDefault) AppVolumeEntry(AppVolumeCodec.DEFAULT_PERCENT, muted = false) else entry
    }

    fun reset(ctx: Context, pkg: String) = synchronized(lock) {
        val m = mapLocked(ctx)
        if (m.remove(pkg) != null) {
            Prefs.setAppVolumeLevels(ctx, AppVolumeCodec.encode(m))
        }
    }

    fun resetAll(ctx: Context) = synchronized(lock) {
        val m = mapLocked(ctx)
        if (m.isNotEmpty()) {
            m.clear()
            Prefs.setAppVolumeLevels(ctx, "{}")
        }
    }
}
