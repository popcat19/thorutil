package dev.popcat19.thorutil.features

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import dev.popcat19.thorutil.*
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
                PmdCardHeader(
                    title = "Privilege",
                    trailing = {
                        PmdBadge(
                            text = when (backend) {
                                Priv.Backend.SHIZUKU -> "✓ SHIZUKU"
                                Priv.Backend.ROOT -> "✓ ROOT"
                                Priv.Backend.NONE -> "✗ NONE"
                            },
                            critical = backend == Priv.Backend.NONE,
                        )
                    },
                )
                Text(
                    when (backend) {
                        Priv.Backend.SHIZUKU -> "Persistent Shizuku shell active."
                        Priv.Backend.ROOT -> "Root shell active."
                        Priv.Backend.NONE -> "Start Shizuku and grant access, or use Recheck to check root."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
                    PmdButton("Request Shizuku", onClick = onRequestShizuku)
                    PmdButton("Recheck", onClick = onRecheckPriv)
                }
            }
        },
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
            PmdThemeCard(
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
                PmdCardHeader(
                    title = "Preference changelog",
                    trailing = if (pendingCount > 0) {
                        { PmdBadge("$pendingCount NEW") }
                    } else null,
                )
                Text(
                    if (pendingCount > 0) {
                        "Legacy defaults stay intact until opted in. Review and cherry-pick any new behaviors."
                    } else {
                        "Review all opt-in preference changes or re-apply defaults at any time."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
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
        card = SettingsCardId.PROFILE,
        summary = {
            PmdCardSummary(
                title = "Setup profile",
                peek = Prefs.profileState(context).label,
            )
        },
        content = { ProfileCard(Prefs.profileState(context), onReviewProfile) },
    ),
)
