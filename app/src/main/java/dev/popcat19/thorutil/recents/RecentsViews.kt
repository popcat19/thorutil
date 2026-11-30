package dev.popcat19.thorutil.recents

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.pmd.PmdFonts
import dev.popcat19.thorutil.pmd.PmdPalette

internal data class RecentsTabViews(
    val container: LinearLayout,
    val label: TextView,
    val count: TextView,
    val lockIcon: ImageView,
)

internal data class RecentsRowHolder(
    val root: LinearLayout,
    val title: TextView,
)

// PMD Android View builders for the Recents overlay: zero micro-animations, instant press states,
// canonical OKLCH surface hierarchy, joined control clusters, and Tabler stroke iconography.
internal object RecentsViews {
    fun View.noFocus() {
        isFocusable = false
        isFocusableInTouchMode = false
        defaultFocusHighlightEnabled = false
    }

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    fun radiiAll(r: Float): FloatArray = floatArrayOf(r, r, r, r, r, r, r, r)

    fun radiiJoinedHorizontal(idx: Int, count: Int, outer: Float, inner: Float): FloatArray = when {
        count <= 1 -> radiiAll(outer)
        idx == 0 -> floatArrayOf(outer, outer, inner, inner, inner, inner, outer, outer)
        idx == count - 1 -> floatArrayOf(inner, inner, outer, outer, outer, outer, inner, inner)
        else -> radiiAll(inner)
    }

    // Corner radii for a 2-column joined action grid (handles 2x2 and 2+1 full-width bottom row).
    fun radiiGridCell(row: Int, col: Int, totalRows: Int, rowCols: Int, outer: Float, inner: Float): FloatArray {
        val topLeft = if (row == 0 && col == 0) outer else inner
        val topRight = if (row == 0 && col == rowCols - 1) outer else inner
        val botRight = if (row == totalRows - 1 && col == rowCols - 1) outer else inner
        val botLeft = if (row == totalRows - 1 && col == 0) outer else inner
        return floatArrayOf(topLeft, topLeft, topRight, topRight, botRight, botRight, botLeft, botLeft)
    }

    private fun solidRect(
        color: Int,
        radii: FloatArray,
        strokePx: Int = 0,
        strokeColor: Int = 0,
    ): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadii = radii
        if (strokePx > 0) setStroke(strokePx, strokeColor)
    }

    fun buttonBackground(
        pmd: PmdPalette,
        tone: RecentsButtonTone,
        radii: FloatArray,
        strokePx: Int,
    ): Drawable {
        if (tone == RecentsButtonTone.DISABLED) {
            return solidRect(pmd.base00Argb, radii, strokePx, pmd.base03Argb)
        }
        val pressed: Drawable
        val normal: Drawable
        when (tone) {
            RecentsButtonTone.CTA, RecentsButtonTone.ACTIVE -> {
                normal = solidRect(pmd.base06Argb, radii)
                pressed = solidRect(pmd.base05Argb, radii)
            }
            RecentsButtonTone.STANDARD -> {
                normal = solidRect(pmd.base02Argb, radii)
                pressed = solidRect(pmd.base02Argb, radii, strokePx, pmd.base05Argb)
            }
            RecentsButtonTone.DANGER -> {
                normal = solidRect(pmd.base01Argb, radii, strokePx, pmd.base07Argb)
                pressed = solidRect(pmd.base07Argb, radii)
            }
            RecentsButtonTone.CONFIRM -> {
                normal = solidRect(pmd.base07Argb, radii)
                pressed = solidRect(pmd.base06Argb, radii)
            }
            RecentsButtonTone.DISABLED -> {
                return solidRect(pmd.base00Argb, radii, strokePx, pmd.base03Argb)
            }
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    fun chipPressBackground(ctx: Context, pmd: PmdPalette): Drawable {
        val r = radiiAll(dp(ctx, 8).toFloat())
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), solidRect(pmd.base02Argb, r))
            addState(intArrayOf(), solidRect(Color.TRANSPARENT, r))
        }
    }

    fun passiveBoxBackground(ctx: Context, pmd: PmdPalette, radiusDp: Int = 12): GradientDrawable =
        solidRect(pmd.base00Argb, radiiAll(dp(ctx, radiusDp).toFloat()), dp(ctx, 2), pmd.base02Argb)

    fun buildIconCircleButton(
        ctx: Context,
        pmd: PmdPalette,
        iconRes: Int,
        sizeDp: Int,
        padDp: Int,
        desc: String,
        onClick: () -> Unit,
    ): ImageButton {
        val strokePx = dp(ctx, 2)
        val normal = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(pmd.base02Argb)
        }
        val pressed = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(pmd.base02Argb)
            setStroke(strokePx, pmd.base05Argb)
        }
        val bg = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
        return ImageButton(ctx).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(pmd.base05Argb)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = bg
            val p = dp(ctx, padDp)
            setPadding(p, p, p, p)
            contentDescription = desc
            noFocus()
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp))
        }
    }

    fun buildTabView(ctx: Context, tab: RecentsTab, onClick: () -> Unit): RecentsTabViews {
        val labelTv = TextView(ctx).apply {
            text = tab.label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            noFocus()
        }
        val countTv = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = PmdFonts.firaCodeTypeface(ctx, 600)
            maxLines = 1
            noFocus()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(ctx, 5) }
        }
        val lockIv = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_recents_lock)
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            noFocus()
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 11), dp(ctx, 11)).apply {
                marginStart = dp(ctx, 4)
            }
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = dp(ctx, 32)
            setPadding(dp(ctx, 10), dp(ctx, 5), dp(ctx, 10), dp(ctx, 5))
            noFocus()
            addView(labelTv)
            addView(countTv)
            addView(lockIv)
            setOnClickListener { onClick() }
        }
        return RecentsTabViews(row, labelTv, countTv, lockIv)
    }

    fun styleTabView(
        ctx: Context,
        pmd: PmdPalette,
        views: RecentsTabViews,
        idx: Int,
        total: Int,
        count: Int,
        selected: Boolean,
        screenLocked: Boolean,
    ) {
        val outerR = dp(ctx, 16).toFloat()
        val innerR = dp(ctx, 8).toFloat()
        val radii = radiiJoinedHorizontal(idx, total, outerR, innerR)
        val tone = if (selected) RecentsButtonTone.ACTIVE else RecentsButtonTone.STANDARD
        views.container.background = buttonBackground(pmd, tone, radii, dp(ctx, 2))
        views.label.setTextColor(if (selected) pmd.base00Argb else pmd.base05Argb)
        views.label.typeface = PmdFonts.fredokaTypeface(ctx, if (selected) 600 else 500)
        views.count.text = count.toString()
        views.count.setTextColor(if (selected) pmd.base00Argb else pmd.base04Argb)
        views.lockIcon.visibility = if (screenLocked) View.VISIBLE else View.GONE
        views.lockIcon.imageTintList = ColorStateList.valueOf(
            if (selected) pmd.base00Argb else pmd.base07Argb,
        )
    }

    private fun fgColorForTone(pmd: PmdPalette, tone: RecentsButtonTone): Int = when (tone) {
        RecentsButtonTone.CTA, RecentsButtonTone.ACTIVE, RecentsButtonTone.CONFIRM -> pmd.base00Argb
        RecentsButtonTone.DANGER -> pmd.base06Argb
        RecentsButtonTone.STANDARD -> pmd.base05Argb
        RecentsButtonTone.DISABLED -> pmd.base03Argb
    }

    private fun weightForTone(tone: RecentsButtonTone): Int = when (tone) {
        RecentsButtonTone.CTA, RecentsButtonTone.ACTIVE, RecentsButtonTone.CONFIRM -> 600
        else -> 500
    }

    // Label-left, gamepad-glyph-right button used across the dual-pane inspector (CTA, 2x2 grid, Clear pill).
    fun buildLabeledActionButton(
        ctx: Context,
        pmd: PmdPalette,
        action: RecentsAction,
        radii: FloatArray,
        minHeightDp: Int,
        useCompactLabel: Boolean = false,
        hPadDp: Int = 10,
        onClick: () -> Unit,
    ): LinearLayout {
        val fg = fgColorForTone(pmd, action.tone)
        val inverted = action.tone == RecentsButtonTone.CTA ||
            action.tone == RecentsButtonTone.ACTIVE ||
            action.tone == RecentsButtonTone.CONFIRM
        val dangerGlyph = action.tone == RecentsButtonTone.DANGER || action.tone == RecentsButtonTone.CONFIRM
        val muted = action.tone == RecentsButtonTone.DISABLED
        val isPrimary = action.id == RecentsActionId.PRIMARY

        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ctx, minHeightDp)
            setPadding(dp(ctx, hPadDp), dp(ctx, 5), dp(ctx, hPadDp), dp(ctx, 5))
            background = buttonBackground(pmd, action.tone, radii, dp(ctx, 2))
            noFocus()
            isEnabled = action.enabled
            if (action.enabled) setOnClickListener { onClick() }

            addView(
                TextView(ctx).apply {
                    text = if (useCompactLabel) action.compactLabel else action.label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isPrimary) 12.5f else 11.5f)
                    typeface = PmdFonts.fredokaTypeface(ctx, weightForTone(action.tone))
                    setTextColor(fg)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(ctx, 5)
                    }
                },
            )

            addView(
                RecentsPrompts.buildGlyphBadge(
                    ctx = ctx,
                    glyph = action.glyph,
                    compact = true,
                    palette = pmd,
                    muted = muted,
                    danger = dangerGlyph,
                    inverted = inverted,
                ),
            )
        }
    }

    // Compact glyph-left button for single-pane joined action dock and header Clear pill.
    fun buildCompactActionButton(
        ctx: Context,
        pmd: PmdPalette,
        action: RecentsAction,
        radii: FloatArray,
        minHeightDp: Int = 32,
        hPadDp: Int = 10,
        onClick: () -> Unit,
    ): LinearLayout {
        val fg = fgColorForTone(pmd, action.tone)
        val inverted = action.tone == RecentsButtonTone.CTA ||
            action.tone == RecentsButtonTone.ACTIVE ||
            action.tone == RecentsButtonTone.CONFIRM
        val dangerGlyph = action.tone == RecentsButtonTone.DANGER || action.tone == RecentsButtonTone.CONFIRM
        val muted = action.tone == RecentsButtonTone.DISABLED

        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = dp(ctx, minHeightDp)
            setPadding(dp(ctx, hPadDp), dp(ctx, 5), dp(ctx, hPadDp), dp(ctx, 5))
            background = buttonBackground(pmd, action.tone, radii, dp(ctx, 2))
            noFocus()
            isEnabled = action.enabled
            if (action.enabled) setOnClickListener { onClick() }

            addView(
                RecentsPrompts.buildGlyphBadge(
                    ctx = ctx,
                    glyph = action.glyph,
                    compact = true,
                    palette = pmd,
                    muted = muted,
                    danger = dangerGlyph,
                    inverted = inverted,
                ),
            )

            addView(
                TextView(ctx).apply {
                    text = action.compactLabel
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = PmdFonts.fredokaTypeface(ctx, weightForTone(action.tone))
                    setTextColor(fg)
                    maxLines = 1
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { marginStart = dp(ctx, 5) }
                },
            )
        }
    }

    // Passive preview header for the currently selected item inside the dual-pane inspector.
    fun buildInspectorPreview(
        ctx: Context,
        pmd: PmdPalette,
        item: RecentsItem?,
        screenLocked: Int?,
        lockedPkgs: Set<String>,
        favoritePkgs: Set<String>,
        launchTarget: Int,
    ): LinearLayout {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = passiveBoxBackground(ctx, pmd, radiusDp = 12)
            setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8))
            noFocus()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        if (item == null) {
            val emptyCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                noFocus()
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            }
            emptyCol.addView(
                TextView(ctx).apply {
                    text = "No selection"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = PmdFonts.fredokaTypeface(ctx, 600)
                    setTextColor(pmd.base04Argb)
                    noFocus()
                },
            )
            emptyCol.addView(
                TextView(ctx).apply {
                    text = "Press Y or type to search installed apps"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    typeface = PmdFonts.fredokaTypeface(ctx, 500)
                    setTextColor(pmd.base03Argb)
                    noFocus()
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(ctx, 2) }
                },
            )
            box.addView(emptyCol)
            return box
        }

        val iconView = ImageView(ctx).apply {
            if (item.icon != null) {
                setImageDrawable(item.icon)
            } else {
                setImageResource(android.R.drawable.sym_def_app_icon)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            noFocus()
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 32), dp(ctx, 32)).apply {
                marginEnd = dp(ctx, 9)
            }
        }
        box.addView(iconView)

        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        col.addView(
            TextView(ctx).apply {
                text = item.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = PmdFonts.fredokaTypeface(ctx, 600)
                setTextColor(pmd.base06Argb)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                noFocus()
            },
        )
        val meta = when (item) {
            is RecentsItem.TaskItem -> {
                val t = item.task
                val parts = ArrayList<String>(3)
                parts.add(RecentsState.screenName(t.display))
                if (t.visible) parts.add("Active")
                if (t.pkg in lockedPkgs) parts.add("Locked")
                if (screenLocked != null && t.display == screenLocked) parts.add("Screen locked")
                val c = when {
                    screenLocked != null && t.display == screenLocked -> pmd.base07Argb
                    t.visible || t.pkg in lockedPkgs -> pmd.base06Argb
                    else -> pmd.base04Argb
                }
                parts.joinToString(" · ") to c
            }
            is RecentsItem.AppItem -> {
                val parts = ArrayList<String>(3)
                parts.add("App")
                parts.add("→ ${RecentsState.screenName(launchTarget)}")
                if (item.pkg in favoritePkgs) parts.add("Fav")
                val locked = screenLocked != null && launchTarget == screenLocked
                if (locked) parts.add("Locked")
                parts.joinToString(" · ") to if (locked) pmd.base07Argb else pmd.base04Argb
            }
        }
        col.addView(
            TextView(ctx).apply {
                text = meta.first
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = PmdFonts.fredokaTypeface(ctx, 500)
                setTextColor(meta.second)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                noFocus()
            },
        )
        box.addView(col)
        return box
    }

    // Clean task/app row: icon, title + highlight, concise subtitle, quiet right status pill.
    fun buildListRow(
        ctx: Context,
        pmd: PmdPalette,
        item: RecentsItem,
        idx: Int,
        screenLocked: Int?,
        lockedPkgs: Set<String>,
        favoritePkgs: Set<String>,
        launchTarget: Int,
        onClick: () -> Unit,
    ): RecentsRowHolder {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ctx, 48)
            noFocus()
            setPadding(dp(ctx, 10), dp(ctx, 7), dp(ctx, 10), dp(ctx, 7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                if (idx > 0) topMargin = dp(ctx, 4)
            }
            setOnClickListener { onClick() }
        }

        val iconView = ImageView(ctx).apply {
            if (item.icon != null) {
                setImageDrawable(item.icon)
            } else {
                setImageResource(android.R.drawable.sym_def_app_icon)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            noFocus()
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 30), dp(ctx, 30)).apply {
                marginEnd = dp(ctx, 10)
            }
        }
        row.addView(iconView)

        val textCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            noFocus()
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(ctx, 8)
            }
        }
        val titleTv = TextView(ctx).apply {
            text = RecentsSearch.highlightLabel(item.label, item.matchIndices, pmd.base07Argb)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = PmdFonts.fredokaTypeface(ctx, 500)
            setTextColor(pmd.base05Argb)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            noFocus()
        }

        val launchTargetName = RecentsState.screenName(launchTarget)
        val (subText, subColor) = when (item) {
            is RecentsItem.TaskItem -> {
                val task = item.task
                val isAppLocked = task.pkg in lockedPkgs
                val isOnLockedScreen = screenLocked != null && task.display == screenLocked
                when {
                    isOnLockedScreen -> "Screen locked" to pmd.base07Argb
                    task.visible && isAppLocked -> "Active · Locked" to pmd.base06Argb
                    task.visible -> "Active" to pmd.base06Argb
                    isAppLocked -> "Locked" to pmd.base06Argb
                    else -> "Background" to pmd.base04Argb
                }
            }
            is RecentsItem.AppItem -> {
                val targetLocked = screenLocked != null && launchTarget == screenLocked
                if (targetLocked) {
                    "Screen locked" to pmd.base07Argb
                } else {
                    "Launch on $launchTargetName" to pmd.base04Argb
                }
            }
        }
        val subTv = TextView(ctx).apply {
            text = subText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = PmdFonts.fredokaTypeface(ctx, 500)
            setTextColor(subColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            noFocus()
        }
        textCol.addView(titleTv)
        textCol.addView(subTv)
        row.addView(textCol)

        when (item) {
            is RecentsItem.TaskItem -> {
                val task = item.task
                val isAppLocked = task.pkg in lockedPkgs
                val isOnLockedScreen = screenLocked != null && task.display == screenLocked
                if (isAppLocked) {
                    val lockBadge = ImageView(ctx).apply {
                        setImageResource(R.drawable.ic_recents_lock)
                        imageTintList = ColorStateList.valueOf(pmd.base06Argb)
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                        val p = dp(ctx, 4)
                        setPadding(p, p, p, p)
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(pmd.base01Argb)
                        }
                        noFocus()
                        layoutParams = LinearLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20)).apply {
                            marginEnd = dp(ctx, 6)
                        }
                    }
                    row.addView(lockBadge)
                }
                val tag = if (task.display == AynActions.BOTTOM) "BOT" else "TOP"
                val pillBg = when {
                    isOnLockedScreen -> pmd.base00Argb
                    task.visible -> pmd.base06Argb
                    else -> pmd.base01Argb
                }
                val pillFg = when {
                    isOnLockedScreen -> pmd.base07Argb
                    task.visible -> pmd.base00Argb
                    else -> pmd.base04Argb
                }
                row.addView(
                    TextView(ctx).apply {
                        text = tag
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                        typeface = PmdFonts.firaCodeTypeface(ctx, 600)
                        setTextColor(pillFg)
                        noFocus()
                        setPadding(dp(ctx, 7), dp(ctx, 2), dp(ctx, 7), dp(ctx, 2))
                        background = GradientDrawable().apply {
                            setColor(pillBg)
                            cornerRadius = dp(ctx, 40).toFloat()
                            if (isOnLockedScreen) setStroke(dp(ctx, 2), pmd.base07Argb)
                        }
                    },
                )
            }
            is RecentsItem.AppItem -> {
                if (item.pkg in favoritePkgs) {
                    row.addView(
                        ImageView(ctx).apply {
                            setImageResource(R.drawable.ic_recents_star_filled)
                            imageTintList = ColorStateList.valueOf(pmd.base06Argb)
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            noFocus()
                            layoutParams = LinearLayout.LayoutParams(dp(ctx, 13), dp(ctx, 13)).apply {
                                marginEnd = dp(ctx, 6)
                            }
                        },
                    )
                }
                row.addView(
                    TextView(ctx).apply {
                        text = "APP"
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                        typeface = PmdFonts.firaCodeTypeface(ctx, 600)
                        setTextColor(pmd.base04Argb)
                        noFocus()
                        setPadding(dp(ctx, 7), dp(ctx, 2), dp(ctx, 7), dp(ctx, 2))
                        background = GradientDrawable().apply {
                            setColor(pmd.base01Argb)
                            cornerRadius = dp(ctx, 40).toFloat()
                        }
                    },
                )
            }
        }

        return RecentsRowHolder(row, titleTv)
    }

    fun styleRowSelection(ctx: Context, pmd: PmdPalette, holder: RecentsRowHolder, selected: Boolean) {
        val radius = dp(ctx, 12).toFloat()
        val strokePx = dp(ctx, 2)
        val normal = GradientDrawable().apply {
            setColor(pmd.base02Argb)
            cornerRadius = radius
            if (selected) setStroke(strokePx, pmd.base06Argb)
        }
        val pressed = GradientDrawable().apply {
            setColor(pmd.base02Argb)
            cornerRadius = radius
            setStroke(strokePx, if (selected) pmd.base07Argb else pmd.base05Argb)
        }
        holder.root.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
        holder.title.setTextColor(if (selected) pmd.base06Argb else pmd.base05Argb)
        holder.title.typeface = PmdFonts.fredokaTypeface(ctx, if (selected) 600 else 500)
    }
}
