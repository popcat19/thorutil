package dev.popcat19.thorutil

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdDialog
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider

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

    PmdDialog(
        title = title,
        onDismissRequest = onDismiss,
        confirmButton = {
            PmdButton("Save choices", style = PmdButtonStyle.CTA, onClick = {
                for (c in items) {
                    if (picks[c.id] == true) c.applyNew(ctx) else c.applyLegacy(ctx)
                }
                Changelog.markSeen(ctx, items)
                Changelog.syncAfterApply(ctx)
                onApplied()
            })
        },
        dismissButton = {
            PmdButton("Keep current", onClick = {
                Changelog.markSeen(ctx, items)
                onDismiss()
            })
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            Text(
                "All new options default to legacy behavior. Toggle any changes to adopt; your choices are remembered unless an option changes again.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
                PmdButton("Select all new", onClick = { items.forEach { picks[it.id] = true } })
                PmdButton("Keep legacy", onClick = { items.forEach { picks[it.id] = false } })
            }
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
