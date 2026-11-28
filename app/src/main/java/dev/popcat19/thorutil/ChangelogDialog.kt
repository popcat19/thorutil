package dev.popcat19.thorutil

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdPillToggle

@Composable
fun ChangelogDialog(
    ctx: Context,
    items: List<PrefChange>,
    title: String,
    onDismiss: () -> Unit,
    onApplied: () -> Unit,
) {
    val p = LocalPmdPalette.current
    val picks = remember(items) {
        mutableStateMapOf<String, Boolean>().apply {
            for (c in items) put(c.id, c.isNew(ctx))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.base01,
        titleContentColor = p.base06,
        textContentColor = p.base05,
        title = { Text(title) },
        text = {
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
                            Text("${c.title} (v${c.version})", style = MaterialTheme.typography.labelLarge)
                            Text(c.summary, style = MaterialTheme.typography.bodySmall)
                            Text(
                                if (wantNew) c.newLabel else c.legacyLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (wantNew) p.base06 else p.base04,
                            )
                        }
                        PmdPillToggle(checked = wantNew, onCheckedChange = { picks[c.id] = it })
                    }
                }
            }
        },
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
    )
}
