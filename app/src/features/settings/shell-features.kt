package dev.popcat19.thorutil.features

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import dev.popcat19.thorutil.*
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.feedback.FeedbackCard
import dev.popcat19.thorutil.launcher.LauncherCard
import dev.popcat19.thorutil.pmd.*
import dev.popcat19.thorutil.recents.RecentsCard

// Purpose: Bind shell card summaries, shortcuts and expanded PMD content.
internal val shellFeatures = listOf(
    SettingsFeature(
        card = SettingsCardId.FEEDBACK,
        summary = {
            val inv = Feedback.inverted(context)
            PmdCardSummary(
                title = "Feedback",
                badges = listOf(PmdSummaryBadge(if (inv) "INVERT" else "STD")),
                peek = "Per-event toasts & haptics (${if (inv) "inverted" else "default"} bip/brt)",
            )
        },
        actions = {
            listOf(
                PmdQuickAction(PromptGlyph.X, "Invert") {
                    val next = !Feedback.inverted(context)
                    Feedback.setInverted(context, next)
                    Feedback.buzz(context, Feedback.hapticFor(context, true))
                    onBumpPrefs()
                },
                PmdQuickAction(PromptGlyph.Y, "Test") {
                    Feedback.buzz(context, Feedback.hapticFor(context, true))
                },
            )
        },
        content = { FeedbackCard(prefsEpoch) },
    ),
    SettingsFeature(
        card = SettingsCardId.EXPERIMENTAL,
        summary = {
            val on = Prefs.experimentalShell(context)
            val activeHome = Prefs.launcherHome(context)
            val activeRecents = Prefs.recentsOverlay(context)
            val hasActive = activeHome || activeRecents
            PmdCardSummary(
                title = "Experimental shell",
                badges = listOf(
                    PmdSummaryBadge("WIP"),
                    PmdSummaryBadge(if (on) "ON" else "OFF"),
                ),
                peek = when {
                    on -> "Custom Home & Recents unlocked (WIP)"
                    hasActive -> "WIP cards hidden · saved prefs active"
                    else -> "Opt in to WIP custom Home & Recents"
                },
            )
        },
        actions = {
            val on = Prefs.experimentalShell(context)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (on) "Hide WIP" else "Unlock WIP") {
                    Prefs.setExperimentalShell(context, !on)
                    onBumpPrefs()
                },
            )
        },
        content = {
            val activeHome = remember(prefsEpoch) { Prefs.launcherHome(context) }
            val activeRecents = remember(prefsEpoch) { Prefs.recentsOverlay(context) }
            Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
                PmdCardHeader(
                    title = "Experimental shell",
                    trailing = { PmdBadge("WIP") },
                )
                SwitchRow(
                    title = "Show WIP Home & Recents",
                    subtitle = "Unlocks the experimental Gamepad Home screen and per-screen Recents overlay cards below. Both are still work-in-progress; hiding them keeps any saved preferences intact.",
                    checked = experimentalShell,
                    onCheckedChange = onExperimentalShellChange,
                )
                if (!experimentalShell && (activeHome || activeRecents)) {
                    val active = buildList {
                        if (activeRecents) add("Custom recents")
                        if (activeHome) add("Gamepad home")
                    }.joinToString(" and ")
                    Text(
                        "$active still active from saved preferences.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
    ),
    SettingsFeature(
        card = SettingsCardId.RECENTS,
        summary = {
            val on = Prefs.recentsOverlay(context)
            val locked = Prefs.recentsLockedPackages(context).size
            PmdCardSummary(
                title = "Per-screen recents",
                badges = listOf(
                    PmdSummaryBadge("WIP"),
                    PmdSummaryBadge(if (on) "ON" else "OFF"),
                ),
                peek = if (on) {
                    "Dual-pane switcher${if (locked > 0) " · $locked locked" else ""}"
                } else {
                    "Stock Android Recents switcher"
                },
            )
        },
        actions = {
            val on = Prefs.recentsOverlay(context)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (on) "Turn off" else "Turn on") {
                    val next = !on
                    Prefs.setRecentsOverlay(context, next)
                    if (!next) assembly.recents.dismiss()
                    onBumpPrefs()
                },
                PmdQuickAction(PromptGlyph.Y, "Open now") {
                    assembly.recents.open(context)
                },
            )
        },
        content = { RecentsCard(prefsEpoch, uiActive) },
    ),
    SettingsFeature(
        card = SettingsCardId.LAUNCHER,
        summary = {
            val on = Prefs.launcherHome(context)
            PmdCardSummary(
                title = "Gamepad home screen",
                badges = listOf(
                    PmdSummaryBadge("WIP"),
                    PmdSummaryBadge(if (on) "ON" else "OFF"),
                ),
                peek = if (on) "Stratified bento home on both displays" else "ThorUtil home disabled",
            )
        },
        actions = {
            val on = Prefs.launcherHome(context)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (on) "Turn off" else "Turn on") {
                    assembly.home.set(context, !on)
                    onBumpPrefs()
                },
                PmdQuickAction(PromptGlyph.Y, "Home app") {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
            )
        },
        content = { LauncherCard(prefsEpoch) },
    ),
)
