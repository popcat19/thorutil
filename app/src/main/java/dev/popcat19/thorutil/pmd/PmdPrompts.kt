package dev.popcat19.thorutil.pmd

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

enum class PmdButtonStyle {
    STANDARD,
    CTA,
    DANGER,
    STEP_DOWN,
}

enum class PromptGlyph(
    val label: String,
    val face: Boolean,
) {
    A("A", true),
    B("B", true),
    X("X", true),
    Y("Y", true),
    L1R1("L1/R1", false),
    DPAD("D-pad", false),
    START("Start", false),
    SELECT("Select", false),
    L2L3("L2", false),
    R2R3("R2", false),
    VOL("Vol", false),
}

data class PmdButtonArgb(
    val bg: Int,
    val fg: Int,
    val border: Int?,
)

data class PmdGlyphArgb(
    val bg: Int,
    val fg: Int,
)

// Single canonical PMD button state truth table shared by Compose (PmdButton, PmdIconButton,
// PmdPromptChip) and Android Views (PmdPrompts, LauncherActivity, RecentsViews).
// Danger rest: base01/base06 + 2dp base07; hover/focus/selected invert to borderless base07/base00;
// press resolves to base06/base00. Selected/CTA follow the borderless bright-accent pattern.
fun resolvePmdButtonArgb(
    p: PmdPalette,
    style: PmdButtonStyle,
    enabled: Boolean,
    selected: Boolean,
    hovered: Boolean,
    focused: Boolean,
    pressed: Boolean,
): PmdButtonArgb {
    val isBright = style == PmdButtonStyle.CTA || (style != PmdButtonStyle.DANGER && selected)
    val dangerActive = style == PmdButtonStyle.DANGER && (selected || pressed || hovered || focused)
    val bg = when {
        !enabled && selected -> p.base03Argb
        !enabled -> p.base00Argb
        style == PmdButtonStyle.DANGER && pressed -> p.base06Argb
        dangerActive -> p.base07Argb
        style == PmdButtonStyle.DANGER -> p.base01Argb
        isBright && pressed -> p.base06Argb
        isBright && focused -> p.base07Argb
        isBright && hovered -> p.base05Argb
        isBright -> p.base06Argb
        style == PmdButtonStyle.STEP_DOWN -> p.base01Argb
        else -> p.base02Argb
    }
    val fg = when {
        !enabled && selected -> p.base00Argb
        !enabled -> p.base03Argb
        dangerActive -> p.base00Argb
        style == PmdButtonStyle.DANGER -> p.base06Argb
        isBright -> p.base00Argb
        else -> p.base05Argb
    }
    val border: Int? = when {
        !enabled && selected -> null
        !enabled -> p.base03Argb
        style == PmdButtonStyle.DANGER && dangerActive -> null
        style == PmdButtonStyle.DANGER -> p.base07Argb
        isBright || pressed -> null
        focused -> p.base06Argb
        hovered -> p.base05Argb
        else -> null
    }
    return PmdButtonArgb(bg, fg, border)
}

// Single canonical glyph-badge color resolver for both Compose PmdPromptChip and View prompt chips.
fun resolvePmdPromptGlyphArgb(
    p: PmdPalette,
    face: Boolean,
    interactable: Boolean,
    style: PmdButtonStyle,
    enabled: Boolean,
    selected: Boolean,
    hovered: Boolean,
    focused: Boolean,
    pressed: Boolean,
): PmdGlyphArgb {
    val surface = if (interactable) {
        resolvePmdButtonArgb(p, style, enabled, selected, hovered, focused, pressed)
    } else {
        null
    }
    val dangerActive = style == PmdButtonStyle.DANGER && (selected || hovered || focused || pressed)
    val inverted = interactable && enabled && (
        style == PmdButtonStyle.CTA ||
            (style != PmdButtonStyle.DANGER && selected) ||
            dangerActive
        )
    val dangerRest = interactable && enabled && style == PmdButtonStyle.DANGER && !dangerActive

    val bg = when {
        !interactable && face -> p.base04Argb
        !interactable -> p.base02Argb
        !enabled && face -> p.base03Argb
        !enabled -> p.base01Argb
        inverted -> p.base00Argb
        dangerRest -> p.base07Argb
        face -> p.base06Argb
        else -> p.base01Argb
    }
    val fg = when {
        !interactable && face -> p.base00Argb
        !interactable -> p.base04Argb
        !enabled && face -> p.base00Argb
        !enabled -> p.base03Argb
        inverted -> surface?.bg ?: p.base06Argb
        dangerRest -> p.base00Argb
        face -> p.base00Argb
        else -> p.base06Argb
    }
    return PmdGlyphArgb(bg, fg)
}

// Unified View-side prompt descriptor (clickable when onClick != null; passive hint otherwise).
data class PmdPromptItem(
    val glyph: PromptGlyph,
    val label: String,
    val enabled: Boolean = true,
    val style: PmdButtonStyle = PmdButtonStyle.STANDARD,
    val selected: Boolean = false,
    val onClick: (() -> Unit)? = null,
)

// Shared PMD Android View builders for prompt chips, glyph badges, dividers, and button drawables.
object PmdPrompts {
    fun View.noFocus() {
        isFocusable = false
        isFocusableInTouchMode = false
        defaultFocusHighlightEnabled = false
    }

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    fun radiiAll(r: Float): FloatArray = floatArrayOf(r, r, r, r, r, r, r, r)

    fun solidRect(
        color: Int,
        radii: FloatArray,
        strokePx: Int = 0,
        strokeColor: Int = 0,
    ): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadii = radii
        if (strokePx > 0) setStroke(strokePx, strokeColor)
    }

    private fun drawableFor(colors: PmdButtonArgb, radii: FloatArray, strokePx: Int): GradientDrawable =
        solidRect(
            color = colors.bg,
            radii = radii,
            strokePx = if (colors.border != null) strokePx else 0,
            strokeColor = colors.border ?: 0,
        )

    fun buttonBackground(
        pmd: PmdPalette,
        style: PmdButtonStyle,
        radii: FloatArray,
        strokePx: Int,
        enabled: Boolean = true,
        selected: Boolean = false,
    ): Drawable {
        if (!enabled) {
            return drawableFor(
                resolvePmdButtonArgb(pmd, style, enabled = false, selected = selected, hovered = false, focused = false, pressed = false),
                radii,
                strokePx,
            )
        }
        val pressed = drawableFor(
            resolvePmdButtonArgb(pmd, style, enabled = true, selected = selected, hovered = false, focused = false, pressed = true),
            radii,
            strokePx,
        )
        val hovered = drawableFor(
            resolvePmdButtonArgb(pmd, style, enabled = true, selected = selected, hovered = true, focused = false, pressed = false),
            radii,
            strokePx,
        )
        val rest = drawableFor(
            resolvePmdButtonArgb(pmd, style, enabled = true, selected = selected, hovered = false, focused = false, pressed = false),
            radii,
            strokePx,
        )
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(android.R.attr.state_hovered), hovered)
            addState(intArrayOf(), rest)
        }
    }

    fun buttonTextColor(
        pmd: PmdPalette,
        style: PmdButtonStyle,
        enabled: Boolean = true,
        selected: Boolean = false,
    ): ColorStateList {
        val rest = resolvePmdButtonArgb(pmd, style, enabled, selected, hovered = false, focused = false, pressed = false).fg
        if (!enabled) return ColorStateList.valueOf(rest)
        val pressed = resolvePmdButtonArgb(pmd, style, true, selected, hovered = false, focused = false, pressed = true).fg
        val hovered = resolvePmdButtonArgb(pmd, style, true, selected, hovered = true, focused = false, pressed = false).fg
        return ColorStateList(
            arrayOf(
                intArrayOf(android.R.attr.state_pressed),
                intArrayOf(android.R.attr.state_hovered),
                intArrayOf(),
            ),
            intArrayOf(pressed, hovered, rest),
        )
    }

    fun buildGlyphBadge(
        ctx: Context,
        glyph: PromptGlyph,
        pmd: PmdPalette,
        compact: Boolean = false,
        interactable: Boolean = true,
        style: PmdButtonStyle = PmdButtonStyle.STANDARD,
        enabled: Boolean = true,
        selected: Boolean = false,
    ): TextView {
        val size = dp(ctx, if (compact) 17 else 18)
        val restColors = resolvePmdPromptGlyphArgb(
            p = pmd,
            face = glyph.face,
            interactable = interactable,
            style = style,
            enabled = enabled,
            selected = selected,
            hovered = false,
            focused = false,
            pressed = false,
        )
        val pillR = dp(ctx, 999).toFloat()

        fun badgeDrawable(c: PmdGlyphArgb): GradientDrawable = GradientDrawable().apply {
            if (glyph.face) {
                shape = GradientDrawable.OVAL
            } else {
                cornerRadius = pillR
            }
            setColor(c.bg)
        }

        val bgDrawable: Drawable = if (interactable && enabled && style == PmdButtonStyle.DANGER && !selected) {
            val pressC = resolvePmdPromptGlyphArgb(pmd, glyph.face, true, style, true, false, hovered = false, focused = false, pressed = true)
            val hoverC = resolvePmdPromptGlyphArgb(pmd, glyph.face, true, style, true, false, hovered = true, focused = false, pressed = false)
            StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), badgeDrawable(pressC))
                addState(intArrayOf(android.R.attr.state_hovered), badgeDrawable(hoverC))
                addState(intArrayOf(), badgeDrawable(restColors))
            }
        } else {
            badgeDrawable(restColors)
        }

        val fgList: ColorStateList = if (interactable && enabled && style == PmdButtonStyle.DANGER && !selected) {
            val pressFg = resolvePmdPromptGlyphArgb(pmd, glyph.face, true, style, true, false, hovered = false, focused = false, pressed = true).fg
            val hoverFg = resolvePmdPromptGlyphArgb(pmd, glyph.face, true, style, true, false, hovered = true, focused = false, pressed = false).fg
            ColorStateList(
                arrayOf(
                    intArrayOf(android.R.attr.state_pressed),
                    intArrayOf(android.R.attr.state_hovered),
                    intArrayOf(),
                ),
                intArrayOf(pressFg, hoverFg, restColors.fg),
            )
        } else {
            ColorStateList.valueOf(restColors.fg)
        }

        return TextView(ctx).apply {
            text = glyph.label
            gravity = Gravity.CENTER
            includeFontPadding = false
            typeface = PmdFonts.fredokaTypeface(ctx, 700)
            setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                if (glyph.face) (if (compact) 9.5f else 10f) else (if (compact) 9f else 10f),
            )
            setTextColor(fgList)
            background = bgDrawable
            isDuplicateParentStateEnabled = interactable && enabled
            noFocus()
            if (glyph.face) {
                layoutParams = LinearLayout.LayoutParams(size, size)
            } else {
                val hPad = dp(ctx, if (compact) 5 else 6)
                setPadding(hPad, 0, hPad, 0)
                minWidth = size
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    size,
                )
            }
        }
    }

    // View twin of Compose PmdPromptChip: interactable items render as canonical PMD pill buttons;
    // passive hints (onClick == null) stay surfaceless so interactability reads consistently.
    fun buildPromptChip(
        ctx: Context,
        item: PmdPromptItem,
        pmd: PmdPalette,
    ): LinearLayout {
        val interactable = item.onClick != null
        val clickable = interactable && item.enabled
        val strokePx = dp(ctx, 2)
        val pillRadii = radiiAll(dp(ctx, 999).toFloat())
        val hPad = dp(ctx, if (interactable) 10 else 6)
        val vPad = dp(ctx, 4)

        val labelColors = if (interactable) {
            buttonTextColor(pmd, item.style, enabled = item.enabled, selected = item.selected)
        } else {
            ColorStateList.valueOf(pmd.base04Argb)
        }

        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            noFocus()
            minimumHeight = dp(ctx, 32)
            setPadding(hPad, vPad, hPad, vPad)
            if (interactable) {
                background = buttonBackground(
                    pmd = pmd,
                    style = item.style,
                    radii = pillRadii,
                    strokePx = strokePx,
                    enabled = item.enabled,
                    selected = item.selected,
                )
            }
            isEnabled = clickable
            if (clickable) {
                setOnClickListener { item.onClick?.invoke() }
            }
            addView(
                buildGlyphBadge(
                    ctx = ctx,
                    glyph = item.glyph,
                    pmd = pmd,
                    interactable = interactable,
                    style = item.style,
                    enabled = item.enabled,
                    selected = item.selected,
                ),
            )
            addView(
                TextView(ctx).apply {
                    text = item.label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(labelColors)
                    typeface = PmdFonts.fredokaTypeface(ctx, 500)
                    maxLines = 1
                    isDuplicateParentStateEnabled = clickable
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { marginStart = dp(ctx, 5) }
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
        val thicknessPx = dp(ctx, thicknessDp).coerceAtLeast(1)
        val capsule = thicknessDp >= 2
        return View(ctx).apply {
            noFocus()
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
) : HorizontalScrollView(ctx) {
    private val row = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = false
        isFocusableInTouchMode = false
        defaultFocusHighlightEnabled = false
    }

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        isFillViewport = true
        isFocusable = false
        isFocusableInTouchMode = false
        defaultFocusHighlightEnabled = false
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

    fun addPrompt(item: PmdPromptItem, pmd: PmdPalette, startGapPx: Int = hGapPx) {
        addPromptView(PmdPrompts.buildPromptChip(context, item, pmd), startGapPx)
    }

    fun addDivider(pmd: PmdPalette, heightDp: Int = 18) {
        val gap = PmdPrompts.dp(context, 4)
        val sep = PmdPrompts.buildSeparator(
            ctx = context,
            palette = pmd,
            vertical = true,
            thicknessDp = 2,
            lengthPx = PmdPrompts.dp(context, heightDp),
        )
        (sep.layoutParams as LinearLayout.LayoutParams).apply {
            marginStart = gap
            marginEnd = gap
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(sep)
    }
}

// Reusable two-zone PMD bottom glyph bar (scrollable focused actions | divider | pinned global actions)
// shared by Home (LauncherActivity) and Recents (RecentsOverlay).
class PmdPromptFooterBar(
    ctx: Context,
    pmd: PmdPalette,
    private val cardSurface: Boolean,
) : LinearLayout(ctx) {
    private val focusedRow = PromptRowBar(ctx, PmdPrompts.dp(ctx, 6)).apply {
        layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    private val divider = PmdPrompts.buildSeparator(
        ctx = ctx,
        palette = pmd,
        vertical = true,
        thicknessDp = 2,
        lengthPx = PmdPrompts.dp(ctx, 20),
    ).apply {
        (layoutParams as LayoutParams).apply {
            marginStart = PmdPrompts.dp(ctx, 8)
            marginEnd = PmdPrompts.dp(ctx, 8)
            gravity = Gravity.CENTER_VERTICAL
        }
    }
    private val globalRow = LinearLayout(ctx).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = false
        isFocusableInTouchMode = false
        defaultFocusHighlightEnabled = false
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = false
        isFocusableInTouchMode = false
        defaultFocusHighlightEnabled = false
        if (cardSurface) {
            setPadding(
                PmdPrompts.dp(ctx, 12),
                PmdPrompts.dp(ctx, 4),
                PmdPrompts.dp(ctx, 12),
                PmdPrompts.dp(ctx, 4),
            )
        }
        addView(focusedRow)
        addView(divider)
        addView(globalRow)
        applyTheme(pmd)
    }

    fun applyTheme(pmd: PmdPalette) {
        if (cardSurface) {
            background = PmdPrompts.solidRect(
                color = pmd.base01Argb,
                radii = PmdPrompts.radiiAll(PmdPrompts.dp(context, 16).toFloat()),
            )
        }
        divider.background = GradientDrawable().apply {
            setColor(pmd.base02Argb)
            cornerRadius = PmdPrompts.dp(context, 2).toFloat()
        }
    }

    fun render(
        pmd: PmdPalette,
        leadingViews: List<View> = emptyList(),
        focusedNav: List<PmdPromptItem> = emptyList(),
        focusedActions: List<PmdPromptItem> = emptyList(),
        global: List<PmdPromptItem> = emptyList(),
    ) {
        focusedRow.clearPrompts()
        leadingViews.forEachIndexed { idx, v ->
            focusedRow.addPromptView(v, startGapPx = if (idx == 0) 0 else PmdPrompts.dp(context, 6))
        }
        for (item in focusedNav) {
            focusedRow.addPrompt(item, pmd)
        }
        if (focusedNav.isNotEmpty() && focusedActions.isNotEmpty()) {
            focusedRow.addDivider(pmd)
        }
        for (item in focusedActions) {
            focusedRow.addPrompt(item, pmd)
        }

        val showGlobal = global.isNotEmpty()
        divider.visibility = if (showGlobal) View.VISIBLE else View.GONE
        globalRow.visibility = if (showGlobal) View.VISIBLE else View.GONE
        globalRow.removeAllViews()
        val gap = PmdPrompts.dp(context, 6)
        global.forEachIndexed { idx, item ->
            val chip = PmdPrompts.buildPromptChip(context, item, pmd)
            if (idx > 0) {
                chip.layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = gap }
            }
            globalRow.addView(chip)
        }
    }
}
