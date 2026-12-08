package dev.popcat19.thorutil.pmd

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.key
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PmdCollapsedCardBody(
    summary: PmdCardSummary,
    modifier: Modifier = Modifier,
    wrapBadges: Boolean = false,
) {
    val p = LocalPmdPalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
    ) {
        val title: @Composable (Modifier) -> Unit = { titleModifier ->
            Text(
                text = summary.title,
                style = MaterialTheme.typography.titleMedium,
                color = p.base06,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = titleModifier,
            )
        }
        val badges: @Composable () -> Unit = {
            summary.badges.forEach { badge ->
                PmdBadge(text = badge.text, critical = badge.critical)
            }
        }
        if (wrapBadges) {
            title(Modifier.fillMaxWidth())
            if (summary.badges.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
                    verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
                ) { badges() }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
            ) {
                title(Modifier.weight(1f))
                badges()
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
    style: PmdButtonStyle = PmdButtonStyle.STANDARD,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    targetHeight: Dp = PmdDimen.controlMinH,
) {
    val p = LocalPmdPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val chipShape = RoundedCornerShape(PmdDimen.radiusPill)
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
    val chipBorder: Color? = btnColors?.border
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
            .pmdControlTarget(targetHeight)
            .defaultMinSize(minHeight = PmdDimen.controlMinH)
            .clip(chipShape)
            .then(if (chipBg != null) Modifier.background(chipBg, chipShape) else Modifier)
            .then(if (chipBorder != null) Modifier.border(PmdDimen.stroke0xs, chipBorder, chipShape) else Modifier)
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
                    .size(PmdDimen.radius0xl)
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
                    .height(PmdDimen.radius0xl)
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
        )
    }
}

internal data class PmdDockEntry(val identity: Any, val action: PmdQuickAction)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PmdPromptBar(
    focusTitle: String,
    compact: Boolean,
    pageLabel: String,
    wrapActions: Boolean,
    focusedActions: List<PmdDockEntry>,
    globalAction: PmdQuickAction,
    columnAction: PmdQuickAction,
    modifier: Modifier = Modifier,
) {
    val targetHeight = LocalPmdControlTarget.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
    ) {
        Text(
            text = if (compact) pageLabel else focusTitle,
            style = MaterialTheme.typography.labelLarge,
            color = LocalPmdPalette.current.base06,
            modifier = Modifier
                .then(if (compact) Modifier else Modifier.weight(1f))
                .padding(horizontal = PmdDimen.space0md, vertical = PmdDimen.space0sm),
        )
        val actions: @Composable () -> Unit = {
            focusedActions.forEach { entry ->
                key(entry.identity) { PmdDockAction(entry.action, targetHeight) }
            }
            PmdDockAction(globalAction, targetHeight)
        }
        val actionTrack = Modifier.weight(if (compact) 1f else 3f)
        if (wrapActions) {
            FlowRow(
                modifier = actionTrack,
                horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
            ) { actions() }
        } else {
            Row(
                modifier = actionTrack.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) { actions() }
        }
        if (!compact) PmdDockAction(columnAction, targetHeight)
    }
}

@Composable
private fun PmdDockAction(action: PmdQuickAction, targetHeight: Dp) {
    PmdPromptChip(
        glyph = action.glyph,
        label = action.label,
        enabled = action.enabled,
        style = action.style,
        onClick = action.onTrigger,
        targetHeight = targetHeight,
    )
}
