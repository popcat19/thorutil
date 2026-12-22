package dev.popcat19.thorutil.pmd

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// Purpose: Compose numbered headings, counts and disclosure states from shared PMD atoms.
@Composable
internal fun NumberedHeading(number: String, title: String, prefix: Color, text: Color, modifier: Modifier = Modifier) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = prefix)) { append(number) }
            append(" $title")
        },
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = text,
    )
}

@Composable
internal fun SectionHeading(section: SettingsSection, selected: SettingsCardId) {
    val p = LocalPmdPalette.current
    val current = section.cards.indexOf(selected).coerceAtLeast(0) + 1
    Row(
        Modifier.fillMaxWidth().padding(horizontal = PmdDimen.space0sm),
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NumberedHeading(section.number.toString(), section.pane.title, p.base04, p.base05, Modifier.weight(1f))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = p.base04)) { append(current.toString()) }
                append("/${section.cards.size}")
            },
            modifier = Modifier.background(p.base01, CircleShape)
                .padding(horizontal = PmdDimen.space0md, vertical = PmdDimen.stroke0xs),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = p.base05,
        )
    }
}

@Composable
internal fun DockTitle(number: String, title: String, modifier: Modifier = Modifier) {
    val p = LocalPmdPalette.current
    Box(
        modifier.heightIn(min = PmdDimen.controlMinH).border(PmdDimen.stroke0xs, p.base02, CircleShape)
            .padding(horizontal = PmdDimen.space0lg, vertical = PmdDimen.space0sm),
        contentAlignment = Alignment.Center,
    ) {
        NumberedHeading(number, title, p.base06, p.base05)
    }
}

@Composable
private fun DisclosureChevron(open: Boolean) {
    val color = LocalPmdPalette.current.base05
    Canvas(Modifier.size(PmdAtomTokens.actionIcon.dp)) {
        val q = size.width / 4
        val y = if (open) q else -q
        val tip = Offset(center.x, center.y - y / 2)
        val stroke = PmdDimen.stroke0xs.toPx()
        drawLine(color, Offset(center.x - q, center.y + y / 2), tip, stroke, StrokeCap.Round)
        drawLine(color, tip, Offset(center.x + q, center.y + y / 2), stroke, StrokeCap.Round)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsDisclosure(
    number: String,
    summary: PmdCardSummary,
    focus: PmdCardFocus,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val p = LocalPmdPalette.current
    val open = focus == PmdCardFocus.CARD_ACTIVE
    PmdBentoCard(
        modifier = Modifier.semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
        focusState = focus,
        onSelectCard = onToggle,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                    verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
                ) {
                    NumberedHeading(number, summary.title, p.base05, p.base06)
                    summary.badges.forEach { PmdBadge(it.text, critical = it.critical) }
                }
                DisclosureChevron(open)
            }
            if (!open) {
                Text(summary.peek, style = MaterialTheme.typography.bodySmall, color = p.base04,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (open) content()
    }
}
