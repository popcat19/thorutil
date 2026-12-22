package dev.popcat19.thorutil.pmd

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Purpose: Renders ordinary, selected, and danger actions with the pinned PMD states.

internal data class PmdButtonColors(val bg: Color, val fg: Color, val border: Color?, val weight: Int)

internal fun resolvePmdButtonColors(
    p: PmdPalette,
    style: PmdButtonStyle,
    enabled: Boolean,
    selected: Boolean,
    hovered: Boolean,
    focused: Boolean,
    pressed: Boolean,
): PmdButtonColors {
    val paint = PmdControlInput(enabled, hovered, focused, pressed).action(style, selected)
    return PmdButtonColors(paint.fill.color(p), checkNotNull(paint.text).color(p), paint.outline?.color(p), paint.weight)
}

@Composable
fun PmdButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    style: PmdButtonStyle = PmdButtonStyle.STANDARD,
) {
    PmdTextAction(text, onClick, modifier, enabled, selected, style, RoundedCornerShape(PmdAtomTokens.actionRadius.dp))
}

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
    iconSize: Dp = PmdAtomTokens.actionIcon.dp,
    shape: Shape = RoundedCornerShape(PmdAtomTokens.actionRadius.dp),
) {
    PmdAction(onClick, modifier, enabled, selected, style, shape, focusable = focusable) { colors ->
        Icon(
            painter, contentDescription, tint = colors.fg,
            modifier = Modifier
                .padding(horizontal = PmdAtomTokens.actionIconOnlyInline.dp, vertical = PmdAtomTokens.actionBlock.dp)
                .size(iconSize),
        )
    }
}

@Composable
fun PmdSegmentedRow(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String? = null,
) {
    Column(modifier.fillMaxWidth().controlNest(), verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
        if (label != null) Text(label, style = MaterialTheme.typography.labelLarge)
        Segments(items, selectedIndex, enabled, onSelect)
    }
}

@Composable
private fun Segments(items: List<String>, selectedIndex: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(PmdAtomTokens.spacingCompact.dp),
    ) {
        items.forEachIndexed { index, label ->
            val shape = when {
                items.size == 1 -> RoundedCornerShape(PmdAtomTokens.joinedLeft.topLeft.dp)
                index == 0 -> PmdAtomTokens.joinedLeft.shape()
                index == items.lastIndex -> PmdAtomTokens.joinedRight.shape()
                else -> PmdAtomTokens.joinedMiddle.shape()
            }
            PmdTextAction(
                label, { onSelect(index) }, Modifier.weight(1f), enabled, index == selectedIndex,
                PmdButtonStyle.STANDARD, shape, tab = true,
            )
        }
    }
}

@Composable
private fun PmdTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    selected: Boolean,
    style: PmdButtonStyle,
    shape: Shape,
    tab: Boolean = false,
) {
    PmdAction(onClick, modifier, enabled, selected, style, shape, tab = tab) { colors ->
        Text(
            text = text,
            color = colors.fg,
            fontFamily = PmdFonts.fredoka,
            fontSize = PmdAtomTokens.actionFontSize.sp,
            fontWeight = FontWeight(colors.weight),
            lineHeight = (PmdAtomTokens.actionFontSize * PmdAtomTokens.actionLineHeight).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = (if (tab) PmdAtomTokens.actionInline else PmdAtomTokens.actionInline + PmdAtomTokens.actionLabel).dp,
                vertical = PmdAtomTokens.actionBlock.dp,
            ),
        )
    }
}

@Composable
private fun PmdAction(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    selected: Boolean,
    style: PmdButtonStyle,
    shape: Shape,
    focusable: Boolean = true,
    tab: Boolean = false,
    content: @Composable BoxScope.(PmdButtonColors) -> Unit,
) {
    val allowFocus = focusable && LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val colors = resolvePmdButtonColors(LocalPmdPalette.current, style, enabled, selected, hovered, focused && allowFocus, pressed)
    val activation = if (tab) {
        Modifier.selectable(
            selected = selected,
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.RadioButton,
            onClick = onClick,
        )
    } else {
        Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
        )
    }
    val minSize = PmdAtomTokens.actionHeight.dp
    Box(
        modifier = modifier
            .cardControl(allowFocus && enabled, onClick)
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .then(activation)
            .minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = minSize, minHeight = minSize)
                .background(colors.bg, shape)
                .then(colors.border?.let { Modifier.border(PmdAtomTokens.stroke.dp, it, shape) } ?: Modifier),
            contentAlignment = Alignment.Center,
        ) {
            content(colors)
        }
    }
}
