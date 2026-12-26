package dev.popcat19.thorutil.features

import androidx.compose.foundation.background
import dev.popcat19.thorutil.*
import dev.popcat19.thorutil.audio.AppVolumeController
import dev.popcat19.thorutil.audio.AppVolumeStore
import dev.popcat19.thorutil.pmd.*

// Purpose: Bind sound card summaries, shortcuts and expanded PMD content.
internal val soundFeatures = listOf(
    SettingsFeature(
        card = SettingsCardId.VOLUME,
        summary = {
            val appVol = Prefs.appVolumeEnabled(context)
            val overrides = AppVolumeStore.all(context).size
            val multi = Prefs.multiSound(context)
            val link = Prefs.volumeLink(context)
            val offset = Prefs.volumeOffset(context)
            val sign = if (offset > 0) "+$offset" else "$offset"
            val badges = buildList {
                add(PmdSummaryBadge(if (appVol) (if (overrides > 0) "APPS $overrides" else "APPS ON") else "APPS OFF"))
                if (multi) add(PmdSummaryBadge("MULTI"))
                if (link) add(PmdSummaryBadge("LINK $sign"))
            }
            val peekParts = buildList {
                add(if (appVol) "Per-app volume${if (overrides > 0) " ($overrides saved)" else ""}" else "Per-app volume off")
                if (multi) add("multi-sound")
                if (link) add("bottom link $sign")
            }
            PmdCardSummary(
                title = "Volume & Audio",
                badges = badges,
                peek = peekParts.joinToString(" · "),
            )
        },
        actions = {
            val appVol = Prefs.appVolumeEnabled(context)
            val multi = Prefs.multiSound(context)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (appVol) "Apps off" else "Apps on") {
                    val next = !appVol
                    Prefs.setAppVolumeEnabled(context, next)
                    services.syncKeeper(context.applicationContext)
                    services.background { AppVolumeController.sync(context.applicationContext, force = true) }
                    onBumpPrefs()
                },
                PmdQuickAction(PromptGlyph.Y, if (multi) "Multi off" else "Multi on") {
                    val next = !multi
                    Prefs.setMultiSound(context, next)
                    services.syncKeeper(context.applicationContext)
                    services.background { AppVolumeController.setMultiSound(context.applicationContext, next) }
                    onBumpPrefs()
                },
            )
        },
        content = { VolumeCard(prefsEpoch, uiActive) },
    ),
    SettingsFeature(
        card = SettingsCardId.DSP,
        summary = {
            PmdCardSummary(
                title = "DSP",
                peek = "Output boost by device type, personal EQ and speaker tuning",
            )
        },
        content = { dev.popcat19.thorutil.audio.dsp.DspCard() },
    ),
)
