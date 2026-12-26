package dev.popcat19.thorutil.features

import android.content.Intent
import android.provider.Settings
import dev.popcat19.thorutil.*
import dev.popcat19.thorutil.launcher.LauncherCard
import dev.popcat19.thorutil.pmd.*
import dev.popcat19.thorutil.recents.RecentsCard

// Purpose: Bind apps card summaries, shortcuts and expanded PMD content.
internal val appsFeatures = listOf(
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
)
