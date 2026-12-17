// Purpose: Run the selected profile at low OS brightness while both panels are awake.
package dev.popcat19.thorutil.amoled

import android.app.Application
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// KeeperService and CalibrationActivity call this on the main thread.
internal object ProfileController {
    private val handler = Handler(Looper.getMainLooper())
    private val tick = Runnable { refresh() }
    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = refresh()
    }
    private var app: Application? = null
    private var profile: GammaProfile? = null
    private var client: CalibrationSession? = null
    private var preview = false
    private var awake = false
    var status by mutableStateOf("Off")
        private set

    fun sync(ctx: Context, interactive: Boolean) {
        val selected = if (ProfileStore.requested(ctx)) ProfileStore.active(ctx)?.let { ProfileStore.read(ctx, it) } else null
        if (selected == null) {
            close()
            return
        }
        if (app == null) {
            app = ctx.applicationContext as Application
            ctx.applicationContext.contentResolver.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, observer)
        }
        profile = selected
        awake = interactive
        refresh()
    }

    fun screen(on: Boolean) {
        awake = on
        refresh()
    }

    fun previewing(active: Boolean) {
        preview = active
        refresh()
    }

    fun close() {
        app?.contentResolver?.unregisterContentObserver(observer)
        app = null
        profile = null
        pause("Off")
    }

    private fun pause(reason: String) {
        handler.removeCallbacks(tick)
        client?.close()
        client = null
        status = reason
    }

    private fun refresh() {
        handler.removeCallbacks(tick)
        val ctx = app ?: return
        val preset = profile ?: return
        if (preview) return pause("Paused for calibration")
        if (!awake) return pause("Asleep")
        val level = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
        val target = preset.at(level) ?: return pause(if (level in 1..255) "Stock at this brightness" else "Brightness unavailable")
        if (!ctx.bothOn()) {
            pause("Waiting for both screens")
            handler.postDelayed(tick, 2000)
            return
        }
        val current = client ?: CalibrationSession(ctx.applicationInfo.nativeLibraryDir, background = true).also { next ->
            client = next
            next.update(target)
            next.start { clean ->
                handler.post {
                    if (!clean) Log.w("ThorGamma", "Profile startup or restoration failed")
                    if (client === next) {
                        pause("Unavailable. Check root and display state.")
                        handler.postDelayed(tick, 30000)
                    }
                }
            }
        }
        current.update(target)
        status = if (current.verified == target) "${target.strength}% strength" else "Applying…"
        handler.postDelayed(tick, 350)
    }
}
