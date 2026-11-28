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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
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

private fun pmdTypography(p: PmdPalette): Typography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 27.sp,
        color = p.base06,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        color = p.base06,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base06,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = p.base05,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base05,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base04,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base06,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base05,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        fontFamily = FontFamily.Monospace,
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
                    Modifier.clickable(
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
// Checked: rest base06, hover/active base05, focus base07, disabled base03 (all borderless).
@Composable
fun PmdPillToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    externalInteraction: MutableInteractionSource? = null,
) {
    val p = LocalPmdPalette.current
    val interaction = externalInteraction ?: remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radiusPill)

    val fill = when {
        !enabled && checked -> p.base03
        !enabled -> p.base00
        checked && focused -> p.base07
        checked && (pressed || hovered) -> p.base05
        checked -> p.base06
        pressed -> p.base02
        focused -> p.base00
        hovered -> p.base02
        else -> p.base00
    }
    val ring: Color? = when {
        !enabled && !checked -> p.base03
        !enabled -> null
        checked -> null
        pressed -> null
        focused -> p.base07
        hovered -> p.base06
        else -> p.base05
    }

    val interactiveMod = if (externalInteraction == null) {
        Modifier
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

    val pill = @Composable {
        Box(
            modifier = Modifier
                .size(width = 28.dp, height = 16.dp)
                .clip(shape)
                .background(fill, shape)
                .then(if (ring != null) Modifier.border(PmdDimen.stroke0xs, ring, shape) else Modifier),
        )
    }

    // Standalone toggles get an explicit 2dp focus/hover halo around the 28x16 pill so checked-focus
    // (base06 -> base07) and unchecked-focus remain unmistakable on gamepad/keyboard nav.
    if (externalInteraction == null) {
        val outerRing: Color? = when {
            !enabled || pressed -> null
            focused -> p.base07
            hovered -> p.base05
            else -> null
        }
        Box(
            modifier = modifier
                .clip(shape)
                .then(if (outerRing != null) Modifier.border(PmdDimen.stroke0xs, outerRing, shape) else Modifier)
                .then(interactiveMod)
                .padding(3.dp),
            contentAlignment = Alignment.Center,
        ) {
            pill()
        }
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            pill()
        }
    }
}

enum class PmdButtonStyle {
    STANDARD,
    CTA,
    DANGER,
    STEP_DOWN,
}

// PMD pill button with immediate hover/focus/active states and zero micro-animations.
// Danger: rest base01/base06/2dp base07, hover base07/base00/none, focus base00/base07/2dp base07, active base07/base00/2dp base00.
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
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radiusPill)

    val isBright = style == PmdButtonStyle.CTA || selected
    val bg = when {
        !enabled && selected -> p.base03
        !enabled -> p.base00
        style == PmdButtonStyle.DANGER && pressed -> p.base07
        style == PmdButtonStyle.DANGER && hovered -> p.base07
        style == PmdButtonStyle.DANGER && focused -> p.base00
        style == PmdButtonStyle.DANGER -> p.base01
        isBright -> p.base06
        style == PmdButtonStyle.STEP_DOWN -> p.base01
        else -> p.base02
    }
    val fg = when {
        !enabled && selected -> p.base00
        !enabled -> p.base03
        style == PmdButtonStyle.DANGER && (pressed || hovered) -> p.base00
        style == PmdButtonStyle.DANGER && focused -> p.base07
        style == PmdButtonStyle.DANGER -> p.base06
        isBright -> p.base00
        else -> p.base05
    }
    val border: Color? = when {
        !enabled && selected -> null
        !enabled -> p.base03
        style == PmdButtonStyle.DANGER && pressed -> p.base00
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
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// PMD badge pill (status pill, count badge).
@Composable
fun PmdBadge(
    text: String,
    modifier: Modifier = Modifier,
    critical: Boolean = false,
    accent: Color? = null,
) {
    val p = LocalPmdPalette.current
    val shape = RoundedCornerShape(PmdDimen.radiusPill)
    val bg = if (critical) p.base01 else p.base02
    val fg = when {
        critical -> p.base07
        accent != null -> accent
        else -> p.base05
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg, shape)
            .then(if (critical) Modifier.border(PmdDimen.stroke0xs, p.base07, shape) else Modifier)
            .padding(horizontal = PmdDimen.space0md, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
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
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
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
        fontWeight = FontWeight.Medium,
        fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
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
            .hoverable(interactionSource = interaction, enabled = enabled)
            .padding(PmdDimen.space0md),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, color = p.base04, fontSize = 12.sp, maxLines = 1)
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
    val outer = PmdDimen.radius0xl
    val inner = PmdDimen.radius0md
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
    ) {
        items.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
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
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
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
            .hoverable(interactionSource = interaction)
            .focusable(interactionSource = interaction)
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
