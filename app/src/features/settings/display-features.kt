package dev.popcat19.thorutil.features

import dev.popcat19.thorutil.*
import dev.popcat19.thorutil.audio.AppVolumeController
import dev.popcat19.thorutil.audio.AppVolumeStore
import dev.popcat19.thorutil.pmd.*

// Purpose: Bind display card summaries, shortcuts and expanded PMD content.
internal val displayFeatures = listOf(
    SettingsFeature(
        card = SettingsCardId.PIN,
        summary = {
            val managed = Prefs.pinManaged(context)
            val mode = Prefs.pinMode(context)
            val rebind = Prefs.imeRebindFix(context)
            PmdCardSummary(
                title = "Keep IME pin",
                badges = listOf(PmdSummaryBadge(if (managed) mode.label else "OFF")),
                peek = if (managed) {
                    "Pinned to ${mode.label}${if (rebind) " · auto-rebind on" else ""}"
                } else {
                    "Managed pin disabled · target ${mode.label}"
                },
            )
        },
        actions = {
            val managed = Prefs.pinManaged(context)
            val mode = Prefs.pinMode(context)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (managed) "Pin off" else "Pin on") {
                    val next = !managed
                    Prefs.setPin(context, next, mode)
                    services.background {
                        if (next) PinMode.apply(mode)
                        services.syncKeeper(context.applicationContext)
                    }
                    onBumpPrefs()
                },
                PmdQuickAction(PromptGlyph.Y, "Rebind IME") {
                    services.background { PinMode.rebindIme(context) }
                },
            )
        },
        content = { PinCard(prefsEpoch) },
    ),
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
        card = SettingsCardId.SATURATION,
        summary = {
            PmdCardSummary(
                title = "Display saturation",
                peek = "Adjust color intensity on both screens",
            )
        },
        content = { dev.popcat19.thorutil.display_saturation.SaturationCard(uiActive) },
    ),
)
