package dev.popcat19.thorutil.settings_actions

import android.content.Context
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.PipFixMode
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Rotation
import dev.popcat19.thorutil.RotationMode

// Purpose: Save rotation and PiP choices and apply them for every caller.
internal object OverlayAccess {
    fun grant(ctx: Context, done: (Boolean) -> Unit = {}) {
        val app = ctx.applicationContext
        Effects.run({ done(Rotation.canOverlay(app)) }) { Rotation.grantOverlay(app) }
    }
}

internal object RotationActions {
    fun setMode(ctx: Context, mode: RotationMode) = save(ctx) { Prefs.setRotation(ctx, mode) }
    fun setHint(ctx: Context, on: Boolean) = save(ctx) { Prefs.setRotationHint(ctx, on) }
    fun setBottomFollows(ctx: Context, on: Boolean) = save(ctx) { Prefs.setRotationBottom(ctx, on) }
    fun setLockscreenLandscape(ctx: Context, on: Boolean) = save(ctx) { Prefs.setRotationLockscreenLandscape(ctx, on) }
    fun setReverseInCycle(ctx: Context, on: Boolean) = Prefs.setRotationReverseInCycle(ctx, on)

    private fun save(ctx: Context, write: () -> Unit) {
        write()
        KeeperService.sync(ctx.applicationContext)
    }
}

internal object PipActions {
    fun setMode(ctx: Context, mode: PipFixMode, done: (overlay: Boolean) -> Unit = {}) {
        val app = ctx.applicationContext
        Prefs.setPipFixMode(app, mode)
        if (mode == PipFixMode.OVERLAY && !Rotation.canOverlay(app)) grantOverlay(app, done) else KeeperService.sync(app)
    }

    fun grantOverlay(ctx: Context, done: (overlay: Boolean) -> Unit = {}) {
        val app = ctx.applicationContext
        OverlayAccess.grant(app) { granted ->
            KeeperService.sync(app)
            done(granted)
        }
    }
}
