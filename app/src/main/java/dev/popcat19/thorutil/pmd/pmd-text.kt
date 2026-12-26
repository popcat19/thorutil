package dev.popcat19.thorutil.pmd

import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.widget.TextView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Purpose: Share one PMD type scale and badge between Compose settings and native Home and Recents views.
internal enum class PmdText(val size: Int, val weight: Int, val line: Int) {
    HEADLINE(24, 700, 27),
    TITLE(16, 600, 20),
    HEADING(12, 600, 15),
    LARGE(14, 500, 18),
    BODY(12, 500, 15);

    fun compose() = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight(weight),
        fontSize = size.sp,
        lineHeight = line.sp,
    )
}

// Callers that restyle with state pass their own weight. Color stays with the caller.
internal fun TextView.pmdText(style: PmdText, weight: Int = style.weight, tabular: Boolean = false) {
    setTextSize(TypedValue.COMPLEX_UNIT_SP, style.size.toFloat())
    typeface = PmdFonts.fredokaTypeface(context, weight)
    if (tabular) fontFeatureSettings = "tnum"
}

internal enum class PmdBadgeTone(val fill: PmdRole, val text: PmdRole, val outline: PmdRole? = null) {
    REST(PmdRole.BASE01, PmdRole.BASE05),
    ACTIVE(PmdRole.BASE06, PmdRole.BASE00),
    CRITICAL(PmdRole.BASE00, PmdRole.BASE07, PmdRole.BASE07),
}

// Matches PmdBadge, stepped down one fill because these sit on base02 rows.
internal fun TextView.pmdBadge(pmd: PmdPalette, tone: PmdBadgeTone) {
    pmdText(PmdText.BODY, tabular = true)
    setTextColor(tone.text.argb(pmd))
    maxLines = 1
    val inline = PmdPrompts.dp(context, PmdAtomTokens.spacingPair)
    val block = PmdPrompts.dp(context, PmdAtomTokens.stroke)
    setPadding(inline, block, inline, block)
    background = GradientDrawable().apply {
        setColor(tone.fill.argb(pmd))
        cornerRadius = PmdPrompts.dp(context, PmdDimen.radiusPill.value.toInt()).toFloat()
        tone.outline?.let { setStroke(PmdPrompts.dp(context, PmdAtomTokens.stroke), it.argb(pmd)) }
    }
}
