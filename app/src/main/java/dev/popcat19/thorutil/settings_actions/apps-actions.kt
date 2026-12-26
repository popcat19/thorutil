package dev.popcat19.thorutil.settings_actions

import android.content.Context
import android.content.Intent
import android.provider.Settings
import dev.popcat19.thorutil.AutoLaunch
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.ManagedApp
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Rotation
import dev.popcat19.thorutil.features.assembly
import dev.popcat19.thorutil.feedback.Feedback

// Purpose: Save Home, Recents and background app choices and apply them for every caller.
internal object RecentsActions {
    private fun needsOverlay(ctx: Context) = Feedback.a11y == null && !Rotation.canOverlay(ctx)

    fun set(ctx: Context, on: Boolean, done: (overlay: Boolean) -> Unit = {}) {
        val app = ctx.applicationContext
        Prefs.setRecentsOverlay(app, on)
        if (!on) assembly.recents.dismiss() else if (needsOverlay(app)) OverlayAccess.grant(app, done)
    }

    fun open(ctx: Context, done: (overlay: Boolean) -> Unit = {}) {
        if (!needsOverlay(ctx)) {
            assembly.recents.open(ctx)
            return
        }
        OverlayAccess.grant(ctx) { granted ->
            done(granted)
            assembly.recents.open(ctx)
        }
    }
}

internal object HomeActions {
    fun set(ctx: Context, on: Boolean) = assembly.home.set(ctx, on)

    fun chooseHomeApp(ctx: Context) {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

internal object AutoLaunchActions {
    fun save(ctx: Context, apps: List<ManagedApp>) {
        AutoLaunch.save(ctx, apps)
        KeeperService.sync(ctx.applicationContext)
    }

    fun runNow(ctx: Context, done: () -> Unit = {}) {
        val app = ctx.applicationContext
        Effects.run(done) { AutoLaunch.runBootLaunch(app) }
    }

    fun whitelist(pkg: String) = Effects.run { AutoLaunch.whitelist(pkg) }
}
