package dev.popcat19.thorutil.features

import androidx.compose.foundation.background
import dev.popcat19.thorutil.*
import dev.popcat19.thorutil.pmd.*

// Purpose: Bind display card summaries, shortcuts and expanded PMD content.
internal val displayFeatures = listOf(
    SettingsFeature(
        card = SettingsCardId.ROTATION,
        summary = {
            val mode = Prefs.rotation(context)
            val bottom = Prefs.rotationBottom(context)
            val lockLand = Prefs.rotationLockscreenLandscape(context)
            val badges = buildList {
                add(PmdSummaryBadge(mode.shortLabel))
                if (lockLand) add(PmdSummaryBadge("LOCK LAND"))
            }
            PmdCardSummary(
                title = "Display rotation",
                badges = badges,
                peek = buildString {
                    append("Mode ${mode.shortLabel} · bottom ${if (bottom) "follows" else "independent"}")
                    if (lockLand) append(" · lockscreen landscape")
                },
            )
        },
        actions = {
            val mode = Prefs.rotation(context)
            val entries = RotationMode.entries
            val next = entries[(entries.indexOf(mode) + 1) % entries.size]
            listOf(
                PmdQuickAction(PromptGlyph.X, "→ ${next.shortLabel}") {
                    Prefs.setRotation(context, next)
                    services.syncKeeper(context.applicationContext)
                    onBumpPrefs()
                },
            )
        },
        content = { RotationCard(prefsEpoch) },
    ),
    SettingsFeature(
        card = SettingsCardId.DENSITY,
        summary = {
            val presets = Density.presets(context)
            PmdCardSummary(
                title = "Display density",
                badges = if (presets.isNotEmpty()) listOf(PmdSummaryBadge("${presets.size} presets")) else emptyList(),
                peek = if (presets.isNotEmpty()) {
                    presets.joinToString(" · ") { "${it.name} ${it.top}/${it.bottom}" }
                } else {
                    "Per-panel DPI overrides & saved presets"
                },
            )
        },
        actions = {
            listOf(
                PmdQuickAction(PromptGlyph.Y, "Reset DPI") {
                    services.background { Density.Panel.entries.forEach { Density.reset(it) } }
                    onBumpPrefs()
                },
            )
        },
        content = { DensityCard(prefsEpoch) },
    ),
    SettingsFeature(
        card = SettingsCardId.SATURATION,
        summary = {
            PmdCardSummary(
                title = "Display saturation",
                peek = "Adjust color intensity on both screens",
            )
        },
        content = { dev.popcat19.thorutil.display_saturation.SaturationCard(uiActive) },
    ),
    SettingsFeature(
        card = SettingsCardId.AMOLED,
        summary = {
            PmdCardSummary(
                title = "AMOLED calibration",
                peek = "Preview upper-screen shadow tint from the lower screen",
            )
        },
        content = { dev.popcat19.thorutil.amoled.CalibrationCard() },
    ),
    SettingsFeature(
        card = SettingsCardId.PIP,
        summary = {
            val mode = Prefs.pipFixMode(context)
            PmdCardSummary(
                title = "Bottom screen PiP",
                badges = listOf(PmdSummaryBadge(mode.shortLabel)),
                peek = when (mode) {
                    PipFixMode.OFF -> "Stock Android 13 bottom-screen PiP behavior"
                    PipFixMode.OVERLAY -> "Tap overlay controls on bottom PiP"
                    PipFixMode.MOVE_TOP -> "Automatically moves bottom PiP to top display"
                },
            )
        },
        actions = {
            val mode = Prefs.pipFixMode(context)
            val entries = PipFixMode.entries
            val next = entries[(entries.indexOf(mode) + 1) % entries.size]
            listOf(
                PmdQuickAction(PromptGlyph.X, "→ ${next.shortLabel}") {
                    Prefs.setPipFixMode(context, next)
                    services.syncKeeper(context.applicationContext)
                    onBumpPrefs()
                },
            )
        },
        content = { PipCard(prefsEpoch) },
    ),
    SettingsFeature(
        card = SettingsCardId.GESTURE_PILL,
        summary = {
            PmdCardSummary(
                title = "Gesture pill",
                badges = listOf(PmdSummaryBadge(if (Prefs.gesturePillHidden(context)) "HIDDEN" else "STOCK")),
                peek = "Keep the lower screen's gesture pill hidden",
            )
        },
        content = { dev.popcat19.thorutil.display_chrome.GesturePillCard(prefsEpoch, uiActive, onBumpPrefs) },
    ),
)
