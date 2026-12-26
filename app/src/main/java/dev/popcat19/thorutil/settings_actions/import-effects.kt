package dev.popcat19.thorutil.settings_actions

import android.content.Context
import dev.popcat19.thorutil.Daemon
import dev.popcat19.thorutil.Export
import dev.popcat19.thorutil.FanDaemon
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.PerfDaemon
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.audio.AppVolumeController
import dev.popcat19.thorutil.audio.AppVolumeStore
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.features.assembly

// Purpose: Bring running features in line with a restored config. Blocking, so off the main thread.
internal object ImportEffects {
    fun apply(app: Context, selected: Set<Export.Section>) {
        if (Export.Section.VOLUME in selected) {
            AppVolumeStore.reload(app)
            AppVolumeController.sync(app)
        }
        KeeperService.sync(app)
        if (Export.Section.MOUSE in selected && Daemon.state().running) Daemon.restart(app)
        if (Export.Section.FAN in selected && FanDaemon.state().running) {
            if (Prefs.fanManaged(app)) FanDaemon.restart(app) else FanDaemon.stop(app)
        }
        if (Export.Section.PERF in selected) {
            if (Prefs.perfAdaptive(app)) {
                if (!PerfDaemon.state().running) PerfDaemon.start(app)
            } else if (PerfDaemon.state().running) {
                PerfDaemon.stop(app)
            }
        }
        if (Export.Section.AYN in selected && !Prefs.aynScreenLock(app)) AynActions.unlock(app, notify = false)
        if (Export.Section.RECENTS in selected && !Prefs.recentsOverlay(app)) assembly.recents.dismiss()
        if (Export.Section.LAUNCHER in selected) assembly.home.sync(app)
        if (Export.Section.THEME in selected) assembly.home.refreshThemeIfLive()
    }
}
