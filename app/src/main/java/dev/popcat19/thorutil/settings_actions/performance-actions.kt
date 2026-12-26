package dev.popcat19.thorutil.settings_actions

import android.content.Context
import dev.popcat19.thorutil.FanDaemon
import dev.popcat19.thorutil.KeeperService
import dev.popcat19.thorutil.PerfDaemon
import dev.popcat19.thorutil.Prefs

// Purpose: Save fan and performance choices and apply them for every caller.
internal data class FanTuning(
    val curve: String,
    val tau: Float,
    val hyst: Float,
    val slewUp: Float,
    val slewDown: Float,
    val guardC: Float,
    val guardS: Int,
    val zeroBattery: Boolean,
    val zeroOffC: Float,
    val zeroOnC: Float,
)

internal object FanActions {
    fun setManaged(ctx: Context, on: Boolean) {
        val app = ctx.applicationContext
        Prefs.setFanManaged(app, on)
        Effects.run {
            if (on) FanDaemon.start(app, forceTakeover = true) else FanDaemon.stop(app)
            KeeperService.sync(app)
        }
    }

    fun setZeroBattery(ctx: Context, on: Boolean) {
        Prefs.setFanZeroBattery(ctx, on)
        restartIfManaged(ctx)
    }

    fun save(ctx: Context, tuning: FanTuning) {
        with(tuning) {
            Prefs.setFanCurve(ctx, curve)
            Prefs.setFanTau(ctx, tau)
            Prefs.setFanHyst(ctx, hyst)
            Prefs.setFanSlewUp(ctx, slewUp)
            Prefs.setFanSlewDown(ctx, slewDown)
            Prefs.setFanGuardC(ctx, guardC)
            Prefs.setFanGuardS(ctx, guardS)
            Prefs.setFanZeroBattery(ctx, zeroBattery)
            Prefs.setFanZeroOffC(ctx, zeroOffC)
            Prefs.setFanZeroOnC(ctx, zeroOnC)
        }
        restartIfManaged(ctx)
    }

    private fun restartIfManaged(ctx: Context) {
        val app = ctx.applicationContext
        if (Prefs.fanManaged(app)) Effects.run { FanDaemon.restart(app) }
    }
}

internal object PerfActions {
    fun setAdaptive(ctx: Context, on: Boolean) {
        val app = ctx.applicationContext
        Prefs.setPerfAdaptive(app, on)
        Effects.run {
            if (on) PerfDaemon.start(app) else PerfDaemon.stop(app)
            KeeperService.sync(app)
        }
    }
}
