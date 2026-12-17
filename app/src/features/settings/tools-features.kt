package dev.popcat19.thorutil.features

import androidx.compose.foundation.background
import dev.popcat19.thorutil.*
import dev.popcat19.thorutil.diag.DiagCard
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.pmd.*
import dev.popcat19.thorutil.ram_mode.RamMode

// Purpose: Bind tools card summaries, shortcuts and expanded PMD content.
internal val toolsFeatures = listOf(
    SettingsFeature(
        card = SettingsCardId.AUTOLAUNCH,
        summary = {
            val apps = AutoLaunch.list(context)
            PmdCardSummary(
                title = "Boot & background apps",
                badges = listOf(PmdSummaryBadge("${apps.size}")),
                peek = if (apps.isEmpty()) {
                    "No managed boot or keep-alive apps"
                } else {
                    apps.joinToString(", ") { it.label }
                },
            )
        },
        actions = {
            val apps = AutoLaunch.list(context)
            if (apps.isNotEmpty()) {
                listOf(
                    PmdQuickAction(PromptGlyph.X, "Run now") {
                        services.background { AutoLaunch.runBootLaunch(context) }
                    },
                )
            } else {
                emptyList()
            }
        },
        content = { AutoLaunchCard(prefsEpoch) },
    ),
    SettingsFeature(
        card = SettingsCardId.EXPORT,
        summary = {
            PmdCardSummary(
                title = "Config",
                badges = listOf(PmdSummaryBadge("${Export.Section.entries.size} sections")),
                peek = "Backup or restore ThorUtil preferences as JSON",
            )
        },
        content = { ExportCard(picked = exportPicked, onImported = onImported) },
    ),
    SettingsFeature(
        card = SettingsCardId.DIAG,
        summary = {
            val on = Prefs.diagTelemetry(context)
            val stats = DiagLog.stats(context)
            PmdCardSummary(
                title = "Diagnostics",
                badges = listOf(PmdSummaryBadge(if (on) "ON" else "OFF")),
                peek = if (on) {
                    "Logging IME, input & layout · ${stats.eventCount} events"
                } else {
                    "Opt-in debug telemetry (JSONL + ThorDiag)"
                },
            )
        },
        actions = {
            val on = Prefs.diagTelemetry(context)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (on) "Log off" else "Log on") {
                    DiagLog.setEnabled(context, !on)
                    onBumpPrefs()
                },
                PmdQuickAction(PromptGlyph.Y, "Snapshot", enabled = on) {
                    DiagLog.logSnapshot(context, "settings", "quick_action")
                    onBumpPrefs()
                },
            )
        },
        content = { DiagCard(prefsEpoch = prefsEpoch, uiActive = uiActive, onBumpPrefs = onBumpPrefs) },
    ),
    SettingsFeature(
        card = SettingsCardId.RAM_MODE,
        summary = {
            PmdCardSummary(
                title = "RAM mode",
                peek = when {
                    RamMode.enabled(context) -> RamMode.selectedApp(context)?.let { "Enabled for ${RamMode.appLabel(context, it) ?: it}" }
                        ?: "Choose an installed app"
                    RamMode.needed(context) -> "RAM restoration pending"
                    else -> "Optional GPU-usable RAM for a selected app"
                },
            )
        },
        content = { dev.popcat19.thorutil.ram_mode.RamModeCard(onBumpPrefs) },
    ),
)
