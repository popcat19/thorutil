package dev.popcat19.thorutil.pmd

import android.os.SystemClock
import android.view.KeyEvent as AndroidKeyEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.PinMode
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog

// Canonical PMD numeric tokens: stroke, spacing, radius, font.
object PmdDimen {
    val stroke0xs: Dp = 2.dp
    val space0sm: Dp = 4.dp
    val space0md: Dp = 8.dp
    val space0lg: Dp = 12.dp
    val space0xl: Dp = 16.dp
    // PMD v0.15 painted control height. Coarse-pointer wrappers may add hit area around this shell.
    val controlMinH: Dp = 24.dp
    val radius0md: Dp = 8.dp
    val radius0lg: Dp = 12.dp
    val radius0xl: Dp = 16.dp
    val radiusPill: Dp = 40.dp
}

internal fun pmdControlTargetSize(widthDp: Float, coarsePointer: Boolean): Int = when {
    !coarsePointer -> 24
    widthDp <= 768f -> 32
    else -> 44
}

internal val LocalPmdControlTarget = compositionLocalOf { PmdDimen.controlMinH }

internal fun Modifier.pmdControlTarget(target: Dp): Modifier = layout { measurable, constraints ->
    val shell = measurable.measure(constraints)
    val width = maxOf(shell.width, constraints.minWidth, target.roundToPx()).coerceAtMost(constraints.maxWidth)
    val height = maxOf(shell.height, constraints.minHeight, target.roundToPx()).coerceAtMost(constraints.maxHeight)
    layout(width, height) {
        shell.placeRelative((width - shell.width) / 2, (height - shell.height) / 2)
    }
}

val LocalPmdPalette = compositionLocalOf { PmdColor.generate(PmdColor.DEFAULT_HUE, dark = true) }

// Gates descendant control focusability and focus rings so exiting a bento card never leaves stale focus visuals.
val LocalPmdAllowFocus = compositionLocalOf { true }

// Signals the active bento card to re-acquire focus on its first available child after a focused
// control disables, unmounts, or loads asynchronously.
val LocalPmdCardRefocus = compositionLocalOf<(() -> Unit)?> { null }

// LIFO back-consumer registry so backing out of a focused text field or numstep exits editing without leaving the card.
class PmdSubBackRegistry {
    private val handlers = mutableListOf<() -> Boolean>()
    private val activeCount = mutableIntStateOf(0)
    private val dialogDepth = mutableIntStateOf(0)
    private var lastBackConsumedAtMs: Long = 0L

    val hasActive: Boolean
        get() = activeCount.intValue > 0

    val inDialog: Boolean
        get() = dialogDepth.intValue > 0

    fun enterDialog() {
        dialogDepth.intValue++
    }

    fun exitDialog() {
        dialogDepth.intValue = (dialogDepth.intValue - 1).coerceAtLeast(0)
    }

    fun markBackConsumed() {
        lastBackConsumedAtMs = SystemClock.uptimeMillis()
    }

    fun wasBackRecentlyConsumed(windowMs: Long = 250L): Boolean =
        SystemClock.uptimeMillis() - lastBackConsumedAtMs < windowMs

    fun push(handler: () -> Boolean) {
        handlers.remove(handler)
        handlers.add(handler)
        activeCount.intValue = handlers.size
    }

    fun remove(handler: () -> Boolean) {
        handlers.remove(handler)
        activeCount.intValue = handlers.size
    }

    fun consume(): Boolean {
        for (i in handlers.lastIndex downTo 0) {
            if (handlers[i]()) {
                markBackConsumed()
                return true
            }
        }
        return false
    }
}

val LocalPmdSubBack = compositionLocalOf<PmdSubBackRegistry?> { null }

private fun pmdTypography(p: PmdPalette): Typography = Typography(
    headlineMedium = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 27.sp,
        color = p.base06,
    ),
    titleMedium = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        color = p.base06,
    ),
    titleSmall = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base06,
    ),
    bodyLarge = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = p.base05,
    ),
    bodyMedium = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base05,
    ),
    bodySmall = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base04,
    ),
    labelLarge = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base06,
    ),
    labelMedium = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base05,
    ),
    labelSmall = TextStyle(
        fontFamily = PmdFonts.firaCode,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        color = p.base04,
    ),
)

private val PmdShapes = Shapes(
    extraSmall = RoundedCornerShape(PmdDimen.radius0md),
    small = RoundedCornerShape(PmdDimen.radius0md),
    medium = RoundedCornerShape(PmdDimen.radius0xl),
    large = RoundedCornerShape(PmdDimen.radius0xl),
    extraLarge = RoundedCornerShape(PmdDimen.radius0xl),
)

@Composable
fun PmdTheme(palette: PmdPalette, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalPmdPalette provides palette,
        LocalContentColor provides palette.base05,
    ) {
        MaterialTheme(
            colorScheme = PmdColor.toMaterialScheme(palette),
            typography = pmdTypography(palette),
            shapes = PmdShapes,
            content = content,
        )
    }
}

// Restrained bento tile header: base04 weight 500 so body metrics, bars, and active controls lead visual hierarchy.
@Composable
fun PmdCardHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val p = LocalPmdPalette.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
    ) {
        Text(
            text = title,
            color = p.base04,
            fontFamily = PmdFonts.fredoka,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke(this)
    }
}

enum class PmdTileSpan {
    FULL,
    HALF,
}

class PmdBentoGridScope {
    internal val items = mutableListOf<Pair<PmdTileSpan, @Composable () -> Unit>>()

    fun tile(span: PmdTileSpan = PmdTileSpan.FULL, content: @Composable () -> Unit) {
        items.add(span to content)
    }
}

// Inner 2-column bento grid supporting full-width (1 / -1) and paired 2-up (span 1) tiles sized to content.
@Composable
fun PmdBentoGrid(
    modifier: Modifier = Modifier,
    gap: Dp = PmdDimen.space0md,
    content: PmdBentoGridScope.() -> Unit,
) {
    val scope = PmdBentoGridScope().apply(content)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        var i = 0
        while (i < scope.items.size) {
            val (span, first) = scope.items[i]
            if (span == PmdTileSpan.HALF && i + 1 < scope.items.size && scope.items[i + 1].first == PmdTileSpan.HALF) {
                val second = scope.items[i + 1].second
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    Box(Modifier.weight(1f)) { first() }
                    Box(Modifier.weight(1f)) { second() }
                }
                i += 2
            } else {
                Box(Modifier.fillMaxWidth()) { first() }
                i += 1
            }
        }
    }
}

enum class PmdCardFocus {
    NONE,
    CARD_SELECTED,
    CARD_ACTIVE,
}

// PMD bento container: interactive cards use flat base01 fill, 16dp outer radius, resting borderless;
// uninteractable/passive cards use base00 floor fill (no surface fill) with a 2dp base01 border.
// Inactive cards dim immediately when another card holds nested focus.
@Composable
fun PmdBentoCard(
    modifier: Modifier = Modifier,
    focusState: PmdCardFocus = PmdCardFocus.NONE,
    dimmed: Boolean = false,
    passive: Boolean = false,
    shape: Shape = RoundedCornerShape(PmdDimen.radius0xl),
    onSelectCard: (() -> Unit)? = null,
    header: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPmdPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val fill = if (passive) p.base00 else p.base01
    val border = if (passive) {
        BorderStroke(PmdDimen.stroke0xs, p.base01)
    } else {
        when {
            focusState == PmdCardFocus.CARD_SELECTED -> BorderStroke(PmdDimen.stroke0xs, p.base06)
            focusState == PmdCardFocus.CARD_ACTIVE -> BorderStroke(PmdDimen.stroke0xs, p.base05)
            hovered && onSelectCard != null -> BorderStroke(PmdDimen.stroke0xs, p.base05)
            else -> null
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (dimmed) 0.48f else 1f }
            .clip(shape)
            .background(fill, shape)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .then(
                if (!passive && onSelectCard != null) {
                    Modifier
                        .focusProperties { canFocus = false }
                        .hoverable(interactionSource = interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = onSelectCard,
                        )
                } else {
                    Modifier
                }
            )
            .padding(PmdDimen.space0md),
        verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PmdDimen.space0md),
            verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            if (header != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                    content = header,
                )
            }
            content()
        }
    }
}

// PMD merged 28dp x 16dp thumbless pill toggle/checkbox.
// Unchecked: rest base00+2dp base05, hover base02+2dp base06, focus base00+2dp base07, active base02 borderless, disabled base00+base03.
// Checked: rest base06 borderless, hover/active base05 borderless, focus base07 (100x) borderless, disabled base03 borderless.
@Composable
fun PmdPillToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    externalInteraction: MutableInteractionSource? = null,
    rowFocused: Boolean = false,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = externalInteraction ?: remember { MutableInteractionSource() }
    val control = rememberPmdControlFocus(externalInteraction == null && allowFocus && enabled, onActivate = { onCheckedChange(!checked) })
    val focused = control.focused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radiusPill)

    val toggleColors = resolvePmdToggleArgb(p, checked, enabled, hovered, focused || rowFocused, pressed)
    val fill = Color(toggleColors.fill)
    val ring: Color? = toggleColors.ring?.let(::Color)

    val interactiveMod = if (externalInteraction == null) {
        Modifier
            .then(control.modifier)
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = null,
            ) { onCheckedChange(!checked) }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(interactiveMod)
            .size(width = 28.dp, height = 16.dp)
            .clip(shape)
            .background(fill, shape)
            .then(if (ring != null) Modifier.border(PmdDimen.stroke0xs, ring, shape) else Modifier),
    )
}

internal data class PmdButtonColors(val bg: Color, val fg: Color, val border: Color?)

internal fun resolvePmdButtonColors(
    p: PmdPalette,
    style: PmdButtonStyle,
    enabled: Boolean,
    selected: Boolean,
    hovered: Boolean,
    focused: Boolean,
    pressed: Boolean,
): PmdButtonColors {
    val c = resolvePmdButtonArgb(p, style, enabled, selected, hovered, focused, pressed)
    return PmdButtonColors(Color(c.bg), Color(c.fg), c.border?.let(::Color))
}

// PMD pill button with immediate hover/focus/active states and zero micro-animations.
// Selected/CTA buttons follow the 100x (base07) borderless active-focus pattern (no 4x inset border).
// Danger: rest base01/base06/+2dp base07; hover/focus/active invert to borderless base07/base00.
@Composable
fun PmdButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    style: PmdButtonStyle = PmdButtonStyle.STANDARD,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val control = rememberPmdControlFocus(allowFocus && enabled, onActivate = onClick)
    val focused = control.focused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radiusPill)
    val (bg, fg, border) = resolvePmdButtonColors(p, style, enabled, selected, hovered, focused, pressed)

    Box(
        modifier = modifier
            .then(control.modifier)
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .pmdControlTarget(LocalPmdControlTarget.current)
            .defaultMinSize(minHeight = PmdDimen.controlMinH)
            .clip(shape)
            .background(bg, shape)
            .then(if (border != null) Modifier.border(PmdDimen.stroke0xs, border, shape) else Modifier)
            .padding(PaddingValues(horizontal = PmdDimen.space0lg, vertical = PmdDimen.space0sm)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontFamily = PmdFonts.fredoka,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// PMD icon-only button (e.g. Tabler minus/plus on NumStep) sharing the exact button state matrix.
// Accepts a custom shape so joined [- value +] clusters can use 16dp outer / 8dp inward corners.
@Composable
fun PmdIconButton(
    painter: Painter,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    focusable: Boolean = true,
    style: PmdButtonStyle = PmdButtonStyle.STANDARD,
    iconSize: Dp = 14.dp,
    shape: Shape = RoundedCornerShape(PmdDimen.radiusPill),
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val control = rememberPmdControlFocus(focusable && allowFocus && enabled, onActivate = onClick)
    val focused = control.focused && allowFocus && focusable
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val (bg, fg, border) = resolvePmdButtonColors(p, style, enabled, selected, hovered, focused, pressed)

    Box(
        modifier = modifier
            .then(control.modifier)
            .focusProperties { canFocus = focusable && allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .pmdControlTarget(LocalPmdControlTarget.current)
            .defaultMinSize(minWidth = PmdDimen.controlMinH, minHeight = PmdDimen.controlMinH)
            .clip(shape)
            .background(bg, shape)
            .then(if (border != null) Modifier.border(PmdDimen.stroke0xs, border, shape) else Modifier)
            .padding(PaddingValues(horizontal = PmdDimen.space0md, vertical = PmdDimen.space0sm)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(iconSize),
        )
    }
}

// PMD status/count indicator. Non-interactive navbar labels pass surface=false so they never mimic interactive base02 buttons.
@Composable
fun PmdBadge(
    text: String,
    modifier: Modifier = Modifier,
    critical: Boolean = false,
    surface: Boolean = true,
    accent: Color? = null,
) {
    val p = LocalPmdPalette.current
    val shape = RoundedCornerShape(PmdDimen.radiusPill)
    val bg: Color? = when {
        critical -> p.base00
        surface -> p.base02
        else -> null
    }
    val fg = when {
        critical -> p.base07
        accent != null -> accent
        surface -> p.base05
        else -> p.base04
    }
    val hPad = if (critical || surface) PmdDimen.space0md else PmdDimen.space0sm
    Box(
        modifier = modifier
            .clip(shape)
            .then(if (bg != null) Modifier.background(bg, shape) else Modifier)
            .then(if (critical) Modifier.border(PmdDimen.stroke0xs, p.base07, shape) else Modifier)
            .padding(horizontal = hPad, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = PmdFonts.firaCode,
            maxLines = 1,
        )
    }
}

// PMD compact inline labeled choice: label before toggle pill, +2dp base06 focus ring on row, inner pill synced.
@Composable
fun PmdInlineChoice(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    spaceBetween: Boolean = false,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val control = rememberPmdControlFocus(allowFocus && enabled, onActivate = { onCheckedChange(!checked) })
    val focused = control.focused && allowFocus
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radius0md)
    val ring = if (enabled && focused && !pressed) p.base06 else null

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 24.dp)
            .clip(shape)
            .then(if (ring != null) Modifier.border(PmdDimen.stroke0xs, ring, shape) else Modifier)
            .then(control.modifier)
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = null,
            ) { onCheckedChange(!checked) }
            .padding(PmdDimen.space0sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (spaceBetween) Arrangement.SpaceBetween else Arrangement.spacedBy(PmdDimen.space0sm),
    ) {
        Text(
            text = label,
            color = if (enabled) p.base05 else p.base03,
            style = MaterialTheme.typography.bodySmall,
        )
        PmdPillToggle(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            externalInteraction = interaction,
            rowFocused = focused,
        )
    }
}

// PMD atomic selectable list row (base02 on base01, +2dp base05 hover / +2dp base06 focus).
@Composable
fun PmdListRow(
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val control = rememberPmdControlFocus(allowFocus && enabled, onActivate = onClick)
    val focused = control.focused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radius0md)
    val (bg, _, ring) = resolvePmdButtonColors(
        p = p,
        style = PmdButtonStyle.STANDARD,
        enabled = enabled,
        selected = false,
        hovered = hovered,
        focused = focused,
        pressed = pressed,
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg, shape)
            .then(if (ring != null) Modifier.border(PmdDimen.stroke0xs, ring, shape) else Modifier)
            .then(control.modifier)
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = PmdDimen.space0lg, vertical = PmdDimen.space0md),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, color = if (enabled) p.base06 else p.base03, style = MaterialTheme.typography.bodyLarge)
        if (subtitle != null) {
            Text(subtitle, color = if (enabled) p.base04 else p.base03, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// PMD text field: base00 fill, 2dp base02 rest, base05 hover, base06 focus, base07 editing/invalid/caret.
// Uses two-stage editing so D-pad can traverse past inputs without trapping arrows, and pressing B/Escape/Back
// exits editing back to the field shell rather than exiting the parent bento card.
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun PmdTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    isError: Boolean = false,
    enabled: Boolean = true,
    monospace: Boolean = false,
    compact: Boolean = false,
    centered: Boolean = false,
    focusableShell: Boolean = true,
    editRequest: ((canEdit: Boolean) -> Boolean)? = null,
    onEditingChange: ((editing: Boolean, restoreParentFocus: Boolean) -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val subBack = LocalPmdSubBack.current
    val ctx = LocalContext.current
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var editing by remember { mutableStateOf(false) }
    var inputHadFocus by remember { mutableStateOf(false) }
    var imeWasVisible by remember { mutableStateOf(false) }
    var imeOpenedAtMs by remember { mutableStateOf(0L) }
    var restoreShellSignal by remember { mutableIntStateOf(0) }
    val shellRequester = remember { FocusRequester() }
    val inputRequester = remember { FocusRequester() }
    val shellInteraction = remember { MutableInteractionSource() }
    val inputInteraction = remember { MutableInteractionSource() }
    val hovered = shellInteraction.collectIsHoveredAsState().value || inputInteraction.collectIsHoveredAsState().value
    val pressed = shellInteraction.collectIsPressedAsState().value
    val imeVisible = WindowInsets.isImeVisible

    fun hideIme() {
        keyboardController?.hide()
        val imm = ctx.getSystemService(InputMethodManager::class.java)
        val ok = imm?.hideSoftInputFromWindow(view.windowToken, 0)
        DiagLog.log(
            "settings",
            DiagDomain.IME,
            "textfield_hide_ime",
            mapOf("placeholder" to placeholder, "immOk" to ok, "imeVis" to imeVisible),
        )
    }

    var editorBackHandler by remember(subBack) { mutableStateOf<(() -> Boolean)?>(null) }

    fun finishEditing(restoreShell: Boolean) {
        if (!editing) return
        editorBackHandler?.let { subBack?.remove(it) }
        editorBackHandler = null
        editing = false
        inputHadFocus = false
        imeWasVisible = false
        DiagLog.log(
            "settings",
            DiagDomain.IME,
            "textfield_finish_edit",
            mapOf("placeholder" to placeholder, "restoreShell" to restoreShell),
        )
        hideIme()
        onEditingChange?.invoke(false, restoreShell)
        if (restoreShell && focusableShell && allowFocus && enabled) {
            restoreShellSignal++
        }
    }

    val finishCurrentEdit by rememberUpdatedState(::finishEditing)

    fun startEditing() {
        if (!allowFocus || !enabled || editing) return
        imeWasVisible = false
        imeOpenedAtMs = SystemClock.uptimeMillis()
        editing = true
        // Claim Back before publishing the edit or handing focus to the input.
        if (subBack != null) {
            val handler: () -> Boolean = {
                if (editing) {
                    finishCurrentEdit(true)
                    true
                } else {
                    false
                }
            }
            editorBackHandler = handler
            subBack.push(handler)
        }
        DiagLog.log(
            "settings",
            DiagDomain.IME,
            "textfield_start_edit",
            mapOf("placeholder" to placeholder, "pin" to PinMode.current(ctx.applicationContext).label),
        )
        onEditingChange?.invoke(true, false)
    }

    val control = rememberPmdControlFocus(
        allowFocus && enabled && focusableShell && !editing,
        { PmdControlAction.EDIT_FIELD },
        ::startEditing,
    )
    val editorControl = rememberPmdControlFocus(allowFocus && enabled && editing, { PmdControlAction.DONE }) {
        finishEditing(restoreShell = true)
    }

    LaunchedEffect(editRequest, allowFocus, enabled) {
        if (editRequest?.invoke(allowFocus && enabled && !editing) == true) startEditing()
    }

    LaunchedEffect(imeVisible, editing) {
        if (editing) {
            DiagLog.log(
                "settings",
                DiagDomain.IME,
                "textfield_insets",
                mapOf(
                    "placeholder" to placeholder,
                    "imeVis" to imeVisible,
                    "wasVis" to imeWasVisible,
                    "ageMs" to (SystemClock.uptimeMillis() - imeOpenedAtMs),
                ),
            )
        }
        if (!editing) {
            imeWasVisible = false
        } else if (imeVisible) {
            imeWasVisible = true
        } else if (imeWasVisible && SystemClock.uptimeMillis() - imeOpenedAtMs >= 350L) {
            finishEditing(restoreShell = true)
        }
    }

    LaunchedEffect(allowFocus, enabled) {
        if (!allowFocus || !enabled) finishEditing(restoreShell = false)
    }

    DisposableEffect(subBack) {
        onDispose {
            editorBackHandler?.let { subBack?.remove(it) }
            if (editing) hideIme()
        }
    }

    LaunchedEffect(editing) {
        if (editing && allowFocus && enabled) {
            inputHadFocus = false
            // Wait one frame so BasicTextField's canFocus=true and readOnly=false commit before requesting focus.
            withFrameNanos {}
            if (!editing || !allowFocus || !enabled) return@LaunchedEffect
            runCatching { inputRequester.requestFocus() }
            val imm = ctx.getSystemService(InputMethodManager::class.java)
            view.post {
                if (editing) {
                    keyboardController?.show()
                    imm?.restartInput(view)
                    val shown = imm?.showSoftInput(view, 0)
                    view.windowInsetsController?.show(android.view.WindowInsets.Type.ime())
                    DiagLog.log(
                        "settings",
                        DiagDomain.IME,
                        "textfield_show_ime",
                        mapOf("pass" to "initial", "immOk" to shown, "hasFocus" to view.hasFocus()),
                    )
                }
            }
            val app = ctx.applicationContext
            if (PinMode.current(app) != PinMode.OFF) {
                Bg.post {
                    val rebound = PinMode.rebindIme(app)
                    view.postDelayed({
                        if (editing) {
                            keyboardController?.show()
                            imm?.restartInput(view)
                            val shown = imm?.showSoftInput(view, 0)
                            view.windowInsetsController?.show(android.view.WindowInsets.Type.ime())
                            DiagLog.log(
                                "settings",
                                DiagDomain.IME,
                                "textfield_show_ime",
                                mapOf("pass" to "rebind", "rebound" to rebound, "immOk" to shown),
                            )
                        }
                    }, 90L)
                }
            }
        }
    }

    LaunchedEffect(restoreShellSignal) {
        if (restoreShellSignal > 0 && allowFocus && enabled && !editing) {
            withFrameNanos {}
            if (!editing && allowFocus && enabled) {
                runCatching { shellRequester.requestFocus() }
            }
        }
    }

    val shape = RoundedCornerShape(PmdDimen.radius0md)
    val inputColors = resolvePmdInputArgb(p, enabled, isError, editing, hovered, control.focused, pressed)
    val borderColor = inputColors.border?.let(::Color) ?: Color.Transparent
    val textStyle = LocalTextStyle.current.copy(
        color = Color(inputColors.fg),
        fontSize = 12.sp,
        fontWeight = if (monospace) FontWeight.Normal else FontWeight.Medium,
        fontFamily = if (monospace) PmdFonts.firaCode else PmdFonts.fredoka,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
    )
    val shellPad = if (compact) PmdDimen.space0sm else PmdDimen.space0md
    val shellAlign = if (centered) Alignment.Center else Alignment.CenterStart
    val effectiveKeyboardOptions = if (keyboardOptions.imeAction == ImeAction.Default) {
        keyboardOptions.copy(imeAction = ImeAction.Done)
    } else {
        keyboardOptions
    }

    val shellModifier = if (editing) {
        modifier
            .defaultMinSize(minHeight = PmdDimen.controlMinH)
            .clip(shape)
            .background(p.base00, shape)
            .border(PmdDimen.stroke0xs, borderColor, shape)
            .padding(shellPad)
    } else {
        modifier
            .defaultMinSize(minHeight = PmdDimen.controlMinH)
            .clip(shape)
            .background(p.base00, shape)
            .border(PmdDimen.stroke0xs, borderColor, shape)
            .then(
                if (focusableShell) {
                    Modifier
                        .focusRequester(shellRequester)
                        .then(control.modifier)
                        .focusProperties { canFocus = allowFocus && enabled }
                        .onPreviewKeyEvent { ev ->
                            if (!allowFocus || !enabled || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.ButtonA -> {
                                    if (ev.nativeKeyEvent.repeatCount == 0) startEditing()
                                    true
                                }
                                else -> false
                            }
                        }
                } else {
                    Modifier.focusProperties { canFocus = false }
                },
            )
            .hoverable(interactionSource = shellInteraction, enabled = enabled)
            .clickable(
                enabled = allowFocus && enabled,
                interactionSource = shellInteraction,
                indication = null,
            ) { startEditing() }
            .padding(shellPad)
    }

    Box(
        modifier = shellModifier,
        contentAlignment = shellAlign,
    ) {
        if (editing) {
            // Reset BringIntoViewSpec inside BasicTextField so its single-line internal text scroll
            // does not inherit the parent column's 1/3 vertical lookahead spec.
            val defaultBringIntoViewSpec = remember { object : BringIntoViewSpec {} }
            CompositionLocalProvider(LocalBringIntoViewSpec provides defaultBringIntoViewSpec) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = true,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(p.base07),
                    keyboardOptions = effectiveKeyboardOptions,
                    keyboardActions = KeyboardActions(
                        onDone = { finishEditing(restoreShell = true) },
                        onGo = { finishEditing(restoreShell = true) },
                        onSearch = { finishEditing(restoreShell = true) },
                        onSend = { finishEditing(restoreShell = true) },
                    ),
                    interactionSource = inputInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(inputRequester)
                        .then(editorControl.modifier)
                        .focusProperties { canFocus = allowFocus && enabled }
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.Escape, Key.Back, Key.ButtonB -> {
                                    subBack?.markBackConsumed()
                                    finishEditing(restoreShell = true)
                                    true
                                }
                                Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.ButtonA -> ev.nativeKeyEvent.repeatCount > 0
                                else -> false
                            }
                        }
                        .onFocusChanged { state ->
                            if (state.isFocused) {
                                inputHadFocus = true
                            } else if (inputHadFocus) {
                                finishEditing(restoreShell = false)
                            }
                        },
                    decorationBox = { inner ->
                        Box(contentAlignment = shellAlign) {
                            if (value.isEmpty() && placeholder.isNotEmpty()) {
                                Text(placeholder, color = p.base04, fontFamily = PmdFonts.fredoka, fontSize = 12.sp, maxLines = 1)
                            }
                            inner()
                        }
                    },
                )
            }
        } else {
            Text(
                text = value.ifEmpty { placeholder },
                style = textStyle.copy(
                    color = when {
                        !enabled -> p.base03
                        value.isEmpty() -> p.base04
                        else -> p.base05
                    },
                    fontFamily = if (value.isEmpty() && placeholder.isNotEmpty()) PmdFonts.fredoka else textStyle.fontFamily,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun PmdSegmentedRow(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val outer = PmdDimen.radius0xl
    val inner = PmdDimen.radius0md
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
    ) {
        items.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            val control = rememberPmdControlFocus(allowFocus && enabled, onActivate = { onSelect(idx) })
            val focused = control.focused && allowFocus
            val hovered by interaction.collectIsHoveredAsState()
            val pressed by interaction.collectIsPressedAsState()
            val shape = when {
                items.size == 1 -> RoundedCornerShape(outer)
                idx == 0 -> RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner)
                idx == items.lastIndex -> RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer)
                else -> RoundedCornerShape(inner)
            }
            val (bg, fg, border) = resolvePmdButtonColors(
                p = p,
                style = PmdButtonStyle.STANDARD,
                enabled = enabled,
                selected = selected,
                hovered = hovered,
                focused = focused,
                pressed = pressed,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = PmdDimen.controlMinH)
                    .clip(shape)
                    .background(bg, shape)
                    .then(if (border != null) Modifier.border(PmdDimen.stroke0xs, border, shape) else Modifier)
                    .then(control.modifier)
                    .focusProperties { canFocus = allowFocus && enabled }
                    .hoverable(interactionSource = interaction, enabled = enabled)
                    .clickable(
                        enabled = enabled,
                        role = Role.RadioButton,
                        interactionSource = interaction,
                        indication = null,
                        onClick = { onSelect(idx) },
                    )
                    .padding(horizontal = PmdDimen.space0md, vertical = PmdDimen.space0sm),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontFamily = PmdFonts.fredoka,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun PmdDivider(modifier: Modifier = Modifier) {
    val p = LocalPmdPalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(PmdDimen.stroke0xs)
            .clip(CircleShape)
            .background(p.base02, CircleShape),
    )
}

@Composable
fun PmdHueSwatch(color: Color, selected: Boolean, onClick: () -> Unit, label: String) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val control = rememberPmdControlFocus(allowFocus, onActivate = onClick)
    val focused = control.focused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = CircleShape
    val ring = when {
        pressed -> null
        focused -> p.base07
        hovered -> p.base05
        selected -> p.base06
        else -> null
    }
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(shape)
            .background(color, shape)
            .then(if (ring != null) Modifier.border(PmdDimen.stroke0xs, ring, shape) else Modifier)
            .then(control.modifier)
            .focusProperties { canFocus = allowFocus }
            .hoverable(interactionSource = interaction)
            .clickable(enabled = allowFocus, interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(p.base00),
            )
        }
    }
}

// PMD modal dialog shell: flat base01 container, 16dp corners, 2dp base06 focus boundary, focus enabled inside.
// Renders a unified glyph action bar (B dismiss + optional tonal X/Y/START actions) and binds gamepad
// X/Y/START/B shortcuts directly so modal actions never require scrolling to reach.
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PmdDialog(
    title: String,
    onDismissRequest: () -> Unit,
    confirmButton: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
    quickActions: List<PmdQuickAction> = emptyList(),
    dismissLabel: String = "Close",
    onDismissAction: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPmdPalette.current
    val parentSubBack = LocalPmdSubBack.current
    val focusManager = LocalFocusManager.current
    val shape = RoundedCornerShape(PmdDimen.radius0xl)
    val dialogSubBack = remember { PmdSubBackRegistry() }
    val handleDismiss = onDismissAction ?: onDismissRequest
    val contentFocusRequester = remember { FocusRequester() }
    var swallowedKey by remember { mutableIntStateOf(0) }

    DisposableEffect(parentSubBack) {
        parentSubBack?.enterDialog()
        onDispose { parentSubBack?.exitDialog() }
    }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        runCatching {
            contentFocusRequester.requestFocus()
            focusManager.moveFocus(FocusDirection.Enter)
        }
    }
    CompositionLocalProvider(
        LocalPmdAllowFocus provides true,
        LocalPmdSubBack provides dialogSubBack,
        LocalPmdFocusedControl provides null,
    ) {
        Dialog(
            onDismissRequest = {
                if (!dialogSubBack.consume() && !dialogSubBack.wasBackRecentlyConsumed()) {
                    onDismissRequest()
                }
            },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 580.dp)
                    .clip(shape)
                    .background(p.base01, shape)
                    .border(PmdDimen.stroke0xs, p.base06, shape)
                    .onPreviewKeyEvent { ev ->
                        val code = ev.nativeKeyEvent.keyCode
                        val isDown = ev.type == KeyEventType.KeyDown
                        val isUp = ev.type == KeyEventType.KeyUp
                        if (isUp && code == swallowedKey && swallowedKey != 0) {
                            swallowedKey = 0
                            return@onPreviewKeyEvent true
                        }
                        if (code == AndroidKeyEvent.KEYCODE_BUTTON_B || code == AndroidKeyEvent.KEYCODE_ESCAPE) {
                            if (isDown && ev.nativeKeyEvent.repeatCount == 0) {
                                swallowedKey = code
                                if (!dialogSubBack.consume() && !dialogSubBack.wasBackRecentlyConsumed()) {
                                    handleDismiss()
                                }
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (!dialogSubBack.hasActive && quickActions.isNotEmpty()) {
                            val glyph = when (code) {
                                AndroidKeyEvent.KEYCODE_BUTTON_X -> PromptGlyph.X
                                AndroidKeyEvent.KEYCODE_BUTTON_Y -> PromptGlyph.Y
                                AndroidKeyEvent.KEYCODE_BUTTON_START -> PromptGlyph.START
                                else -> null
                            }
                            if (glyph != null) {
                                if (isDown && ev.nativeKeyEvent.repeatCount == 0) {
                                    val act = quickActions.firstOrNull { it.glyph == glyph && it.enabled }
                                    if (act != null) {
                                        swallowedKey = code
                                        act.onTrigger()
                                    }
                                }
                                return@onPreviewKeyEvent true
                            }
                        }
                        false
                    }
                    .padding(PmdDimen.space0xl),
                verticalArrangement = Arrangement.spacedBy(PmdDimen.space0lg),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = p.base06)

                CompositionLocalProvider(LocalContentColor provides p.base05) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .focusRequester(contentFocusRequester)
                            .focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                        content = content,
                    )
                }

                if (quickActions.isNotEmpty() || (confirmButton == null && dismissButton == null)) {
                    PmdDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
                    ) {
                        PmdPromptChip(
                            glyph = PromptGlyph.B,
                            label = dismissLabel,
                            onClick = handleDismiss,
                        )
                        if (quickActions.isNotEmpty()) {
                            Spacer(Modifier.width(PmdDimen.space0sm))
                            quickActions.forEach { act ->
                                PmdPromptChip(
                                    glyph = act.glyph,
                                    label = act.label,
                                    enabled = act.enabled,
                                    style = act.style,
                                    onClick = act.onTrigger,
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        dismissButton?.invoke()
                        confirmButton?.invoke()
                    }
                }
            }
        }
    }
}
