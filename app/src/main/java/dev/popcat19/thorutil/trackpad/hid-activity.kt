package dev.popcat19.thorutil.trackpad

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import dev.popcat19.thorutil.ayn.AynActions

// Purpose: Give the HID editor a real lower-display task that can acquire Android IME focus.
class HidActivity : Activity() {
    private var deck: HidDeck? = null
    private var exit: (() -> Unit)? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val attach = pending
        if (display?.displayId != AynActions.BOTTOM || attach == null) {
            finishAndRemoveTask()
            return
        }
        pending = null
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        attach(this)
    }

    internal fun attach(view: HidDeck, onExit: () -> Unit) {
        deck = view
        exit = onExit
        setContentView(view)
        view.requestFocus()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deck?.requestIme()
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (isTopResumedActivity) deck?.resumeIme()
    }

    override fun onStop() {
        super.onStop()
        exit?.invoke()
    }

    internal fun close() {
        exit = null
        deck = null
        finishAndRemoveTask()
    }

    companion object {
        internal var pending: ((HidActivity) -> Unit)? = null

        internal fun foreground(ctx: Context) {
            val options = ActivityOptions.makeBasic().setLaunchDisplayId(AynActions.BOTTOM)
            ctx.startActivity(Intent(ctx, HidActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options.toBundle())
        }
    }
}
