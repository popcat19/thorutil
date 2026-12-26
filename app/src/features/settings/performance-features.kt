package dev.popcat19.thorutil.features

import androidx.compose.foundation.background
import dev.popcat19.thorutil.*
import dev.popcat19.thorutil.pmd.*

// Purpose: Bind performance card summaries, shortcuts and expanded PMD content.
internal val performanceFeatures = listOf(
    SettingsFeature(
        card = SettingsCardId.FAN,
        summary = {
            val managed = Prefs.fanManaged(context)
            val zeroBat = Prefs.fanZeroBattery(context)
            PmdCardSummary(
                title = "Fan curve",
                badges = listOf(PmdSummaryBadge(if (managed) "SMART" else "ODIN")),
                peek = if (managed) {
                    "Smoothed xo-therm curve${if (zeroBat) " · 0% battery" else ""}"
                } else {
                    "Handed over to Odin fan control"
                },
            )
        },
        actions = {
            val managed = Prefs.fanManaged(context)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (managed) "Smart off" else "Smart on") {
                    val next = !managed
                    Prefs.setFanManaged(context, next)
                    services.background {
                        if (next) FanDaemon.start(context, forceTakeover = true) else FanDaemon.stop(context)
                        services.syncKeeper(context.applicationContext)
                    }
                    onBumpPrefs()
                },
            )
        },
        content = { FanCard(prefsEpoch, uiActive) },
    ),
    SettingsFeature(
        card = SettingsCardId.PERF,
        summary = {
            val on = Prefs.perfAdaptive(context)
            PmdCardSummary(
                title = "Adaptive performance",
                badges = listOf(PmdSummaryBadge(if (on) "ON" else "OFF")),
                peek = if (on) "Scales Odin profile from live CPU/GPU load" else "Manual Odin performance profile",
            )
        },
        actions = {
            val on = Prefs.perfAdaptive(context)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (on) "Adaptive off" else "Adaptive on") {
                    val next = !on
                    Prefs.setPerfAdaptive(context, next)
                    services.background {
                        if (next) PerfDaemon.start(context) else PerfDaemon.stop(context)
                        services.syncKeeper(context.applicationContext)
                    }
                    onBumpPrefs()
                },
            )
        },
        content = { PerfCard(prefsEpoch, uiActive) },
    ),
)
