package dev.popcat19.thorutil

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.popcat19.thorutil.pmd.PmdChoiceRow

// Purpose: Adapts the shared PMD choice row to labeled settings switches.

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    PmdChoiceRow(title, checked, subtitle, enabled, true, Modifier.fillMaxWidth(), onCheckedChange, surfaced = true)
}
