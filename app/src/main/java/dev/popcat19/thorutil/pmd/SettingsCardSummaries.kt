package dev.popcat19.thorutil.pmd

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import dev.popcat19.thorutil.AutoLaunch
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.Daemon
import dev.popcat19.thorutil.Density
import dev.popcat19.thorutil.Export
import dev.popcat19.thorutil.FanDaemon
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.PerfDaemon
import dev.popcat19.thorutil.PinMode
import dev.popcat19.thorutil.PipFixMode
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Priv
import dev.popcat19.thorutil.RotationMode
import dev.popcat19.thorutil.VolumeLink
import dev.popcat19.thorutil.audio.AppVolumeController
import dev.popcat19.thorutil.audio.AppVolumeStore
import dev.popcat19.thorutil.ayn.AynService
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.launcher.LauncherSwitch
import dev.popcat19.thorutil.ram_mode.RamMode
import dev.popcat19.thorutil.recents.RecentsOverlay

data class SettingsSummaryDeps(
    val backend: Priv.Backend,
    val pendingCount: Int,
    val inheritM3: Boolean,
    val m3SeedHue: Int?,
    val manualHue: Int,
    val dark: Boolean,
    val onBumpPrefs: () -> Unit,
    val onRequestShizuku: () -> Unit,
    val onRecheckPriv: () -> Unit,
    val onOpenChangelog: (Boolean) -> Unit,
    val onDismissPending: () -> Unit,
    val onInheritM3Change: (Boolean) -> Unit,
    val onManualHueChange: (Int) -> Unit,
    val onDarkChange: (Boolean) -> Unit,
)

object SettingsCardSummaries {
    fun summary(ctx: Context, cardId: SettingsCardId, deps: SettingsSummaryDeps): PmdCardSummary = when (cardId) {
        SettingsCardId.PRIVILEGE -> PmdCardSummary(
            title = "Privilege",
            badges = listOf(
                PmdSummaryBadge(
                    text = when (deps.backend) {
                        Priv.Backend.SHIZUKU -> "✓ SHIZUKU"
                        Priv.Backend.ROOT -> "✓ ROOT"
                        Priv.Backend.NONE -> "✗ NONE"
                    },
                    critical = deps.backend == Priv.Backend.NONE,
                ),
            ),
            peek = when (deps.backend) {
                Priv.Backend.SHIZUKU -> "Persistent Shizuku shell active"
                Priv.Backend.ROOT -> "Root shell active"
                Priv.Backend.NONE -> "Start Shizuku or use Recheck to check root"
            },
        )
        SettingsCardId.THEME -> {
            val eff = if (deps.inheritM3 && deps.m3SeedHue != null) deps.m3SeedHue else deps.manualHue
            PmdCardSummary(
                title = "PMD Theme",
                badges = listOf(
                    PmdSummaryBadge("${eff}°"),
                    PmdSummaryBadge(if (deps.dark) "DARK" else "LIGHT"),
                ),
                peek = if (deps.inheritM3 && deps.m3SeedHue != null) {
                    "Material You wallpaper seed (${deps.m3SeedHue}°)"
                } else {
                    "Manual OKLCH hue · ${deps.manualHue}°"
                },
            )
        }
        SettingsCardId.CHANGELOG -> PmdCardSummary(
            title = "Preference changelog",
            badges = if (deps.pendingCount > 0) listOf(PmdSummaryBadge("${deps.pendingCount} NEW")) else emptyList(),
            peek = if (deps.pendingCount > 0) {
                "${deps.pendingCount} opt-in preference updates waiting"
            } else {
                "Review individual opt-in settings"
            },
        )
        SettingsCardId.PROFILE -> PmdCardSummary(
            title = "Setup profile",
            peek = Prefs.profileState(ctx).label,
        )
        SettingsCardId.PIN -> {
            val managed = Prefs.pinManaged(ctx)
            val mode = Prefs.pinMode(ctx)
            val rebind = Prefs.imeRebindFix(ctx)
            PmdCardSummary(
                title = "Keep IME pin",
                badges = listOf(PmdSummaryBadge(if (managed) mode.label else "OFF")),
                peek = if (managed) {
                    "Pinned to ${mode.label}${if (rebind) " · auto-rebind on" else ""}"
                } else {
                    "Managed pin disabled · target ${mode.label}"
                },
            )
        }
        SettingsCardId.ROTATION -> {
            val mode = Prefs.rotation(ctx)
            val bottom = Prefs.rotationBottom(ctx)
            val lockLand = Prefs.rotationLockscreenLandscape(ctx)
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
        }
        SettingsCardId.PIP -> {
            val mode = Prefs.pipFixMode(ctx)
            PmdCardSummary(
                title = "Bottom screen PiP",
                badges = listOf(PmdSummaryBadge(mode.shortLabel)),
                peek = when (mode) {
                    PipFixMode.OFF -> "Stock Android 13 bottom-screen PiP behavior"
                    PipFixMode.OVERLAY -> "Tap overlay controls on bottom PiP"
                    PipFixMode.MOVE_TOP -> "Automatically moves bottom PiP to top display"
                },
            )
        }
        SettingsCardId.DSP -> PmdCardSummary(
            title = "DSP",
            peek = "Personal APO EQ and speaker-only GraphicEQ",
        )
        SettingsCardId.AMOLED -> PmdCardSummary(
            title = "AMOLED calibration",
            peek = "Preview upper-screen shadow tint from the lower screen",
        )
        SettingsCardId.GESTURE_PILL -> PmdCardSummary(
            title = "Gesture pill",
            peek = "Hide the pill without changing navigation gestures.",
        )
        SettingsCardId.DENSITY -> {
            val presets = Density.presets(ctx)
            PmdCardSummary(
                title = "Display density",
                badges = if (presets.isNotEmpty()) listOf(PmdSummaryBadge("${presets.size} presets")) else emptyList(),
                peek = if (presets.isNotEmpty()) {
                    presets.joinToString(" · ") { "${it.name} ${it.top}/${it.bottom}" }
                } else {
                    "Per-panel DPI overrides & saved presets"
                },
            )
        }
        SettingsCardId.VOLUME -> {
            val appVol = Prefs.appVolumeEnabled(ctx)
            val overrides = AppVolumeStore.all(ctx).size
            val multi = Prefs.multiSound(ctx)
            val link = Prefs.volumeLink(ctx)
            val offset = Prefs.volumeOffset(ctx)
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
        }
        SettingsCardId.AYN -> {
            val on = AynService.enabled(ctx)
            val recents = if (Prefs.aynHomeDoubleRecents(ctx)) "Home 2x" else "AYN + B"
            PmdCardSummary(
                title = "AYN combos",
                badges = listOf(PmdSummaryBadge(if (on) "ON" else "OFF")),
                peek = if (on) {
                    val trackpad = if (Prefs.aynTrackpadShortcut(ctx)) " · Trackpad on AYN + L3" else ""
                    "Recents on $recents$trackpad"
                } else {
                    "Accessibility combo service off"
                },
            )
        }
        SettingsCardId.MOUSE -> {
            val boot = Prefs.daemonOnBoot(ctx)
            val rot = Prefs.mouseRotateDpad(ctx)
            PmdCardSummary(
                title = "Mouse emulation",
                badges = listOf(PmdSummaryBadge(if (boot) "BOOT" else "MANUAL")),
                peek = "Deadzone %.2f · %.0f px/s%s".format(
                    Prefs.deadzone(ctx),
                    Prefs.pointerSpeed(ctx),
                    if (rot) " · portrait D-pad" else "",
                ),
            )
        }
        SettingsCardId.MOUSE_MAP -> PmdCardSummary(
            title = "Mouse mapping",
            peek = "L-stick pointer · R-stick scroll · Select 2x toggle",
        )
        SettingsCardId.STICK_RGB -> PmdCardSummary(
            title = "Stick RGB",
            peek = "Left and right colors · Shared brightness",
        )
        SettingsCardId.TRACKPAD -> PmdCardSummary(
            title = "Trackpad",
            peek = "Use the bottom screen to control the top pointer",
        )
        SettingsCardId.FAN -> {
            val managed = Prefs.fanManaged(ctx)
            val zeroBat = Prefs.fanZeroBattery(ctx)
            PmdCardSummary(
                title = "Fan curve",
                badges = listOf(PmdSummaryBadge(if (managed) "SMART" else "ODIN")),
                peek = if (managed) {
                    "Smoothed xo-therm curve${if (zeroBat) " · 0% battery" else ""}"
                } else {
                    "Handed over to Odin fan control"
                },
            )
        }
        SettingsCardId.PERF -> {
            val on = Prefs.perfAdaptive(ctx)
            PmdCardSummary(
                title = "Adaptive performance",
                badges = listOf(PmdSummaryBadge(if (on) "ON" else "OFF")),
                peek = if (on) "Scales Odin profile from live CPU/GPU load" else "Manual Odin performance profile",
            )
        }
        SettingsCardId.EXPERIMENTAL -> {
            val on = Prefs.experimentalShell(ctx)
            val activeHome = Prefs.launcherHome(ctx)
            val activeRecents = Prefs.recentsOverlay(ctx)
            val hasActive = activeHome || activeRecents
            PmdCardSummary(
                title = "Experimental shell",
                badges = listOf(
                    PmdSummaryBadge("WIP"),
                    PmdSummaryBadge(if (on) "ON" else "OFF"),
                ),
                peek = when {
                    on -> "Custom Home & Recents unlocked (WIP)"
                    hasActive -> "WIP cards hidden · saved prefs active"
                    else -> "Opt in to WIP custom Home & Recents"
                },
            )
        }
        SettingsCardId.RECENTS -> {
            val on = Prefs.recentsOverlay(ctx)
            val locked = Prefs.recentsLockedPackages(ctx).size
            PmdCardSummary(
                title = "Per-screen recents",
                badges = listOf(
                    PmdSummaryBadge("WIP"),
                    PmdSummaryBadge(if (on) "ON" else "OFF"),
                ),
                peek = if (on) {
                    "Dual-pane switcher${if (locked > 0) " · $locked locked" else ""}"
                } else {
                    "Stock Android Recents switcher"
                },
            )
        }
        SettingsCardId.LAUNCHER -> {
            val on = Prefs.launcherHome(ctx)
            PmdCardSummary(
                title = "Gamepad home screen",
                badges = listOf(
                    PmdSummaryBadge("WIP"),
                    PmdSummaryBadge(if (on) "ON" else "OFF"),
                ),
                peek = if (on) "Stratified bento home on both displays" else "ThorUtil home disabled",
            )
        }
        SettingsCardId.FEEDBACK -> {
            val inv = Feedback.inverted(ctx)
            PmdCardSummary(
                title = "Feedback",
                badges = listOf(PmdSummaryBadge(if (inv) "INVERT" else "STD")),
                peek = "Per-event toasts & haptics (${if (inv) "inverted" else "default"} bip/brt)",
            )
        }
        SettingsCardId.AUTOLAUNCH -> {
            val apps = AutoLaunch.list(ctx)
            PmdCardSummary(
                title = "Boot & background apps",
                badges = listOf(PmdSummaryBadge("${apps.size}")),
                peek = if (apps.isEmpty()) {
                    "No managed boot or keep-alive apps"
                } else {
                    apps.joinToString(", ") { it.label }
                },
            )
        }
        SettingsCardId.EXPORT -> PmdCardSummary(
            title = "Config",
            badges = listOf(PmdSummaryBadge("${Export.Section.entries.size} sections")),
            peek = "Backup or restore ThorUtil preferences as JSON",
        )
        SettingsCardId.RAM_MODE -> PmdCardSummary(
            title = "RAM mode",
            peek = when {
                RamMode.enabled(ctx) -> RamMode.selectedApp(ctx)?.let { "Enabled for ${RamMode.appLabel(ctx, it) ?: it}" }
                    ?: "Choose an installed app"
                RamMode.needed(ctx) -> "RAM restoration pending"
                else -> "Optional GPU-usable RAM for a selected app"
            },
        )
        SettingsCardId.DIAG -> {
            val on = Prefs.diagTelemetry(ctx)
            val stats = DiagLog.stats(ctx)
            PmdCardSummary(
                title = "Diagnostics",
                badges = listOf(PmdSummaryBadge(if (on) "ON" else "OFF")),
                peek = if (on) {
                    "Logging IME, input & layout · ${stats.eventCount} events"
                } else {
                    "Opt-in debug telemetry (JSONL + ThorDiag)"
                },
            )
        }
    }

    // Contextual quick actions bound to the currently focused card in CARDS mode
    // (and fallback in INSIDE mode when the expanded card doesn't override with draft actions).
    fun quickActions(ctx: Context, cardId: SettingsCardId, deps: SettingsSummaryDeps): List<PmdQuickAction> = when (cardId) {
        SettingsCardId.PRIVILEGE -> listOf(
            PmdQuickAction(PromptGlyph.X, "Recheck") { deps.onRecheckPriv() },
            PmdQuickAction(PromptGlyph.Y, "Shizuku") { deps.onRequestShizuku() },
        )
        SettingsCardId.THEME -> listOf(
            PmdQuickAction(PromptGlyph.X, if (deps.dark) "Light" else "Dark") { deps.onDarkChange(!deps.dark) },
            PmdQuickAction(PromptGlyph.Y, "Reset") {
                deps.onInheritM3Change(false)
                deps.onManualHueChange(PmdColor.DEFAULT_HUE)
                deps.onDarkChange(true)
            },
        )
        SettingsCardId.CHANGELOG -> buildList {
            add(
                PmdQuickAction(
                    glyph = PromptGlyph.X,
                    label = if (deps.pendingCount > 0) "Review" else "Open",
                    style = if (deps.pendingCount > 0) PmdButtonStyle.CTA else PmdButtonStyle.STANDARD,
                ) {
                    deps.onOpenChangelog(deps.pendingCount == 0)
                },
            )
            if (deps.pendingCount > 0) {
                add(PmdQuickAction(PromptGlyph.Y, "Dismiss") { deps.onDismissPending() })
            }
        }
        SettingsCardId.PIN -> {
            val managed = Prefs.pinManaged(ctx)
            val mode = Prefs.pinMode(ctx)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (managed) "Pin off" else "Pin on") {
                    val next = !managed
                    Prefs.setPin(ctx, next, mode)
                    Bg.post {
                        if (next) PinMode.apply(mode)
                        KeeperService.sync(ctx.applicationContext)
                    }
                    deps.onBumpPrefs()
                },
                PmdQuickAction(PromptGlyph.Y, "Rebind IME") {
                    Bg.post { PinMode.rebindIme(ctx) }
                },
            )
        }
        SettingsCardId.ROTATION -> {
            val mode = Prefs.rotation(ctx)
            val entries = RotationMode.entries
            val next = entries[(entries.indexOf(mode) + 1) % entries.size]
            listOf(
                PmdQuickAction(PromptGlyph.X, "→ ${next.shortLabel}") {
                    Prefs.setRotation(ctx, next)
                    KeeperService.sync(ctx.applicationContext)
                    deps.onBumpPrefs()
                },
            )
        }
        SettingsCardId.PIP -> {
            val mode = Prefs.pipFixMode(ctx)
            val entries = PipFixMode.entries
            val next = entries[(entries.indexOf(mode) + 1) % entries.size]
            listOf(
                PmdQuickAction(PromptGlyph.X, "→ ${next.shortLabel}") {
                    Prefs.setPipFixMode(ctx, next)
                    KeeperService.sync(ctx.applicationContext)
                    deps.onBumpPrefs()
                },
            )
        }
        SettingsCardId.DSP, SettingsCardId.GESTURE_PILL, SettingsCardId.AMOLED -> emptyList()
        SettingsCardId.DENSITY -> listOf(
            PmdQuickAction(PromptGlyph.Y, "Reset DPI") {
                Bg.post { Density.Panel.entries.forEach { Density.reset(it) } }
                deps.onBumpPrefs()
            },
        )
        SettingsCardId.VOLUME -> {
            val appVol = Prefs.appVolumeEnabled(ctx)
            val multi = Prefs.multiSound(ctx)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (appVol) "Apps off" else "Apps on") {
                    val next = !appVol
                    Prefs.setAppVolumeEnabled(ctx, next)
                    KeeperService.sync(ctx.applicationContext)
                    Bg.post { AppVolumeController.sync(ctx.applicationContext, force = true) }
                    deps.onBumpPrefs()
                },
                PmdQuickAction(PromptGlyph.Y, if (multi) "Multi off" else "Multi on") {
                    val next = !multi
                    Prefs.setMultiSound(ctx, next)
                    KeeperService.sync(ctx.applicationContext)
                    Bg.post { AppVolumeController.setMultiSound(ctx.applicationContext, next) }
                    deps.onBumpPrefs()
                },
            )
        }
        SettingsCardId.AYN -> {
            val on = AynService.enabled(ctx)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (on) "Turn off" else "Turn on") {
                    Bg.post {
                        AynService.set(ctx, !on)
                        Handler(Looper.getMainLooper()).post { deps.onBumpPrefs() }
                    }
                },
            )
        }
        SettingsCardId.MOUSE -> listOf(
            PmdQuickAction(PromptGlyph.X, "Toggle") {
                Bg.post {
                    if (Daemon.state().running) Daemon.toggle() else Daemon.startManually(ctx)
                }
            },
            PmdQuickAction(PromptGlyph.Y, "Stop", style = PmdButtonStyle.DANGER) {
                Bg.post { Daemon.stopManually(ctx) }
            },
        )
        SettingsCardId.MOUSE_MAP, SettingsCardId.STICK_RGB, SettingsCardId.TRACKPAD -> emptyList()
        SettingsCardId.FAN -> {
            val managed = Prefs.fanManaged(ctx)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (managed) "Smart off" else "Smart on") {
                    val next = !managed
                    Prefs.setFanManaged(ctx, next)
                    Bg.post {
                        if (next) FanDaemon.start(ctx, forceTakeover = true) else FanDaemon.stop(ctx)
                        KeeperService.sync(ctx.applicationContext)
                    }
                    deps.onBumpPrefs()
                },
            )
        }
        SettingsCardId.PERF -> {
            val on = Prefs.perfAdaptive(ctx)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (on) "Adaptive off" else "Adaptive on") {
                    val next = !on
                    Prefs.setPerfAdaptive(ctx, next)
                    Bg.post {
                        if (next) PerfDaemon.start(ctx) else PerfDaemon.stop(ctx)
                        KeeperService.sync(ctx.applicationContext)
                    }
                    deps.onBumpPrefs()
                },
            )
        }
        SettingsCardId.EXPERIMENTAL -> {
            val on = Prefs.experimentalShell(ctx)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (on) "Hide WIP" else "Unlock WIP") {
                    Prefs.setExperimentalShell(ctx, !on)
                    deps.onBumpPrefs()
                },
            )
        }
        SettingsCardId.RECENTS -> {
            val on = Prefs.recentsOverlay(ctx)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (on) "Turn off" else "Turn on") {
                    val next = !on
                    Prefs.setRecentsOverlay(ctx, next)
                    if (!next) RecentsOverlay.dismiss()
                    deps.onBumpPrefs()
                },
                PmdQuickAction(PromptGlyph.Y, "Open now") {
                    RecentsOverlay.open(ctx)
                },
            )
        }
        SettingsCardId.LAUNCHER -> {
            val on = Prefs.launcherHome(ctx)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (on) "Turn off" else "Turn on") {
                    LauncherSwitch.set(ctx, !on)
                    deps.onBumpPrefs()
                },
                PmdQuickAction(PromptGlyph.Y, "Home app") {
                    runCatching {
                        ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
            )
        }
        SettingsCardId.FEEDBACK -> listOf(
            PmdQuickAction(PromptGlyph.X, "Invert") {
                val next = !Feedback.inverted(ctx)
                Feedback.setInverted(ctx, next)
                Feedback.buzz(ctx, Feedback.hapticFor(ctx, true))
                deps.onBumpPrefs()
            },
            PmdQuickAction(PromptGlyph.Y, "Test") {
                Feedback.buzz(ctx, Feedback.hapticFor(ctx, true))
            },
        )
        SettingsCardId.AUTOLAUNCH -> {
            val apps = AutoLaunch.list(ctx)
            if (apps.isNotEmpty()) {
                listOf(
                    PmdQuickAction(PromptGlyph.X, "Run now") {
                        Bg.post { AutoLaunch.runBootLaunch(ctx) }
                    },
                )
            } else {
                emptyList()
            }
        }
        SettingsCardId.EXPORT, SettingsCardId.PROFILE, SettingsCardId.RAM_MODE -> emptyList()
        SettingsCardId.DIAG -> {
            val on = Prefs.diagTelemetry(ctx)
            listOf(
                PmdQuickAction(PromptGlyph.X, if (on) "Log off" else "Log on") {
                    DiagLog.setEnabled(ctx, !on)
                    deps.onBumpPrefs()
                },
                PmdQuickAction(PromptGlyph.Y, "Snapshot", enabled = on) {
                    DiagLog.logSnapshot(ctx, "settings", "quick_action")
                    deps.onBumpPrefs()
                },
            )
        }
    }
}
