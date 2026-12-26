package dev.popcat19.thorutil.features

import dev.popcat19.thorutil.settings_actions.AynSettings
import dev.popcat19.thorutil.settings_actions.MouseActions
import dev.popcat19.thorutil.settings_actions.PinActions
import dev.popcat19.thorutil.*
import dev.popcat19.thorutil.ayn.AynCard
import dev.popcat19.thorutil.ayn.AynService
import dev.popcat19.thorutil.pmd.*
import dev.popcat19.thorutil.stick_rgb.StickRgbCard

// Purpose: Bind controls card summaries, shortcuts and expanded PMD content.
internal val controlsFeatures = listOf(
    SettingsFeature(
        card = SettingsCardId.AYN,
        summary = {
            val on = AynService.enabled(context)
            val recents = if (Prefs.aynHomeDoubleRecents(context)) "Home 2x" else "AYN + B"
            PmdCardSummary(
                title = "AYN combos",
                badges = listOf(PmdSummaryBadge(if (on) "ON" else "OFF")),
                peek = if (on) {
                    "Recents on $recents"
                } else {
                    "Accessibility combo service off"
                },
            )
        },
        actions = {
            val on = AynService.enabled(context)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (on) "Turn off" else "Turn on") {
                    AynSettings.setService(context, !on) { onBumpPrefs() }
                },
            )
        },
        content = { AynCard(prefsEpoch, uiActive) },
    ),
    SettingsFeature(
        card = SettingsCardId.MOUSE,
        summary = {
            val boot = Prefs.daemonOnBoot(context)
            val rot = Prefs.mouseRotateDpad(context)
            PmdCardSummary(
                title = "Mouse & trackpad",
                badges = listOf(PmdSummaryBadge(if (boot) "BOOT" else "MANUAL")),
                peek = "Deadzone %.2f · %.0f px/s · %.0f notches/s%s".format(
                    Prefs.deadzone(context),
                    Prefs.pointerSpeed(context) * Prefs.POINTER_GAIN,
                    Prefs.scrollSpeed(context),
                    if (rot) " · portrait D-pad" else "",
                ),
            )
        },
        actions = {
            listOf(
                PmdQuickAction(PromptGlyph.X, "Toggle") {
                    MouseActions.toggle(context)
                },
                PmdQuickAction(PromptGlyph.Y, "Stop", style = PmdButtonStyle.DANGER) {
                    MouseActions.stop(context)
                },
            )
        },
        content = { MouseCard(prefsEpoch, uiActive) },
    ),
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
                    PinActions.set(context, !managed, mode)
                    onBumpPrefs()
                },
                PmdQuickAction(PromptGlyph.Y, "Rebind IME") {
                    PinActions.rebind(context)
                },
            )
        },
        content = { PinCard(prefsEpoch) },
    ),
    SettingsFeature(
        card = SettingsCardId.STICK_RGB,
        summary = {
            PmdCardSummary(
                title = "Stick RGB",
                peek = "Left and right colors · Shared brightness",
            )
        },
        content = { StickRgbCard(canWrite = backend != Priv.Backend.NONE, uiActive = uiActive) },
    ),
)
