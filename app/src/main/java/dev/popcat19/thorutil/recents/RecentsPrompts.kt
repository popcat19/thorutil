package dev.popcat19.thorutil.recents

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import dev.popcat19.thorutil.pmd.PmdFonts
import dev.popcat19.thorutil.pmd.PmdPalette
import kotlin.math.max

enum class PromptGlyph(
    val label: String,
    val face: Boolean,
    val fillColor: Int,
    val textColor: Int,
) {
    A("A", true, 0xFFE8EEF7.toInt(), 0xFF10151D.toInt()),
    B("B", true, 0xFFE8EEF7.toInt(), 0xFF10151D.toInt()),
    X("X", true, 0xFFE8EEF7.toInt(), 0xFF10151D.toInt()),
    Y("Y", true, 0xFFE8EEF7.toInt(), 0xFF10151D.toInt()),
    L1R1("L1/R1", false, 0xFF2B3342.toInt(), 0xFFF1F5F9.toInt()),
    DPAD("D-pad", false, 0xFF2B3342.toInt(), 0xFFF1F5F9.toInt()),
    START("Start", false, 0xFF2B3342.toInt(), 0xFFF1F5F9.toInt()),
    SELECT("Select", false, 0xFF2B3342.toInt(), 0xFFF1F5F9.toInt()),
    L2L3("L2", false, 0xFF2B3342.toInt(), 0xFFF1F5F9.toInt()),
    R2R3("R2", false, 0xFF2B3342.toInt(), 0xFFF1F5F9.toInt()),
    VOL("Vol", false, 0xFF2B3342.toInt(), 0xFFF1F5F9.toInt()),
}

data class ActionPrompt(
    val glyph: PromptGlyph,
    val label: String,
    val muted: Boolean = false,
    val danger: Boolean = false,
    val accentColor: Int? = null,
)

object RecentsPrompts {
    fun buildGlyphBadge(
        ctx: Context,
        glyph: PromptGlyph,
        compact: Boolean = false,
        palette: PmdPalette? = null,
        muted: Boolean = false,
        danger: Boolean = false,
        inverted: Boolean = false,
    ): TextView {
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val size = dp(if (compact) 17 else 18)
        val fill = when {
            palette == null -> glyph.fillColor
            inverted -> palette.base00Argb
            muted && glyph.face -> palette.base03Argb
            muted -> palette.base00Argb
            danger -> palette.base07Argb
            glyph.face -> palette.base06Argb
            else -> palette.base02Argb
        }
        val fg = when {
            palette == null -> glyph.textColor
            inverted -> if (danger) palette.base07Argb else palette.base06Argb
            muted && glyph.face -> palette.base00Argb
            muted -> palette.base03Argb
            danger -> palette.base00Argb
            glyph.face -> palette.base00Argb
            else -> palette.base06Argb
        }
        return TextView(ctx).apply {
            text = glyph.label
            gravity = Gravity.CENTER
            includeFontPadding = false
            typeface = PmdFonts.fredokaTypeface(ctx, 700)
            setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                when {
                    glyph.face -> if (compact) 9.5f else 10f
                    else -> if (compact) 9f else 10f
                },
            )
            setTextColor(fg)
            isFocusable = false
            isFocusableInTouchMode = false
            if (glyph.face) {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(fill)
                }
                layoutParams = LinearLayout.LayoutParams(size, size)
            } else {
                background = GradientDrawable().apply {
                    setColor(fill)
                    cornerRadius = dp(if (palette != null) 8 else 5).toFloat()
                    if (palette == null) {
                        setStroke(max(1, dp(1)), 0x38FFFFFF)
                    } else if (muted && !inverted) {
                        setStroke(dp(2), palette.base03Argb)
                    }
                }
                val hPad = dp(if (compact) 5 else 6)
                setPadding(hPad, 0, hPad, 0)
                minWidth = size
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    size,
                )
            }
        }
    }

    fun buildPromptChip(ctx: Context, prompt: ActionPrompt, palette: PmdPalette? = null): LinearLayout {
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val isDanger = prompt.danger || (palette != null && prompt.accentColor == palette.base07Argb)
        val labelColor = when {
            palette != null && prompt.muted -> palette.base03Argb
            prompt.accentColor != null -> prompt.accentColor
            palette != null && prompt.danger -> palette.base07Argb
            palette != null -> palette.base05Argb
            else -> 0xDCE2E8F0.toInt()
        }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = false
            isFocusableInTouchMode = false
            minimumHeight = dp(26)
            setPadding(dp(4), dp(3), dp(4), dp(3))
            alpha = if (palette == null && prompt.muted) 0.45f else 1f
            addView(
                buildGlyphBadge(
                    ctx,
                    prompt.glyph,
                    palette = palette,
                    muted = prompt.muted,
                    danger = isDanger,
                ),
            )
            addView(
                TextView(ctx).apply {
                    text = prompt.label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(labelColor)
                    typeface = PmdFonts.fredokaTypeface(ctx, 500)
                    maxLines = 1
                    isFocusable = false
                    isFocusableInTouchMode = false
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { marginStart = dp(5) }
                },
            )
        }
    }
    fun buildSeparator(
        ctx: Context,
        palette: PmdPalette,
        vertical: Boolean,
        thicknessDp: Int = 2,
        lengthPx: Int = LinearLayout.LayoutParams.MATCH_PARENT,
    ): View {
        val d = ctx.resources.displayMetrics.density
        val thicknessPx = (thicknessDp * d).toInt().coerceAtLeast(1)
        val capsule = thicknessDp >= 2
        return View(ctx).apply {
            isFocusable = false
            isFocusableInTouchMode = false
            background = GradientDrawable().apply {
                setColor(palette.base02Argb)
                if (capsule) cornerRadius = thicknessPx.toFloat()
            }
            layoutParams = if (vertical) {
                LinearLayout.LayoutParams(thicknessPx, lengthPx)
            } else {
                LinearLayout.LayoutParams(lengthPx, thicknessPx)
            }
        }
    }
}

// Single-row horizontal prompt bar with horizontal scroll on overflow (no multi-row wrap).
class PromptRowBar(
    ctx: Context,
    private val hGapPx: Int,
) : android.widget.HorizontalScrollView(ctx) {
    private val row = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = false
        isFocusableInTouchMode = false
    }

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        isFillViewport = true
        isFocusable = false
        isFocusableInTouchMode = false
        addView(
            row,
            LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL,
            ),
        )
    }

    fun setRowGravity(gravity: Int) {
        row.gravity = gravity
    }

    fun clearPrompts() {
        row.removeAllViews()
        scrollTo(0, 0)
    }

    fun addPromptView(child: View, startGapPx: Int = hGapPx) {
        val lp = (child.layoutParams as? LinearLayout.LayoutParams) ?: LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        )
        lp.gravity = Gravity.CENTER_VERTICAL
        if (row.childCount > 0 && lp.marginStart == 0) {
            lp.marginStart = startGapPx
        }
        child.layoutParams = lp
        row.addView(child)
    }
}
