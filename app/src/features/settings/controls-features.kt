package dev.popcat19.thorutil.features

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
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
                    services.background {
                        AynService.set(context, !on)
                        Handler(Looper.getMainLooper()).post { onBumpPrefs() }
                    }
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
                    services.background {
                        if (Daemon.state().running) Daemon.toggle() else Daemon.startManually(context)
                    }
                },
                PmdQuickAction(PromptGlyph.Y, "Stop", style = PmdButtonStyle.DANGER) {
                    services.background { Daemon.stopManually(context) }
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
