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

// Clickable gamepad glyph prompt chip for the unified bottom bar & modal action bars.
// Tonal actions (CTA / DANGER / action = true) render as filled surface chips so they stay prominent
// alongside navigation hints (A/B/L1/R1) in one cohesive glyph menu.
@Composable
fun PmdPromptChip(
    glyph: PromptGlyph,
    label: String,
    enabled: Boolean = true,
    tone: PmdActionTone = PmdActionTone.NEUTRAL,
    action: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val p = LocalPmdPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val chipShape = RoundedCornerShape(PmdDimen.radius0lg)
    val clickable = enabled && onClick != null
    val isCta = tone == PmdActionTone.CTA
    val isDanger = tone == PmdActionTone.DANGER
    val hasSurface = action || isCta || isDanger

    val chipBg: Color? = when {
        !hasSurface -> if (clickable && pressed) p.base02 else null
        !enabled -> p.base02
        isCta && pressed -> p.base07
        isCta && hovered -> p.base05
        isCta -> p.base06
        isDanger && (pressed || hovered) -> p.base07
        isDanger -> p.base02
        pressed -> p.base05
        else -> p.base02
    }
    val chipBorder: Color? = when {
        !clickable || pressed -> null
        isDanger && !hovered -> null
        isCta -> null
        hovered -> p.base05
        else -> null
    }
    val glyphBg = when {
        !enabled && glyph.face -> p.base03
        !enabled -> p.base01
        isCta && glyph.face -> p.base01
        isCta -> p.base01.copy(alpha = 0.22f)
        isDanger && (pressed || hovered) && glyph.face -> p.base01
        isDanger && (pressed || hovered) -> p.base01.copy(alpha = 0.22f)
        isDanger && glyph.face -> p.base07
        isDanger -> p.base01
        hasSurface && pressed && glyph.face -> p.base01
        hasSurface && pressed -> p.base01.copy(alpha = 0.22f)
        glyph.face -> p.base06
        hasSurface -> p.base01
        else -> p.base02
    }
    val glyphFg = when {
        !enabled && glyph.face -> p.base01
        !enabled -> p.base03
        isCta && glyph.face -> p.base06
        isCta -> p.base01
        isDanger && (pressed || hovered) && glyph.face -> p.base07
        isDanger && (pressed || hovered) -> p.base01
        isDanger && glyph.face -> p.base01
        isDanger -> p.base07
        hasSurface && pressed && glyph.face -> p.base05
        hasSurface && pressed -> p.base01
        glyph.face -> p.base00
        else -> p.base06
    }
    val textColor = when {
        !enabled -> p.base03
        isCta -> p.base01
        isDanger && (pressed || hovered) -> p.base01
        isDanger -> p.base07
        hasSurface && pressed -> p.base01
        else -> p.base05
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
                horizontal = if (hasSurface) PmdDimen.space0md else PmdDimen.space0sm,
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
            val pillShape = RoundedCornerShape(PmdDimen.radius0md)
            Box(
                modifier = Modifier
                    .height(18.dp)
                    .clip(pillShape)
                    .background(glyphBg, pillShape)
                    .then(if (!enabled) Modifier.border(PmdDimen.stroke0xs, p.base03, pillShape) else Modifier)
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
