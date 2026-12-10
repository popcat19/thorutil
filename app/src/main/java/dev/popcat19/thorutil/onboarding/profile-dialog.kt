// Purpose: Preview, apply, or reset profile defaults without writing device settings.
package dev.popcat19.thorutil.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDialog
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdSegmentedRow

@Composable
internal fun ProfileCard(state: ProfileState, onReview: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader("Setup profile")
        Text(state.label, style = MaterialTheme.typography.bodySmall)
        PmdButton("Review profiles", onClick = onReview)
    }
}

@Composable
internal fun ProfileDialog(
    state: ProfileState,
    onDismiss: () -> Unit,
    onAction: (ProfileAction) -> Unit,
) {
    val ctx = LocalContext.current
    var selected by remember(state) { mutableStateOf(state.selection ?: Profile.STOCK) }
    var resetting by remember { mutableStateOf(false) }
    val preview = selected.takeUnless { resetting }
    val dismiss = {
        if (resetting) resetting = false else onDismiss()
    }

    val cancelFocus = remember { FocusRequester() }
    PmdDialog(
        title = when {
            resetting -> "Reset setup profile?"
            state == ProfileState.PENDING -> "Set up ThorUtil"
            else -> "Review setup profile"
        },
        onDismissRequest = dismiss,
        dismissButton = {
            if (resetting) LaunchedEffect(Unit) { cancelFocus.requestFocus() }
            PmdButton(
                text = when {
                    resetting -> "Cancel"
                    state == ProfileState.PENDING -> "Not now"
                    else -> "Close"
                },
                modifier = Modifier.focusRequester(cancelFocus),
                onClick = dismiss,
            )
        },
        confirmButton = {
            PmdButton(
                text = if (resetting) "Apply reset" else "Apply",
                style = PmdButtonStyle.CTA,
                enabled = resetting || selected != state.selection,
                onClick = {
                    val action = when {
                        resetting -> ProfileAction.RESET
                        selected == Profile.STOCK -> ProfileAction.APPLY_STOCK
                        else -> ProfileAction.APPLY_THORUTIL
                    }
                    onAction(action)
                },
            )
        },
    ) {
        if (!resetting) {
            PmdSegmentedRow(
                items = Profile.entries.map { it.label },
                selectedIndex = selected.ordinal,
                onSelect = { selected = Profile.entries[it] },
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
        ) {
            Text(
                when (preview) {
                    Profile.STOCK -> "Use stock-like defaults for the controls below."
                    Profile.THORUTIL -> "Tune mouse and rotation controls for handheld use."
                    null -> "Restore stock-like defaults for the controls below and clear the profile selection."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            for (option in ProfileOption.entries) {
                val saved = Prefs.explicitProfileOption(ctx, option)
                val value = if (option.enabled(preview, saved)) {
                    if (option == ProfileOption.HIDE_CURSOR) "On (${Prefs.mouseIdleHideSec(ctx)} s)" else "On"
                } else "Off"
                Text(
                    "${option.label}: $value${if (saved != null) " (saved setting)" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            PmdDivider()
            Text(
                "Apply needs no privileges. Mouse changes take effect the next time its daemon starts (Shizuku or root). The rotation tile still needs an overlay grant; the hint must be enabled separately.",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "No features or permissions are enabled by either profile. Audio (including Speaker EQ and Personal APO), display modes, accessibility, trackpad, fan, performance, and boot behavior stay as configured. Saved settings and imported presets are kept.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (!resetting && state.selection != null) {
            PmdButton("Reset profile", onClick = { resetting = true })
        }
    }
}
