package dev.popcat19.thorutil.display_saturation

import android.content.Context
import android.content.SharedPreferences
import android.util.Log

// Purpose: Keep rollback, comparison and boot reapplication separate from the system's persistent factor.
internal data class SaturationState(val level: Int, val original: Int, val automatic: Boolean)

internal class SaturationControl(
    private val prefs: SharedPreferences,
    private val display: SurfaceSaturation = SurfaceSaturation(),
) {
    private var preview: SaturationState? = null
    private val target get() = prefs.getInt("target", -1)
    val automatic get() = prefs.getBoolean("auto", false) && target in 0..100

    @Synchronized
    fun inspect(): SaturationState {
        preview?.let { return it }
        val level = display.read() ?: error("Need root Shizuku or su and matching transforms on both Thor displays.")
        val original = if (level == target) prefs.getInt("original", level).takeIf { it in 0..200 } ?: level else level
        return SaturationState(level, original, automatic)
    }

    @Synchronized
    fun apply(level: Int): SaturationState {
        require(level in 0..100)
        check(preview == null)
        val before = inspect()
        display.change(before.level, level)
        prefs.edit().putInt("target", level).putInt("original", before.original).apply()
        return before.copy(level = level)
    }

    @Synchronized
    fun restore(): SaturationState {
        check(preview == null)
        val before = inspect()
        display.change(before.level, before.original)
        prefs.edit().clear().apply()
        return SaturationState(before.original, before.original, false)
    }

    fun optInLevel(current: Int): Int = when {
        current != 100 -> current
        else -> target.takeIf { it in 0..100 } ?: DEFAULT_LEVEL
    }

    @Synchronized
    fun auto(enabled: Boolean): SaturationState? {
        if (!enabled) {
            prefs.edit().putBoolean("auto", false).apply()
            return null
        }
        val current = inspect()
        check(preview == null)
        val level = optInLevel(current.level)
        require(level in 0..100)
        display.change(current.level, level)
        prefs.edit().putInt("target", level).putInt("original", current.original).putBoolean("auto", true).apply()
        return current.copy(level = level, automatic = true)
    }

    @Synchronized
    fun reapply() {
        if (!automatic || preview != null) return
        runCatching { apply(target) }.onFailure { Log.w("ThorSaturation", "Auto-apply unavailable", it) }
    }

    @Synchronized
    fun compare(held: Boolean): SaturationState {
        if (held) {
            preview?.let { return it }
            val current = inspect()
            display.change(current.level, current.original)
            preview = current
            return current
        }
        val previous = preview ?: return inspect()
        preview = null
        val live = display.read() ?: previous.original
        if (live != previous.original) return inspect()
        display.change(live, previous.level)
        return previous
    }

    companion object {
        const val DEFAULT_LEVEL = 80
        private var instance: SaturationControl? = null

        @Synchronized
        fun get(ctx: Context): SaturationControl = instance ?: SaturationControl(
            ctx.createDeviceProtectedStorageContext().getSharedPreferences("display_saturation", Context.MODE_PRIVATE),
        ).also { instance = it }
    }
}
