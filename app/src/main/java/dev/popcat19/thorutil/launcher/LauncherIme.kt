package dev.popcat19.thorutil.launcher

import android.content.Context
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.PinMode
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Priv
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog

// Bottom home cannot hide a keyboard owned by the top screen (hideSoftInput only reaches our own
// window), so a tap or launch there sends Back to the screen holding the IME instead.
object LauncherIme {
    private fun imeShown(): Boolean =
        Priv.sh("dumpsys input_method | grep -m1 'mInputShown='").out.contains("mInputShown=true")

    fun dismissOther(ctx: Context) {
        if (!Prefs.launcherImeDismiss(ctx)) return
        val app = ctx.applicationContext
        Bg.post {
            val shown = imeShown()
            if (!shown) return@post
            val pinned = PinMode.current(app)
            val target = when (pinned) {
                PinMode.BOTTOM -> {
                    DiagLog.log("home", DiagDomain.IME, "dismiss_other_skip", mapOf("pin" to pinned.label))
                    return@post
                }
                PinMode.TOP, PinMode.OFF -> AynActions.TOP
            }
            val r = Priv.sh("input -d $target keyevent BACK")
            DiagLog.log(
                "home",
                DiagDomain.IME,
                "dismiss_other_back",
                mapOf("pin" to pinned.label, "target" to target, "code" to r.code),
            )
        }
    }
}
