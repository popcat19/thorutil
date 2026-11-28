package dev.popcat19.thorutil.pmd

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Canonical PMD numeric tokens: stroke, spacing, radius, font.
object PmdDimen {
    val stroke0xs: Dp = 2.dp
    val space0sm: Dp = 4.dp
    val space0md: Dp = 8.dp
    val space0lg: Dp = 12.dp
    val space0xl: Dp = 16.dp
    val controlMinH: Dp = 28.dp
    val radius0md: Dp = 8.dp
    val radius0lg: Dp = 12.dp
    val radius0xl: Dp = 16.dp
    val radiusPill: Dp = 40.dp
}

val LocalPmdPalette = compositionLocalOf { PmdColor.generate(PmdColor.DEFAULT_HUE, dark = true) }

// Gates descendant control focusability and focus rings so exiting a bento card never leaves stale focus visuals.
val LocalPmdAllowFocus = compositionLocalOf { true }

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

enum class PmdCardFocus {
    NONE,
    CARD_SELECTED,
    CARD_ACTIVE,
}

// PMD bento container: flat base01 fill, 16dp outer radius, 8dp outer padding + 8dp nested body (16dp text inset).
// No shadows, no gradients, resting borderless; critical/focus rings strictly 2dp inset.
@Composable
fun PmdBentoCard(
    modifier: Modifier = Modifier,
    focusState: PmdCardFocus = PmdCardFocus.NONE,
    onSelectCard: (() -> Unit)? = null,
    header: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPmdPalette.current
    val shape = RoundedCornerShape(PmdDimen.radius0xl)
    val border = when (focusState) {
        PmdCardFocus.CARD_SELECTED -> BorderStroke(PmdDimen.stroke0xs, p.base06)
        PmdCardFocus.CARD_ACTIVE -> BorderStroke(PmdDimen.stroke0xs, p.base05)
        PmdCardFocus.NONE -> null
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.base01, shape)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .then(
                if (onSelectCard != null) {
                    Modifier
                        .focusProperties { canFocus = false }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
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
// Checked: rest base06 borderless, hover/active base05 borderless, focus base07+2dp inset base00, disabled base03 borderless.
@Composable
fun PmdPillToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    externalInteraction: MutableInteractionSource? = null,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = externalInteraction ?: remember { MutableInteractionSource() }
    val rawFocused by interaction.collectIsFocusedAsState()
    val focused = rawFocused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radiusPill)

    val fill = when {
        !enabled && checked -> p.base03
        !enabled -> p.base00
        checked && (pressed || hovered) -> p.base05
        checked && focused -> p.base07
        checked -> p.base06
        pressed -> p.base02
        focused -> p.base00
        hovered -> p.base02
        else -> p.base00
    }
    val ring: Color? = when {
        !enabled && !checked -> p.base03
        !enabled -> null
        pressed -> null
        checked && focused -> p.base00
        checked -> null
        focused -> p.base07
        hovered -> p.base06
        else -> p.base05
    }

    val interactiveMod = if (externalInteraction == null) {
        Modifier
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

enum class PmdButtonStyle {
    STANDARD,
    CTA,
    DANGER,
    STEP_DOWN,
}

// PMD pill button with immediate hover/focus/active states and zero micro-animations.
// Danger: rest base01/base06/+2dp base07, hover base07/base00 borderless, focus base07/base00/+2dp base00, active base07/base00 borderless.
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
    val rawFocused by interaction.collectIsFocusedAsState()
    val focused = rawFocused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radiusPill)

    val isBright = style == PmdButtonStyle.CTA || selected
    val dangerActive = style == PmdButtonStyle.DANGER && (pressed || hovered || focused)
    val bg = when {
        !enabled && selected -> p.base03
        !enabled -> p.base00
        dangerActive -> p.base07
        style == PmdButtonStyle.DANGER -> p.base01
        isBright -> p.base06
        style == PmdButtonStyle.STEP_DOWN -> p.base01
        else -> p.base02
    }
    val fg = when {
        !enabled && selected -> p.base00
        !enabled -> p.base03
        dangerActive -> p.base00
        style == PmdButtonStyle.DANGER -> p.base06
        isBright -> p.base00
        else -> p.base05
    }
    val border: Color? = when {
        !enabled && selected -> null
        !enabled -> p.base03
        style == PmdButtonStyle.DANGER && pressed -> null
        style == PmdButtonStyle.DANGER && focused -> p.base00
        style == PmdButtonStyle.DANGER && hovered -> null
        style == PmdButtonStyle.DANGER -> p.base07
        pressed -> null
        focused && isBright -> p.base00
        focused -> p.base06
        hovered && isBright -> p.base00
        hovered -> p.base05
        else -> null
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = PmdDimen.controlMinH)
            .clip(shape)
            .background(bg, shape)
            .then(if (border != null) Modifier.border(PmdDimen.stroke0xs, border, shape) else Modifier)
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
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

// PMD compact inline labeled choice (shared interaction source, +2dp base06 focus ring on row, inner pill synced).
@Composable
fun PmdInlineChoice(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val rawFocused by interaction.collectIsFocusedAsState()
    val focused = rawFocused && allowFocus
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radius0md)
    val ring = if (enabled && focused && !pressed) p.base06 else null

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 24.dp)
            .clip(shape)
            .then(if (ring != null) Modifier.border(PmdDimen.stroke0xs, ring, shape) else Modifier)
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = null,
            ) { onCheckedChange(!checked) }
            .padding(horizontal = PmdDimen.space0sm, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
    ) {
        PmdPillToggle(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            externalInteraction = interaction,
        )
        Text(
            text = label,
            color = if (enabled) p.base05 else p.base03,
            style = MaterialTheme.typography.bodySmall,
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
    val rawFocused by interaction.collectIsFocusedAsState()
    val focused = rawFocused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radius0md)
    val ring: Color? = when {
        !enabled -> p.base03
        pressed -> null
        focused -> p.base06
        hovered -> p.base05
        else -> null
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (enabled) p.base02 else p.base00, shape)
            .then(if (ring != null) Modifier.border(PmdDimen.stroke0xs, ring, shape) else Modifier)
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

// PMD text field: base00 fill, 2dp base02 rest, base05 hover, base06 focus, base07 invalid/caret, transparent active.
@Composable
fun PmdTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    isError: Boolean = false,
    enabled: Boolean = true,
    monospace: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val rawFocused by interaction.collectIsFocusedAsState()
    val focused = rawFocused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radius0md)
    val borderColor = when {
        !enabled -> p.base03
        isError -> p.base07
        pressed -> Color.Transparent
        focused -> p.base06
        hovered -> p.base05
        else -> p.base02
    }
    val textStyle = LocalTextStyle.current.copy(
        color = if (enabled) p.base05 else p.base03,
        fontSize = 12.sp,
        fontWeight = if (monospace) FontWeight.Normal else FontWeight.Medium,
        fontFamily = if (monospace) PmdFonts.firaCode else PmdFonts.fredoka,
    )
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        textStyle = textStyle,
        cursorBrush = SolidColor(p.base07),
        keyboardOptions = keyboardOptions,
        interactionSource = interaction,
        modifier = modifier
            .clip(shape)
            .background(p.base00, shape)
            .border(PmdDimen.stroke0xs, borderColor, shape)
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .padding(PmdDimen.space0md),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, color = p.base04, fontFamily = PmdFonts.fredoka, fontSize = 12.sp, maxLines = 1)
                }
                inner()
            }
        },
    )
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
            val rawFocused by interaction.collectIsFocusedAsState()
            val focused = rawFocused && allowFocus
            val hovered by interaction.collectIsHoveredAsState()
            val pressed by interaction.collectIsPressedAsState()
            val shape = when {
                items.size == 1 -> RoundedCornerShape(outer)
                idx == 0 -> RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner)
                idx == items.lastIndex -> RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer)
                else -> RoundedCornerShape(inner)
            }
            val bg = when {
                !enabled && selected -> p.base03
                !enabled -> p.base00
                selected -> p.base06
                else -> p.base02
            }
            val fg = when {
                !enabled && selected -> p.base00
                !enabled -> p.base03
                selected -> p.base00
                else -> p.base05
            }
            val border: Color? = when {
                !enabled && selected -> null
                !enabled -> p.base03
                pressed -> null
                focused && selected -> p.base00
                focused -> p.base06
                hovered && selected -> p.base00
                hovered -> p.base05
                else -> null
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = PmdDimen.controlMinH)
                    .clip(shape)
                    .background(bg, shape)
                    .then(if (border != null) Modifier.border(PmdDimen.stroke0xs, border, shape) else Modifier)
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
            .height(2.dp)
            .background(p.base02),
    )
}

@Composable
fun PmdHueSwatch(color: Color, selected: Boolean, onClick: () -> Unit, label: String) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val rawFocused by interaction.collectIsFocusedAsState()
    val focused = rawFocused && allowFocus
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
            .focusProperties { canFocus = allowFocus }
            .hoverable(interactionSource = interaction)
            .focusable(enabled = allowFocus, interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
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
@Composable
fun PmdDialog(
    title: String,
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPmdPalette.current
    val shape = RoundedCornerShape(PmdDimen.radius0xl)
    CompositionLocalProvider(LocalPmdAllowFocus provides true) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            shape = shape,
            containerColor = p.base01,
            titleContentColor = p.base06,
            textContentColor = p.base05,
            modifier = Modifier.border(PmdDimen.stroke0xs, p.base06, shape),
            title = { Text(title, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                    content = content,
                )
            },
            confirmButton = confirmButton,
            dismissButton = dismissButton,
        )
    }
}
