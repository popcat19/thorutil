package dev.popcat19.thorutil

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.pmd.PmdActionTone
import dev.popcat19.thorutil.pmd.PmdDialog
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.recents.PromptGlyph

@Composable
fun ChangelogDialog(
    ctx: Context,
    items: List<PrefChange>,
    title: String,
    onDismiss: () -> Unit,
    onApplied: () -> Unit,
) {
    val picks = remember(items) {
        mutableStateMapOf<String, Boolean>().apply {
            for (c in items) put(c.id, c.isNew(ctx))
        }
    }

    fun keepCurrent() {
        Changelog.markSeen(ctx, items)
        onDismiss()
    }

    fun saveChoices() {
        for (c in items) {
            if (picks[c.id] == true) c.applyNew(ctx) else c.applyLegacy(ctx)
        }
        Changelog.markSeen(ctx, items)
        Changelog.syncAfterApply(ctx)
        onApplied()
    }

    val allNew = items.isNotEmpty() && items.all { picks[it.id] == true }
    val allLegacy = items.isNotEmpty() && items.all { picks[it.id] != true }

    PmdDialog(
        title = title,
        onDismissRequest = onDismiss,
        dismissLabel = "Keep current",
        onDismissAction = ::keepCurrent,
        quickActions = listOf(
            PmdQuickAction(
                glyph = PromptGlyph.X,
                label = "All new",
                enabled = !allNew,
            ) { items.forEach { picks[it.id] = true } },
            PmdQuickAction(
                glyph = PromptGlyph.Y,
                label = "All legacy",
                enabled = !allLegacy,
            ) { items.forEach { picks[it.id] = false } },
            PmdQuickAction(
                glyph = PromptGlyph.START,
                label = "Save choices",
                tone = PmdActionTone.CTA,
            ) { saveChoices() },
        ),
    ) {
        Text(
            "All new options default to legacy behavior. Toggle any changes to adopt; your choices are remembered unless an option changes again.",
            style = MaterialTheme.typography.bodySmall,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            items.forEachIndexed { i, c ->
                if (i > 0) PmdDivider()
                val wantNew = picks[c.id] == true
                SwitchRow(
                    title = "${c.title} (v${c.version})",
                    subtitle = "${c.summary}\n${if (wantNew) c.newLabel else c.legacyLabel}",
                    checked = wantNew,
                    onCheckedChange = { picks[c.id] = it },
                )
            }
        }
    }
}
