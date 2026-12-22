package dev.popcat19.thorutil.features

import android.content.Context
import dev.popcat19.thorutil.*
import dev.popcat19.thorutil.amoled.ProfileController
import dev.popcat19.thorutil.amoled.ProfileStore
import dev.popcat19.thorutil.audio.AppVolumeController
import dev.popcat19.thorutil.audio.dsp.DspStore
import dev.popcat19.thorutil.display_saturation.SaturationControl
import dev.popcat19.thorutil.ram_mode.RamMode

// Purpose: Bind process, boot and service events to Android feature implementations.
private fun runtime(
    id: String,
    needed: (Context) -> Boolean = { false },
    boot: (Context) -> Boolean = { false },
    privileged: (Context) -> Boolean = { false },
    receive: (Context, FeatureEvent) -> Unit = { _, _ -> },
) = ThorFeature(id) { Contribution(lifecycle = Lifecycle(needed, boot, privileged, receive)) }

private fun audioEnabled(ctx: Context) = Prefs.appVolumeEnabled(ctx) || Prefs.multiSound(ctx)

internal val runtimeModules = listOf(
    runtime("pin", needed = { Prefs.pinManaged(it) || Prefs.imeRebindFix(it) }),
    runtime("mouse", needed = { Prefs.lockSuspend(it) || Daemon.manuallyStarted }),
    runtime("rotation", needed = {
        Prefs.rotation(it) != RotationMode.AUTO || Prefs.rotationHint(it) || Prefs.rotationLockscreenLandscape(it)
    }),
    runtime("pip", needed = { Prefs.pipFixMode(it) != PipFixMode.OFF }),
    runtime("display", needed = { ProfileStore.requested(it) }) { ctx, event ->
        when (event) {
            is FeatureEvent.Start -> ProfileController.sync(ctx, event.interactive)
            is FeatureEvent.Screen -> ProfileController.screen(event.on)
            FeatureEvent.Shutdown -> ProfileController.screen(false)
            FeatureEvent.Stop -> ProfileController.close()
            else -> Unit
        }
    },
    runtime(
        "saturation",
        boot = { SaturationControl.get(it).automatic },
        privileged = { SaturationControl.get(it).automatic },
    ) { ctx, event ->
        if (event == FeatureEvent.Boot || event == FeatureEvent.PrivilegeReady) SaturationControl.get(ctx).reapply()
    },
    runtime("ram", needed = { RamMode.needed(it) }) { ctx, event ->
        when (event) {
            is FeatureEvent.Start -> if (RamMode.needed(ctx)) RamMode.sync(ctx)
            is FeatureEvent.Screen -> if (event.on) RamMode.wake(ctx)
            else -> Unit
        }
    },
    runtime("home", needed = { Prefs.launcherHome(it) }) { ctx, event ->
        if (event == FeatureEvent.AppStarted && Prefs.launcherHome(ctx)) assembly.home.sync(ctx)
    },
    runtime("changelog") { ctx, event ->
        if (event == FeatureEvent.PackageReplaced) Changelog.notifyIfPending(ctx)
    },
    runtime("autolaunch", needed = { AutoLaunch.hasKeepAlive(it) }, boot = { AutoLaunch.list(it).isNotEmpty() }) { ctx, event ->
        when (event) {
            FeatureEvent.Boot -> AutoLaunch.runBootLaunch(ctx)
            is FeatureEvent.Tick -> if (event.count % 2 == 0 && AutoLaunch.hasKeepAlive(ctx)) {
                AutoLaunch.watchdogTick(ctx, event.interactive())
            }
            else -> Unit
        }
    },
    runtime("audio", needed = { Prefs.volumeLink(it) || audioEnabled(it) }, privileged = ::audioEnabled) { ctx, event ->
        when (event) {
            FeatureEvent.BinderLost -> AppVolumeController.onShizukuDead()
            FeatureEvent.PrivilegeReady -> AppVolumeController.sync(ctx, force = true)
            FeatureEvent.Retry -> AppVolumeController.sync(ctx)
            is FeatureEvent.Tick -> if (audioEnabled(ctx)) AppVolumeController.sync(ctx)
            else -> Unit
        }
    },
    runtime("dsp", needed = { DspStore.requested(it) }),
)
