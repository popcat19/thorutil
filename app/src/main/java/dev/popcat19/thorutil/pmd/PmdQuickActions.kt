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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import dev.popcat19.thorutil.recents.PromptGlyph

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

enum class PmdActionTone {
    NEUTRAL,
    CTA,
    DANGER,
}

@Immutable
data class PmdQuickAction(
    val glyph: PromptGlyph,
    val label: String,
    val enabled: Boolean = true,
    val tone: PmdActionTone = PmdActionTone.NEUTRAL,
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
                style = MaterialTheme.typography.titleMedium,
                color = p.base06,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            summary.badges.forEach { b ->
                PmdBadge(text = b.text, critical = b.critical)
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
// stay surfaceless so interactability is consistent across the entire glyph menu.
@Composable
fun PmdPromptChip(
    glyph: PromptGlyph,
    label: String,
    enabled: Boolean = true,
    tone: PmdActionTone = PmdActionTone.NEUTRAL,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val p = LocalPmdPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val chipShape = RoundedCornerShape(PmdDimen.radiusPill)
    val interactable = onClick != null
    val clickable = enabled && interactable

    val btnColors: PmdButtonColors? = if (interactable) {
        val style = when (tone) {
            PmdActionTone.NEUTRAL -> PmdButtonStyle.STANDARD
            PmdActionTone.CTA -> PmdButtonStyle.CTA
            PmdActionTone.DANGER -> PmdButtonStyle.DANGER
        }
        resolvePmdButtonColors(
            p = p,
            style = style,
            enabled = enabled,
            selected = false,
            hovered = hovered,
            focused = false,
            pressed = pressed,
        )
    } else {
        null
    }

    val chipBg: Color? = btnColors?.bg
    val chipBorder: Color? = btnColors?.border
    val textColor: Color = btnColors?.fg ?: p.base04

    val invertedSurface = interactable && enabled && (
        tone == PmdActionTone.CTA ||
            (tone == PmdActionTone.DANGER && (hovered || pressed))
        )
    val dangerRest = interactable && enabled && tone == PmdActionTone.DANGER && !hovered && !pressed

    val glyphBg = when {
        !interactable && glyph.face -> p.base04
        !interactable -> p.base02
        !enabled && glyph.face -> p.base03
        !enabled -> p.base01
        invertedSurface -> p.base00
        dangerRest -> p.base07
        glyph.face -> p.base06
        else -> p.base01
    }
    val glyphFg = when {
        !interactable && glyph.face -> p.base00
        !interactable -> p.base04
        !enabled && glyph.face -> p.base00
        !enabled -> p.base03
        invertedSurface -> chipBg ?: p.base06
        dangerRest -> p.base00
        glyph.face -> p.base00
        else -> p.base06
    }

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = PmdDimen.controlMinH)
            .clip(chipShape)
            .then(if (chipBg != null) Modifier.background(chipBg, chipShape) else Modifier)
            .then(if (chipBorder != null) Modifier.border(PmdDimen.stroke0xs, chipBorder, chipShape) else Modifier)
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
                horizontal = if (interactable) PmdDimen.space0md else PmdDimen.space0sm,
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
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}
