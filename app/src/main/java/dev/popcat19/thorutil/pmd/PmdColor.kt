package dev.popcat19.thorutil.pmd

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.popcat19.thorutil.Prefs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// Port of Project Minimalist Design (PMD) OKLCH foundation slots, composite stacks, and Base16 map.
// Source of truth: /home/popcat19/project-minimalist-design/src/ts/pmd/{variables,base16}.ts + color/oklch.ts.
object PmdColor {
    data class Slot(val l: Double, val c: Double)

    data class HuePreset(val name: String, val hue: Int)

    val presets: List<HuePreset> = listOf(
        HuePreset("Red", 30),
        HuePreset("Orange", 60),
        HuePreset("Yellow", 90),
        HuePreset("Green", 140),
        HuePreset("Cyan", 195),
        HuePreset("Blue", 260),
        HuePreset("Purple", 290),
        HuePreset("Rose", 345),
    )

    const val DEFAULT_HUE = 20

    private val DARK_100X = Slot(1.0, 0.0)
    private val DARK_88X = Slot(0.88, 0.056)
    private val DARK_80X = Slot(0.80, 0.100)
    private val DARK_64X = Slot(0.64, 0.111)
    private val DARK_8X = Slot(0.20, 0.032)
    private val DARK_4X = Slot(0.16, 0.022)

    private val LIGHT_100X = Slot(0.0, 0.0)
    private val LIGHT_88X = Slot(0.28, 0.032)
    private val LIGHT_80X = Slot(0.40, 0.032)
    private val LIGHT_64X = Slot(0.40, 0.058)
    private val LIGHT_8X = Slot(0.88, 0.056)
    private val LIGHT_4X = Slot(0.92, 0.044)
    private val LIGHT_ACCENT = Slot(0.45, 0.140)

    private fun composite(bg: Slot, fg: Slot, alpha: Double) = Slot(
        l = bg.l * (1.0 - alpha) + fg.l * alpha,
        c = bg.c * (1.0 - alpha) + fg.c * alpha,
    )

    private fun oklchToLinearRgb(l: Double, c: Double, h: Double): Triple<Double, Double, Double> {
        val rad = Math.toRadians(h)
        val a = c * cos(rad)
        val b = c * sin(rad)
        val l_ = l + 0.3963377774 * a + 0.2158037573 * b
        val m_ = l - 0.1055613458 * a - 0.0638541728 * b
        val s_ = l - 0.0894841775 * a - 1.2914855480 * b
        val l3 = l_ * l_ * l_
        val m3 = m_ * m_ * m_
        val s3 = s_ * s_ * s_
        return Triple(
            4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3,
            -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3,
            -0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3,
        )
    }

    private fun inGamut(l: Double, c: Double, h: Double): Boolean {
        val (r, g, b) = oklchToLinearRgb(l, c, h)
        return r >= -1e-9 && r <= 1.0 + 1e-9 &&
            g >= -1e-9 && g <= 1.0 + 1e-9 &&
            b >= -1e-9 && b <= 1.0 + 1e-9
    }

    private fun clampChroma(l: Double, c: Double, h: Double): Double {
        if (c <= 0.0) return 0.0
        var lo = 0.0
        var hi = 0.4
        repeat(24) {
            val mid = (lo + hi) * 0.5
            if (inGamut(l, mid, h)) lo = mid else hi = mid
        }
        return min(c, lo)
    }

    fun oklchToArgb(l: Double, c: Double, h: Double): Int {
        val normH = ((h % 360.0) + 360.0) % 360.0
        val clamped = clampChroma(l, c, normH)
        val (lr, lg, lb) = oklchToLinearRgb(l, clamped, normH)
        fun channel(v: Double): Int {
            val g = if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1.0 / 2.4) - 0.055
            return (max(0.0, min(1.0, g)) * 255.0).roundToInt()
        }
        val r = channel(lr)
        val g = channel(lg)
        val b = channel(lb)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    // Extracts perceptual OKLCH hue (0..359) from an sRGB ARGB color (e.g. Material You dynamic primary).
    // Returns null when the source color is nearly achromatic.
    fun argbToOklchHue(argb: Int): Int? {
        fun toLinear(u: Int): Double {
            val s = u / 255.0
            return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = toLinear((argb shr 16) and 0xFF)
        val g = toLinear((argb shr 8) and 0xFF)
        val b = toLinear(argb and 0xFF)

        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)

        val a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
        val bk = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
        val chroma = kotlin.math.hypot(a, bk)
        if (chroma < 0.015) return null
        val deg = Math.toDegrees(atan2(bk, a))
        return (((deg.roundToInt()) % 360) + 360) % 360
    }

    fun m3SeedHue(ctx: Context): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return runCatching {
            argbToOklchHue(ctx.getColor(android.R.color.system_accent1_200))
        }.getOrNull() ?: runCatching {
            argbToOklchHue(dynamicDarkColorScheme(ctx).primary.toArgb())
        }.getOrNull()
    }

    // Resolves the active user-configured PMD palette (M3 seed fallback + manual hue + dark/light).
    fun resolve(ctx: Context): PmdPalette {
        val inheritM3 = Prefs.pmdInheritM3Hue(ctx)
        val manualHue = Prefs.pmdHueDeg(ctx)
        val dark = Prefs.pmdDark(ctx)
        val seed = if (inheritM3) m3SeedHue(ctx) else null
        return generate(seed ?: manualHue, dark = dark)
    }

    fun generate(hue: Int, dark: Boolean = true): PmdPalette {
        val h = (((hue % 360) + 360) % 360).toDouble()
        val s100 = if (dark) DARK_100X else LIGHT_100X
        val s88 = if (dark) DARK_88X else LIGHT_88X
        val s80 = if (dark) DARK_80X else LIGHT_80X
        val s64 = if (dark) DARK_64X else LIGHT_64X
        val s8 = if (dark) DARK_8X else LIGHT_8X
        val s4 = if (dark) DARK_4X else LIGHT_4X

        val surface = composite(s8, s80, 0.12)
        val disabled = composite(s8, s88, 0.40)
        val muted = composite(s8, s80, if (dark) 0.68 else 0.84)
        val accent88 = if (dark) s88 else LIGHT_ACCENT
        val accent80 = if (dark) s80 else LIGHT_ACCENT
        val accent64 = if (dark) s64 else LIGHT_ACCENT

        fun c(slot: Slot, degOffset: Double = 0.0) = Color(oklchToArgb(slot.l, slot.c, h + degOffset))

        return PmdPalette(
            hue = h.toInt(),
            dark = dark,
            base00 = c(s4),
            base01 = c(s8),
            base02 = c(surface),
            base03 = c(disabled),
            base04 = c(s64),
            base05 = c(s80),
            base06 = c(s88),
            base07 = c(s100),
            base08 = c(accent88),
            base09 = c(accent64, 290.0),
            base0A = c(accent80),
            base0B = c(accent64),
            base0C = c(accent80, 140.0),
            base0D = c(accent80, 30.0),
            base0E = c(accent64, -30.0),
            base0F = c(muted),
        )
    }

    fun toMaterialScheme(p: PmdPalette): ColorScheme = if (p.dark) {
        darkColorScheme(
            primary = p.base06,
            onPrimary = p.base00,
            primaryContainer = p.base02,
            onPrimaryContainer = p.base06,
            secondary = p.base05,
            onSecondary = p.base00,
            secondaryContainer = p.base02,
            onSecondaryContainer = p.base06,
            tertiary = p.base04,
            onTertiary = p.base00,
            background = p.base00,
            onBackground = p.base05,
            surface = p.base01,
            onSurface = p.base05,
            surfaceVariant = p.base02,
            onSurfaceVariant = p.base04,
            surfaceContainerLowest = p.base00,
            surfaceContainerLow = p.base01,
            surfaceContainer = p.base01,
            surfaceContainerHigh = p.base02,
            surfaceContainerHighest = p.base02,
            outline = p.base03,
            outlineVariant = p.base02,
            error = p.base07,
            onError = p.base00,
            errorContainer = p.base01,
            onErrorContainer = p.base07,
        )
    } else {
        lightColorScheme(
            primary = p.base06,
            onPrimary = p.base00,
            primaryContainer = p.base02,
            onPrimaryContainer = p.base06,
            secondary = p.base05,
            onSecondary = p.base00,
            secondaryContainer = p.base02,
            onSecondaryContainer = p.base06,
            tertiary = p.base04,
            onTertiary = p.base00,
            background = p.base00,
            onBackground = p.base05,
            surface = p.base01,
            onSurface = p.base05,
            surfaceVariant = p.base02,
            onSurfaceVariant = p.base04,
            surfaceContainerLowest = p.base00,
            surfaceContainerLow = p.base01,
            surfaceContainer = p.base01,
            surfaceContainerHigh = p.base02,
            surfaceContainerHighest = p.base02,
            outline = p.base03,
            outlineVariant = p.base02,
            error = p.base07,
            onError = p.base00,
            errorContainer = p.base01,
            onErrorContainer = p.base07,
        )
    }
}

data class PmdPalette(
    val hue: Int,
    val dark: Boolean,
    val base00: Color,
    val base01: Color,
    val base02: Color,
    val base03: Color,
    val base04: Color,
    val base05: Color,
    val base06: Color,
    val base07: Color,
    val base08: Color,
    val base09: Color,
    val base0A: Color,
    val base0B: Color,
    val base0C: Color,
    val base0D: Color,
    val base0E: Color,
    val base0F: Color,
) {
    val base00Argb: Int get() = base00.toArgb()
    val base01Argb: Int get() = base01.toArgb()
    val base02Argb: Int get() = base02.toArgb()
    val base03Argb: Int get() = base03.toArgb()
    val base04Argb: Int get() = base04.toArgb()
    val base05Argb: Int get() = base05.toArgb()
    val base06Argb: Int get() = base06.toArgb()
    val base07Argb: Int get() = base07.toArgb()
    val base08Argb: Int get() = base08.toArgb()
    val base09Argb: Int get() = base09.toArgb()
    val base0AArgb: Int get() = base0A.toArgb()
    val base0BArgb: Int get() = base0B.toArgb()
    val base0CArgb: Int get() = base0C.toArgb()
    val base0DArgb: Int get() = base0D.toArgb()
    val base0EArgb: Int get() = base0E.toArgb()
    val base0FArgb: Int get() = base0F.toArgb()
}
