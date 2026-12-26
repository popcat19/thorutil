package dev.popcat19.thorutil

import android.content.Context
import dev.popcat19.thorutil.pmd.PmdColor
import dev.popcat19.thorutil.pmd.PmdPalette

// Purpose: Resolve the saved theme (Material You seed or manual hue, dark or light) to a PMD palette.
object ThemePalette {
    fun resolve(ctx: Context): PmdPalette {
        val seed = if (Prefs.pmdInheritM3Hue(ctx)) PmdColor.m3SeedHue(ctx) else null
        return PmdColor.generate(seed ?: Prefs.pmdHueDeg(ctx), dark = Prefs.pmdDark(ctx))
    }
}
