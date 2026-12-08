package dev.popcat19.thorutil.recents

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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.pmd.SettingsCardId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RecentsCard(epoch: Int, uiActive: Boolean = true) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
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

    fun openRecentsNow() {
        if (!hasA11y && !overlay) {
            scope.launch {
                withContext(Dispatchers.IO) { Rotation.grantOverlay(ctx) }
                overlay = Rotation.canOverlay(ctx)
                RecentsOverlay.open(ctx)
            }
        } else {
            RecentsOverlay.open(ctx)
        }
    }

    val quickActions = LocalPmdQuickActions.current
    DisposableEffect(quickActions, enabled, hasA11y, overlay) {
        quickActions?.set(
            SettingsCardId.RECENTS,
            listOf(
                PmdQuickAction(PromptGlyph.X, if (enabled) "Turn off" else "Turn on") {
                    val next = !enabled
                    enabled = next
                    Prefs.setRecentsOverlay(ctx, next)
                    if (!next) {
                        RecentsOverlay.dismiss()
                    } else if (!hasA11y && !overlay) {
                        scope.launch {
                            withContext(Dispatchers.IO) { Rotation.grantOverlay(ctx) }
                            overlay = Rotation.canOverlay(ctx)
                        }
                    }
                },
                PmdQuickAction(PromptGlyph.Y, "Open now", style = PmdButtonStyle.CTA) { openRecentsNow() },
            ),
        )
        onDispose { quickActions?.clear(SettingsCardId.RECENTS) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader(
            title = "Per-screen recents",
            trailing = { PmdBadge("WIP") },
        )
        SwitchRow(
            title = "Custom recents overlay",
            subtitle = "Replaces stock Recents with a gamepad and touch switcher on the active screen. Respects AYN + Y screen lock. Mouse emu pauses while it is open so the pad reaches the overlay.",
            checked = enabled,
        ) { on ->
            enabled = on
            Prefs.setRecentsOverlay(ctx, on)
            if (!on) {
                RecentsOverlay.dismiss()
            } else if (!hasA11y && !overlay) {
                scope.launch {
                    withContext(Dispatchers.IO) { Rotation.grantOverlay(ctx) }
                    overlay = Rotation.canOverlay(ctx)
                }
            }
        }

        if (enabled && !hasA11y && !overlay) {
            PmdButton("Grant overlay", onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { Rotation.grantOverlay(ctx) }
                    overlay = Rotation.canOverlay(ctx)
                }
            })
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
                key(pkg) {
                    val label = remember(pkg) { RecentsTasks.appLabel(ctx, pkg) }
                    Row(
                        Modifier.fillMaxWidth(),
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
                            val current = Prefs.recentsLockedPackages(ctx)
                            val remaining = current - pkg
                            if (pkg in current) Prefs.setRecentsLockedPackages(ctx, remaining)
                            locked = remaining.sorted()
                        })
                    }
                }
            }
        }
    }
}
