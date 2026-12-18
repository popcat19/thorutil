package dev.popcat19.thorutil.pmd

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Purpose: Registers settings shortcuts and renders collapsed summaries and prompt chips.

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

// Uniform collapsed card shell: header (title + status badges) + single-line peek summary.
@Composable
fun PmdCollapsedCardBody(
    summary: PmdCardSummary,
    modifier: Modifier = Modifier,
) {
    val p = LocalPmdPalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            Text(
                text = summary.title,
                style = MaterialTheme.typography.titleSmall,
                color = p.base06,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            summary.badges.forEach { b ->
                PmdBadge(text = b.text, critical = b.critical, cardStatus = true)
            }
        }
        Text(
            text = summary.peek,
            style = MaterialTheme.typography.bodySmall,
            color = p.base04,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// Unified gamepad glyph prompt chip for the bottom bar and modal action bars.
// Every interactable chip (onClick != null) renders as a canonical PMD pill button via
// resolvePmdButtonColors (STANDARD / CTA / DANGER / DISABLED); passive hints (onClick == null)
// use an outline instead of an action fill.
@Composable
fun PmdPromptChip(
    glyph: PromptGlyph,
    label: String,
    enabled: Boolean = true,
    style: PmdButtonStyle = PmdButtonStyle.STANDARD,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val p = LocalPmdPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val chipShape = RoundedCornerShape(PmdAtomTokens.actionRadius.dp)
    val interactable = onClick != null
    val clickable = enabled && interactable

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
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(glyphBg, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = glyph.label,
                    color = glyphFg,
                    fontFamily = PmdFonts.fredoka,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        } else {
            val pillShape = RoundedCornerShape(PmdDimen.radiusPill)
            Box(
                modifier = Modifier
                    .height(18.dp)
                    .clip(pillShape)
                    .background(glyphBg, pillShape)
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = glyph.label,
                    color = glyphFg,
                    fontFamily = PmdFonts.fredoka,
                    fontSize = 10.sp,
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

// Shared Compose bottom glyph bar (twin of View PmdPromptFooterBar).
// Relies on spacing and left/right alignment instead of vertical separator bars or redundant mode badges.
@Composable
fun PmdPromptBar(
    focusTitle: String? = null,
    focusedNav: @Composable RowScope.() -> Unit,
    focusedActions: List<PmdQuickAction> = emptyList(),
    global: (@Composable RowScope.() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val p = LocalPmdPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PmdDimen.radius0xl))
            .background(p.base01)
            .padding(horizontal = PmdDimen.space0md, vertical = PmdDimen.space0sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
        ) {
            if (!focusTitle.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .heightIn(min = PmdDimen.controlMinH)
                        .border(PmdDimen.stroke0xs, p.base02, CircleShape)
                        .padding(horizontal = PmdDimen.space0lg),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(focusTitle, style = MaterialTheme.typography.labelLarge, color = p.base05, maxLines = 1)
                }
                Spacer(Modifier.width(PmdDimen.space0sm))
            }
            focusedNav()
            if (focusedActions.isNotEmpty()) {
                Spacer(Modifier.width(PmdDimen.space0sm))
                focusedActions.forEach { act ->
                    PmdPromptChip(
                        glyph = Stratified.boundGlyph(act.glyph),
                        label = act.label,
                        enabled = act.enabled,
                        style = act.style,
                        onClick = act.onTrigger,
                    )
                }
            }
        }
        if (global != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
                content = global,
            )
        }
    }
}
