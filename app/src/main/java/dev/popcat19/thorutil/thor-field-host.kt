package dev.popcat19.thorutil

import android.content.Context
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.pmd.PmdFieldHost

// Purpose: Connect PMD text fields to the keyboard pin and diagnostics.
internal object ThorFieldHost : PmdFieldHost {
    override fun log(event: String, fields: Map<String, Any?>) = DiagLog.log("settings", DiagDomain.IME, event, fields)

    override fun keyboardTarget(ctx: Context): String = PinMode.current(ctx.applicationContext).label

    override fun retargetKeyboard(ctx: Context, done: (Boolean) -> Unit) {
        val app = ctx.applicationContext
        if (PinMode.current(app) != PinMode.OFF) Bg.post { done(PinMode.rebindIme(app)) }
    }
}
