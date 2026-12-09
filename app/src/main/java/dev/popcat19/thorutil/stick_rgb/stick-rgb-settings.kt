package dev.popcat19.thorutil.stick_rgb

import android.content.Context
import android.provider.Settings
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Priv
import java.math.BigDecimal

internal enum class StickSide(val label: String) { LEFT("Left"), RIGHT("Right") }

internal data class StickMask(val left: Boolean, val right: Boolean) {
    val any: Boolean get() = left || right

    fun enabled(side: StickSide): Boolean = if (side == StickSide.LEFT) left else right

    fun with(side: StickSide, enabled: Boolean): StickMask =
        if (side == StickSide.LEFT) copy(left = enabled) else copy(right = enabled)

    fun encode(): String = "${if (left) 1 else 0},${if (right) 1 else 0}"

    companion object {
        val OFF = StickMask(false, false)
        val BOTH = StickMask(true, true)

        fun decode(raw: String?): StickMask? = when (raw) {
            "0,0" -> OFF
            "1,0" -> StickMask(true, false)
            "0,1" -> StickMask(false, true)
            "1,1" -> BOTH
            else -> null
        }

        fun restore(saved: String?): StickMask = decode(saved)?.takeIf { it.any } ?: BOTH
    }
}

internal data class StickColors(val left: String, val right: String) {
    fun color(side: StickSide): String = if (side == StickSide.LEFT) left else right

    fun with(side: StickSide, color: String): StickColors =
        if (side == StickSide.LEFT) copy(left = color) else copy(right = color)

    fun encode(): String = "$left,$right"

    companion object {
        private val hex = Regex("(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{8})")

        fun parse(raw: String): String? = raw.trim().removePrefix("#")
            .takeIf(hex::matches)?.let { "#${it.uppercase()}" }

        fun decode(raw: String?): StickColors? {
            val parts = raw?.split(',') ?: return null
            if (parts.size != 2 || parts.any { !it.startsWith('#') }) return null
            return StickColors(parse(parts[0]) ?: return null, parse(parts[1]) ?: return null)
        }
    }
}

internal data class StickRgbState(val mask: StickMask, val colors: StickColors, val brightness: Float) {
    companion object {
        fun decode(mask: String?, colors: String?, brightness: String?): StickRgbState? {
            val level = brightness?.toFloatOrNull()?.takeIf { it in 0f..1f } ?: return null
            return StickRgbState(StickMask.decode(mask) ?: return null, StickColors.decode(colors) ?: return null, level)
        }

        fun encodeBrightness(percent: Int): String? = if (percent in 0..100) {
            BigDecimal.valueOf(percent.toLong(), 2).stripTrailingZeros().toPlainString()
        } else null
    }
}

internal object StickRgbSettings {
    private const val ENABLE = "joystick_light_enabled"
    private const val COLOR = "joystick_led_light_picker_color"
    private const val BRIGHTNESS = "led_light_brightness_percent"
    private const val LAST_MASK = "stick_rgb_last_mask"
    val keys = listOf(ENABLE, COLOR, BRIGHTNESS)

    fun read(ctx: Context): StickRgbState? = runCatching {
        val resolver = ctx.contentResolver
        StickRgbState.decode(
            Settings.System.getString(resolver, ENABLE),
            Settings.System.getString(resolver, COLOR),
            Settings.System.getString(resolver, BRIGHTNESS),
        )
    }.getOrNull()

    fun rememberActive(ctx: Context, mask: StickMask) {
        if (!mask.any) return
        val prefs = Prefs.prefs(ctx)
        val encoded = mask.encode()
        if (prefs.getString(LAST_MASK, null) != encoded) prefs.edit().putString(LAST_MASK, encoded).apply()
    }

    fun setMaster(ctx: Context, enabled: Boolean): Boolean = changeMask(ctx) { current ->
        when {
            enabled == current.any -> current
            !enabled -> StickMask.OFF
            else -> StickMask.restore(Prefs.prefs(ctx).getString(LAST_MASK, null))
        }
    }

    fun setStick(ctx: Context, side: StickSide, enabled: Boolean): Boolean =
        changeMask(ctx) { it.with(side, enabled) }

    private fun changeMask(ctx: Context, transform: (StickMask) -> StickMask): Boolean {
        val current = read(ctx)?.mask ?: return false
        val next = transform(current)
        if (next == current) return true
        rememberActive(ctx, current)
        if (!write(ctx, ENABLE, next.encode())) return false
        rememberActive(ctx, next)
        return true
    }

    fun setColor(ctx: Context, side: StickSide, input: String): Boolean {
        val color = StickColors.parse(input) ?: return false
        val settings = read(ctx) ?: return false
        return write(ctx, COLOR, settings.colors.with(side, color).encode())
    }

    fun setBrightness(ctx: Context, percent: Int): Boolean {
        val value = StickRgbState.encodeBrightness(percent) ?: return false
        if (read(ctx) == null) return false
        return write(ctx, BRIGHTNESS, value)
    }

    private fun write(ctx: Context, key: String, value: String): Boolean {
        val result = Priv.sh("settings put system $key '$value'")
        return result.code == 0 && Settings.System.getString(ctx.contentResolver, key) == value
    }
}
