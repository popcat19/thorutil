package dev.popcat19.thorutil.features

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
                title = "Mouse emulation",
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
        card = SettingsCardId.MOUSE_MAP,
        summary = {
            PmdCardSummary(
                title = "Mouse mapping",
                peek = "L-stick pointer · R-stick scroll · Select 2x toggle",
            )
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
                Text("Left stick → pointer, right stick → scroll", style = MaterialTheme.typography.bodySmall)
                Text("A → left, X → right, R3 → middle, B → back, Y → forward", style = MaterialTheme.typography.bodySmall)
                Text("Hold R3 + left stick → middle-drag pan", style = MaterialTheme.typography.bodySmall)
                Text("Double-press Select → toggle mouse mode", style = MaterialTheme.typography.bodySmall)
                Text("Disable Odin mapping's own mouse mode while this runs.", style = MaterialTheme.typography.bodySmall)
                OdinShortcutRow()
            }
        },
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
