package dev.popcat19.thorutil.pmd

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Purpose: Register settings shortcuts and render press and hold prompt chips.

@Immutable
data class PmdCardSummary(
    val title: String,
    val badges: List<PmdSummaryBadge> = emptyList(),
    val peek: String,
)

@Immutable
data class PmdSummaryBadge(
    val text: String,
    val critical: Boolean = false,
)

@Immutable
data class PmdQuickAction(
    val glyph: PromptGlyph,
    val label: String,
    val enabled: Boolean = true,
    val style: PmdButtonStyle = PmdButtonStyle.STANDARD,
    val onHold: ((Boolean) -> Unit)? = null,
    val onTrigger: () -> Unit,
)

// Per-card quick-action registry bound by active expanded cards (e.g. X=Toggle, Y=Defaults/Reset, Start=Apply)
// so both gamepad face/menu keys and clickable footer glyph chips dispatch the same handlers.
class PmdQuickActionRegistry {
    private val map = mutableStateMapOf<SettingsCardId, List<PmdQuickAction>>()

    fun set(card: SettingsCardId, actions: List<PmdQuickAction>) {
        if (actions.isEmpty()) map.remove(card) else map[card] = actions
    }

    fun clear(card: SettingsCardId) {
        map.remove(card)
    }

    fun forCard(card: SettingsCardId): List<PmdQuickAction> = map[card].orEmpty()

    fun trigger(card: SettingsCardId, glyph: PromptGlyph): Boolean {
        val action = map[card]?.firstOrNull { it.glyph == glyph && it.enabled } ?: return false
        action.onTrigger()
        return true
    }
}

val LocalPmdQuickActions = compositionLocalOf<PmdQuickActionRegistry?> { null }

// Unified gamepad glyph prompt chip for the bottom bar and modal action bars.
// Every interactable chip (onClick != null) renders as a canonical PMD pill button via
// resolvePmdButtonColors (STANDARD / CTA / DANGER / DISABLED); passive hints (onClick == null)
// use an outline instead of an action fill.
@Composable
fun PmdPromptChip(
    glyph: PromptGlyph,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: PmdButtonStyle = PmdButtonStyle.STANDARD,
    selected: Boolean = false,
    onHold: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val p = LocalPmdPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pointerDown by interaction.collectIsPressedAsState()
    val chipShape = RoundedCornerShape(PmdAtomTokens.actionRadius.dp)
    val interactable = onClick != null
    val clickable = enabled && interactable
    val pressed = clickable && pointerDown
    val held = pressed || (clickable && LocalPromptPress.current?.contains(glyph) == true)
    if (held && onHold != null) {
        DisposableEffect(onHold) {
            onHold(true)
            onDispose { onHold(false) }
        }
    }
    val badge = Modifier.scale(if (held) PmdSettingsMeasures.heldBadgeScale else 1f)

    val btnColors: PmdButtonColors? = if (interactable) {
        resolvePmdButtonColors(
            p = p,
            style = style,
            enabled = enabled,
            selected = selected,
            hovered = hovered,
            focused = false,
            pressed = pressed,
        )
    } else {
        null
    }

    val chipBg: Color? = btnColors?.bg
    val chipBorder: Color? = if (interactable) btnColors?.border else p.base02
    val textColor: Color = btnColors?.fg ?: p.base04

    val glyphArgb = resolvePmdPromptGlyphArgb(
        p = p,
        face = glyph.face,
        interactable = interactable,
        style = style,
        enabled = enabled,
        selected = selected,
        hovered = hovered,
        focused = false,
        pressed = pressed,
    )
    val glyphBg = Color(glyphArgb.bg)
    val glyphFg = Color(glyphArgb.fg)

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = PmdAtomTokens.actionHeight.dp)
            .clip(chipShape)
            .then(if (chipBg != null) Modifier.background(chipBg, chipShape) else Modifier)
            .then(if (chipBorder != null) Modifier.border(PmdAtomTokens.stroke.dp, chipBorder, chipShape) else Modifier)
            .focusProperties { canFocus = false }
            .hoverable(interactionSource = interaction, enabled = clickable)
            .then(
                if (clickable) {
                    Modifier.clickable(
                        role = Role.Button,
                        interactionSource = interaction,
                        indication = null,
                        onClick = onClick!!,
                    )
                } else {
                    Modifier
                },
            )
            .padding(
                horizontal = PmdDimen.space0md,
                vertical = PmdDimen.space0sm,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
    ) {
        if (glyph.face) {
            Box(
                modifier = badge
                    .size(PmdSettingsMeasures.glyphSize.dp)
                    .clip(CircleShape)
                    .background(glyphBg, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = glyph.label,
                    color = glyphFg,
                    fontFamily = PmdFonts.fredoka,
                    fontSize = PmdSettingsMeasures.glyphLabel.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        } else {
            val pillShape = RoundedCornerShape(PmdDimen.radiusPill)
            Box(
                modifier = badge
                    .height(PmdSettingsMeasures.glyphSize.dp)
                    .clip(pillShape)
                    .background(glyphBg, pillShape)
                    .padding(horizontal = PmdSettingsMeasures.glyphInset.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = glyph.label,
                    color = glyphFg,
                    fontFamily = PmdFonts.fredoka,
                    fontSize = PmdSettingsMeasures.glyphLabel.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
        Text(
            text = label,
            color = textColor,
            fontFamily = PmdFonts.fredoka,
            fontSize = PmdAtomTokens.actionFontSize.sp,
            fontWeight = FontWeight(btnColors?.weight ?: PmdAtomTokens.actionFontWeight),
            lineHeight = (PmdAtomTokens.actionFontSize * PmdAtomTokens.actionLineHeight).sp,
            maxLines = 1,
        )
    }
}
