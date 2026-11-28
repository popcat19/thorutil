package dev.popcat19.thorutil

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdPillToggle

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val p = LocalPmdPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(PmdDimen.radius0md)
    val rowBg: Color? = when {
        !enabled -> null
        focused -> p.base02
        hovered -> p.base02
        else -> null
    }
    val rowOutline: Color? = when {
        !enabled || pressed -> null
        focused -> p.base07
        hovered -> p.base05
        else -> null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (rowBg != null) Modifier.background(rowBg, shape) else Modifier)
            .then(if (rowOutline != null) Modifier.border(PmdDimen.stroke0xs, rowOutline, shape) else Modifier)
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
