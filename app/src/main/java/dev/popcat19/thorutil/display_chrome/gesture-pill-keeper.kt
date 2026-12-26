package dev.popcat19.thorutil.display_chrome

import dev.popcat19.thorutil.KeeperService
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
    // SystemUI can show the bar late, so look again after the immediate check.
    private val PASSES_MS = longArrayOf(100L, 600L, 1_500L)
    private const val MAX_FAILURES = 3
    private const val TAG = "ThorPill"
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var failures = 0

    val supported get() = Build.MODEL == "AYN Thor" && Build.VERSION.SDK_INT == 33

    fun requested(ctx: Context) = supported && Prefs.gesturePillHidden(ctx)

    fun set(ctx: Context, on: Boolean) {
        Prefs.setGesturePillHidden(ctx, on)
        KeeperService.sync(ctx)
    }

    fun onEvent(ctx: Context, event: FeatureEvent) {
        if (!requested(ctx)) return
        when (event) {
            is FeatureEvent.Start -> burst(ctx, "start")
            FeatureEvent.PrivilegeReady -> burst(ctx, "privilege")
            FeatureEvent.Retry -> burst(ctx, "retry")
            is FeatureEvent.Screen -> if (event.on) burst(ctx, "screen") else handler.removeCallbacksAndMessages(null)
            is FeatureEvent.Tick -> if (event.interactive()) check(ctx.applicationContext, "tick", last = true)
            else -> Unit
        }
    }

    private fun burst(ctx: Context, why: String) {
        failures = 0
        val app = ctx.applicationContext
        handler.removeCallbacksAndMessages(null)
        PASSES_MS.forEachIndexed { index, delay ->
            handler.postDelayed({ check(app, "$why+${delay}ms", index == PASSES_MS.lastIndex) }, delay)
        }
    }

    private fun check(app: Context, why: String, last: Boolean) {
        // An unknown firmware may ignore the nudge. Stop writing until the next wake.
        if (failures >= MAX_FAILURES) return
        Bg.post {
            if (!requested(app)) return@post
            var acted = false
            val bar = GesturePill().hide { acted = true }
            if (acted) Log.i(TAG, "lower bar shown at $why -> $bar")
            if (bar != GesturePill.Bar.SHOWN) failures = 0 else if (last) failures++
        }
    }
}
