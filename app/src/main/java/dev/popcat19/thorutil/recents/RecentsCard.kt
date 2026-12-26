package dev.popcat19.thorutil.recents

import dev.popcat19.thorutil.settings_actions.RecentsActions
import dev.popcat19.thorutil.settings_actions.OverlayAccess
import dev.popcat19.thorutil.apps.AppTasks
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Rotation
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.pmd.LocalPmdQuickActions
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.pmd.controlNest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RecentsCard(epoch: Int, uiActive: Boolean = true) {
    val ctx = LocalContext.current
    var enabled by remember(epoch) { mutableStateOf(Prefs.recentsOverlay(ctx)) }
    var locked by remember(epoch) { mutableStateOf(Prefs.recentsLockedPackages(ctx).sorted()) }
    var overlay by remember { mutableStateOf(Rotation.canOverlay(ctx)) }
    var hasA11y by remember { mutableStateOf(Feedback.a11y != null) }
    var homeDouble by remember(epoch) { mutableStateOf(Prefs.aynHomeDoubleRecents(ctx)) }

    LaunchedEffect(uiActive) {
        while (uiActive) {
            locked = Prefs.recentsLockedPackages(ctx).sorted()
            overlay = Rotation.canOverlay(ctx)
            hasA11y = Feedback.a11y != null
            homeDouble = Prefs.aynHomeDoubleRecents(ctx)
            delay(1500)
        }
    }

    fun setEnabled(on: Boolean) {
        enabled = on
        RecentsActions.set(ctx, on) { overlay = it }
    }

    val quickActions = LocalPmdQuickActions.current
    DisposableEffect(quickActions, enabled, hasA11y, overlay) {
        quickActions?.set(
            SettingsCardId.RECENTS,
            listOf(
                PmdQuickAction(PromptGlyph.X, if (enabled) "Turn off" else "Turn on") {
                    setEnabled(!enabled)
                },
                PmdQuickAction(PromptGlyph.Y, "Open now", style = PmdButtonStyle.CTA) {
                    RecentsActions.open(ctx) { overlay = it }
                },
            ),
        )
        onDispose { quickActions?.clear(SettingsCardId.RECENTS) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        SwitchRow(
            title = "Custom recents overlay",
            subtitle = "Replaces stock Recents with a gamepad and touch switcher on the active screen. Respects AYN + Y screen lock. Mouse emu pauses while it is open so the pad reaches the overlay.",
            checked = enabled,
        ) { setEnabled(it) }

        if (enabled && !hasA11y && !overlay) {
            PmdButton("Grant overlay", onClick = { OverlayAccess.grant(ctx) { overlay = it } })
        }

        if (enabled) {
            val trigger = if (homeDouble) "Home 2x" else "AYN + B"
            Text(
                "Trigger: $trigger. D-pad / stick navigate, R-stick scroll, L1/R1 tabs (Top / Bottom / All), Y or type to fuzzy-search running tasks and installed apps, A switch/launch, X close, L2/L3 lock/fav, Start move/launch other screen, Select app info, R2/R3 clear all (2x), B back.",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (locked.isNotEmpty()) {
            PmdDivider()
            Text("Locked apps (protected from close / clear all)", style = MaterialTheme.typography.labelLarge)
            for (pkg in locked) {
                val label = remember(pkg) { AppTasks.appLabel(ctx, pkg) }
                Row(
                    Modifier.fillMaxWidth().controlNest(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (label != pkg) {
                            Text(
                                pkg,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    PmdButton("Unlock", onClick = {
                        Prefs.toggleRecentsLockedPackage(ctx, pkg)
                        locked = Prefs.recentsLockedPackages(ctx).sorted()
                    })
                }
            }
        }
    }
}
