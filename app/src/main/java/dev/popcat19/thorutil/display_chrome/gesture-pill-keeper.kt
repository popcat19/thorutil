package dev.popcat19.thorutil.display_chrome

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.features.FeatureEvent

// Purpose: Keep the lower gesture bar hidden when firmware shows it again after boot, wake or unlock.
internal object GesturePillKeeper {
    private const val SETTLE_MS = 1_500L
    private const val MAX_FAILURES = 3
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var failures = 0

    val supported get() = Build.MODEL == "AYN Thor" && Build.VERSION.SDK_INT == 33

    fun requested(ctx: Context) = supported && Prefs.gesturePillHidden(ctx)

    fun onEvent(ctx: Context, event: FeatureEvent) {
        if (!requested(ctx)) return
        when (event) {
            is FeatureEvent.Start, FeatureEvent.PrivilegeReady, FeatureEvent.Retry -> schedule(ctx, fresh = true)
            is FeatureEvent.Screen -> if (event.on) schedule(ctx, fresh = true) else handler.removeCallbacksAndMessages(null)
            is FeatureEvent.Tick -> if (event.interactive()) schedule(ctx, fresh = false)
            else -> Unit
        }
    }

    private fun schedule(ctx: Context, fresh: Boolean) {
        if (fresh) failures = 0
        // An unknown firmware may ignore the nudge. Stop writing until the next wake.
        if (failures >= MAX_FAILURES) return
        val app = ctx.applicationContext
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            Bg.post {
                if (!requested(app)) return@post
                if (GesturePill().hide() == GesturePill.Bar.SHOWN) {
                    failures++
                    Log.w("ThorPill", "lower bar still shown ($failures/$MAX_FAILURES)")
                } else failures = 0
            }
        }, SETTLE_MS)
    }
}
