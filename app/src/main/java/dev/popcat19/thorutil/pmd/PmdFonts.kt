package dev.popcat19.thorutil.pmd

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font as PlatformFont
import android.graphics.fonts.FontFamily as PlatformFontFamily
import android.graphics.fonts.FontStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import dev.popcat19.thorutil.R
import java.util.concurrent.ConcurrentHashMap

// Canonical PMD font families: Fredoka (500 body/buttons, 600 headings/selected, 700 display/glyphs)
// and Fira Code (400 code/numeric, 600 badges/prompts).
@OptIn(ExperimentalTextApi::class)
object PmdFonts {
    val fredoka: FontFamily = FontFamily(
        Font(R.font.fredoka, weight = FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
        Font(R.font.fredoka, weight = FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
        Font(R.font.fredoka, weight = FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
        Font(R.font.fredoka, weight = FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    )

    val firaCode: FontFamily = FontFamily(
        Font(R.font.fira_code, weight = FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(R.font.fira_code, weight = FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
        Font(R.font.fira_code, weight = FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
        Font(R.font.fira_code, weight = FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    )

    private val fredokaCache = ConcurrentHashMap<Int, Typeface>()
    private val firaCache = ConcurrentHashMap<Int, Typeface>()

    fun fredokaTypeface(ctx: Context, weight: Int = 500): Typeface =
        fredokaCache.computeIfAbsent(weight) { w ->
            buildVariableTypeface(ctx, R.font.fredoka, w, "sans-serif", Typeface.DEFAULT)
        }

    fun firaCodeTypeface(ctx: Context, weight: Int = 400): Typeface =
        firaCache.computeIfAbsent(weight) { w ->
            buildVariableTypeface(ctx, R.font.fira_code, w, "monospace", Typeface.MONOSPACE)
        }

    // Fredoka[wdth,wght].ttf defaults to wght=300; Android Views need Font.Builder + fontVariationSettings
    // so wght=500/600/700 instantiate true variable-font weights instead of staying Light.
    private fun buildVariableTypeface(
        ctx: Context,
        resId: Int,
        weight: Int,
        fallbackFamily: String,
        fallback: Typeface,
    ): Typeface = runCatching {
        val style = FontStyle(weight, FontStyle.FONT_SLANT_UPRIGHT)
        val font = PlatformFont.Builder(ctx.resources, resId)
            .setWeight(weight)
            .setSlant(FontStyle.FONT_SLANT_UPRIGHT)
            .setFontVariationSettings("'wght' $weight")
            .build()
        val family = PlatformFontFamily.Builder(font).build()
        Typeface.CustomFallbackBuilder(family)
            .setSystemFallback(fallbackFamily)
            .setStyle(style)
            .build()
    }.getOrElse {
        Typeface.create(fallback, weight, false)
    }
}
