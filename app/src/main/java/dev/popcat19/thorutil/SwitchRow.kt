package dev.popcat19.thorutil

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.pmd.LocalPmdAllowFocus
import dev.popcat19.thorutil.pmd.LocalPmdMouseContract
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.PmdControlInput
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdMouseTokens
import dev.popcat19.thorutil.pmd.PmdPillToggle

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    if (LocalPmdMouseContract.current) {
        MouseChoiceRow(title, checked, subtitle, enabled, onCheckedChange)
        return
    }
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val rawFocused by interaction.collectIsFocusedAsState()
    val focused = rawFocused && allowFocus
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radius0md)
    // PMD labeled choice row: transparent rest/hover, +2dp inset base06 focus ring (8dp radius); inner pill shows its focused state too.
    val rowOutline: Color? = when {
        !enabled || pressed -> null
        focused -> p.base06
        else -> null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (rowOutline != null) Modifier.border(PmdDimen.stroke0xs, rowOutline, shape) else Modifier)
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = null,
            ) { onCheckedChange(!checked) }
            .padding(horizontal = PmdDimen.space0sm, vertical = PmdDimen.space0sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
    ) {
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
        ) {
            Text(title, color = if (enabled) p.base05 else p.base03, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, color = if (enabled) p.base04 else p.base03, style = MaterialTheme.typography.bodySmall)
            }
        }
        PmdPillToggle(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            externalInteraction = interaction,
        )
    }
}

@Composable
private fun MouseChoiceRow(
    title: String,
    checked: Boolean,
    subtitle: String?,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdMouseTokens.stencilRadius.dp)
    val ring = PmdControlInput(enabled, hovered, focused && allowFocus, pressed).stencil()?.color(p)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = null,
                onValueChange = onCheckedChange,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = PmdMouseTokens.stencilHeight.dp)
                .then(if (ring != null) Modifier.border(PmdMouseTokens.stroke.dp, ring, shape) else Modifier)
                .padding(PmdMouseTokens.stencilPadding.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdMouseTokens.stencilGap.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = if (enabled) p.base05 else p.base03, style = MaterialTheme.typography.bodyLarge)
                if (subtitle != null) {
                    Text(subtitle, color = if (enabled) p.base04 else p.base03, style = MaterialTheme.typography.bodySmall)
                }
            }
            PmdPillToggle(checked, onCheckedChange, enabled = enabled, externalInteraction = interaction)
        }
    }
}
