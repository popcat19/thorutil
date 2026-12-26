package dev.popcat19.thorutil.settings_actions

import android.content.Context
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.VolumeLink
import dev.popcat19.thorutil.audio.AppVolumeController

// Purpose: Save volume choices and apply them for every caller.
internal object VolumeActions {
    fun setPerApp(ctx: Context, on: Boolean, done: () -> Unit = {}) {
        val app = ctx.applicationContext
        Prefs.setAppVolumeEnabled(app, on)
        KeeperService.sync(app)
        Effects.run(done) { AppVolumeController.sync(app, force = true) }
    }

    fun setMultiSound(ctx: Context, on: Boolean) {
        val app = ctx.applicationContext
        Prefs.setMultiSound(app, on)
        KeeperService.sync(app)
        Effects.run { AppVolumeController.setMultiSound(app, on) }
    }

    fun setBackCombo(ctx: Context, on: Boolean) = Prefs.setAppVolumeBackVol(ctx, on)

    fun setBottomLink(ctx: Context, on: Boolean) {
        val app = ctx.applicationContext
        Prefs.setVolumeLink(app, on)
        KeeperService.sync(app)
        if (on) resyncBottom(app)
    }

    fun setBottomOffset(ctx: Context, offset: Int) {
        val app = ctx.applicationContext
        Prefs.setVolumeOffset(app, offset)
        if (Prefs.volumeLink(app)) resyncBottom(app)
    }

    private fun resyncBottom(app: Context) = Effects.run { VolumeLink.sync(app, force = true) }
}
