package dev.popcat19.thorutil.features

import dev.popcat19.thorutil.settings_actions.AutoLaunchActions
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import dev.popcat19.thorutil.*
import dev.popcat19.thorutil.diag.DiagCard
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.feedback.FeedbackCard
import dev.popcat19.thorutil.onboarding.ProfileCard
import dev.popcat19.thorutil.pmd.*

// Purpose: Bind system card summaries, shortcuts and expanded PMD content.
internal val systemFeatures = listOf(
    SettingsFeature(
        card = SettingsCardId.PRIVILEGE,
        summary = {
            PmdCardSummary(
                title = "Privilege",
                badges = listOf(
                    PmdSummaryBadge(
                        text = when (backend) {
                            Priv.Backend.SHIZUKU -> "✓ SHIZUKU"
                            Priv.Backend.ROOT -> "✓ ROOT"
                            Priv.Backend.NONE -> "✗ NONE"
                        },
                        critical = backend == Priv.Backend.NONE,
                    ),
                ),
                peek = when (backend) {
                    Priv.Backend.SHIZUKU -> "Persistent Shizuku shell active"
                    Priv.Backend.ROOT -> "Root shell active"
                    Priv.Backend.NONE -> "Start Shizuku or use Recheck to check root"
                },
            )
        },
        actions = {
            listOf(
                PmdQuickAction(PromptGlyph.X, "Recheck") { onRecheckPriv() },
                PmdQuickAction(PromptGlyph.Y, "Shizuku") { onRequestShizuku() },
            )
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
                Text(
                    when (backend) {
                        Priv.Backend.SHIZUKU -> "Persistent Shizuku shell active."
                        Priv.Backend.ROOT -> "Root shell active."
                        Priv.Backend.NONE -> "Start Shizuku and grant access, or use Recheck to check root."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                PmdActionRow {
                    PmdButton("Request Shizuku", onClick = onRequestShizuku)
                    PmdButton("Recheck", onClick = onRecheckPriv)
                }
            }
        },
    ),
    SettingsFeature(
        card = SettingsCardId.PROFILE,
        summary = {
            PmdCardSummary(
                title = "Setup profile",
                peek = Prefs.profileState(context).label,
            )
        },
        content = { ProfileCard(Prefs.profileState(context), onReviewProfile) },
    ),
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
                        AutoLaunchActions.runNow(context)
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
        card = SettingsCardId.THEME,
        summary = {
            val eff = if (inheritM3 && m3SeedHue != null) m3SeedHue else manualHue
            PmdCardSummary(
                title = "PMD Theme",
                badges = listOf(
                    PmdSummaryBadge("${eff}°"),
                    PmdSummaryBadge(if (dark) "DARK" else "LIGHT"),
                ),
                peek = if (inheritM3 && m3SeedHue != null) {
                    "Material You wallpaper seed (${m3SeedHue}°)"
                } else {
                    "Manual OKLCH hue · ${manualHue}°"
                },
            )
        },
        actions = {
            listOf(
                PmdQuickAction(PromptGlyph.X, if (dark) "Light" else "Dark") { onDarkChange(!dark) },
                PmdQuickAction(PromptGlyph.Y, "Reset") {
                    onInheritM3Change(false)
                    onManualHueChange(PmdColor.DEFAULT_HUE)
                    onDarkChange(true)
                },
            )
        },
        content = {
            ThemeCard(
                inheritM3 = inheritM3,
                m3Hue = m3SeedHue,
                manualHue = manualHue,
                dark = dark,
                onInheritM3Change = onInheritM3Change,
                onManualHueChange = onManualHueChange,
                onDarkChange = onDarkChange,
            )
        },
    ),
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
        card = SettingsCardId.CHANGELOG,
        summary = {
            PmdCardSummary(
                title = "Preference changelog",
                badges = if (pendingCount > 0) listOf(PmdSummaryBadge("${pendingCount} NEW")) else emptyList(),
                peek = if (pendingCount > 0) {
                    "${pendingCount} opt-in preference updates waiting"
                } else {
                    "Review individual opt-in settings"
                },
            )
        },
        actions = {
            buildList {
                add(
                    PmdQuickAction(
                        glyph = PromptGlyph.X,
                        label = if (pendingCount > 0) "Review" else "Open",
                        style = if (pendingCount > 0) PmdButtonStyle.CTA else PmdButtonStyle.STANDARD,
                    ) {
                        onOpenChangelog(pendingCount == 0)
                    },
                )
                if (pendingCount > 0) {
                    add(PmdQuickAction(PromptGlyph.Y, "Dismiss") { onDismissPending() })
                }
            }
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
                Text(
                    if (pendingCount > 0) {
                        "Legacy defaults stay intact until opted in. Review and cherry-pick any new behaviors."
                    } else {
                        "Review all opt-in preference changes or re-apply defaults at any time."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                PmdActionRow {
                    PmdButton(
                        text = if (pendingCount > 0) "Review changes" else "Open changelog",
                        style = if (pendingCount > 0) PmdButtonStyle.CTA else PmdButtonStyle.STANDARD,
                        onClick = { onOpenChangelog(pendingCount == 0) },
                    )
                    if (pendingCount > 0) {
                        PmdButton("Dismiss", onClick = onDismissPending)
                    }
                }
            }
        },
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
)
