package dev.popcat19.thorutil.settings_actions

import android.content.Context
import dev.popcat19.thorutil.Daemon
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.PinMode
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.ayn.AynService

// Purpose: Save keyboard pin, mouse and AYN choices and apply them for every caller.
internal object PinActions {
    // The tile also releases the system pin when it turns off. The card leaves it as it is.
    fun set(
        ctx: Context,
        managed: Boolean,
        mode: PinMode,
        apply: PinMode? = mode.takeIf { managed },
        done: () -> Unit = {},
    ) {
        val app = ctx.applicationContext
        Prefs.setPin(app, managed, mode)
        Effects.run(done) {
            apply?.let { PinMode.apply(it) }
            KeeperService.sync(app)
        }
    }

    fun setAutoRebind(ctx: Context, on: Boolean) {
        Prefs.setImeRebindFix(ctx, on)
        KeeperService.sync(ctx.applicationContext)
    }

    fun rebind(ctx: Context, done: () -> Unit = {}) {
        val app = ctx.applicationContext
        Effects.run(done) { PinMode.rebindIme(app) }
    }
}

internal object MouseActions {
    fun toggle(ctx: Context, done: () -> Unit = {}) {
        val app = ctx.applicationContext
        Effects.run(done) { if (Daemon.state().running) Daemon.toggle() else Daemon.startManually(app) }
    }

    fun stop(ctx: Context, done: () -> Unit = {}) {
        val app = ctx.applicationContext
        Effects.run(done) { Daemon.stopManually(app) }
    }

    fun setKeepRunning(ctx: Context, on: Boolean) {
        Prefs.setDaemonOnBoot(ctx, on)
        KeeperService.sync(ctx.applicationContext)
    }

    fun setLockSuspend(ctx: Context, on: Boolean) {
        Prefs.setLockSuspend(ctx, on)
        KeeperService.sync(ctx.applicationContext)
    }

    fun setWithTrackpad(ctx: Context, on: Boolean) = Prefs.setMouseWithTrackpad(ctx, on)

    fun setPassFaceButtons(ctx: Context, on: Boolean, done: () -> Unit = {}) {
        val app = ctx.applicationContext
        Prefs.setMousePassFaceButtons(app, on)
        Effects.run(done) { Daemon.applyButtonMapping(app) }
    }

    // The daemon reads the settings changed here only when it starts.
    fun saveAndRestart(ctx: Context, done: () -> Unit = {}, write: (Context) -> Unit) {
        val app = ctx.applicationContext
        write(app)
        Effects.run(done) { if (Daemon.state().running) Daemon.restart(app) }
    }
}

internal object AynSettings {
    fun setService(ctx: Context, on: Boolean, done: () -> Unit = {}) {
        val app = ctx.applicationContext
        Effects.run(done) { AynService.set(app, on) }
    }

    fun setScreenLock(ctx: Context, on: Boolean) {
        Prefs.setAynScreenLock(ctx, on)
        if (!on) unlock(ctx, notify = false)
    }

    fun unlock(ctx: Context, notify: Boolean, done: () -> Unit = {}) {
        val app = ctx.applicationContext
        Effects.run(done) { AynActions.unlock(app, notify = notify) }
    }
}
