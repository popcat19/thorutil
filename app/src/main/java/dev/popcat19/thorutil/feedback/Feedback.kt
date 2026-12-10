package dev.popcat19.thorutil.feedback

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.graphics.PixelFormat
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.pmd.PmdDisplayScale

enum class FeedbackType(val key: String, val label: String) {
    MOUSE("mouse", "Mouse mode"),
    POINTER("pointer", "Pointer screen"),
    FOCUS("focus", "Pad focus"),
    WINDOWS("windows", "Window swap"),
    PREV_APP("prev_app", "Previous app"),
    HOME("home", "Home on screen"),
    RECENTS("recents", "Recents toggle"),
    SCREEN_LOCK("screen_lock", "Screen lock"),
    ROTATION("rotation", "Rotation"),
    BRIGHTNESS("brightness", "Brightness"),
    APP_VOLUME("app_volume", "App volume"),
}

// The Thor motor plays only two distinct effects: click/heavy (bip) and tick/double (brt).
// Bip means true: on, top (main) screen, Auto rotation. Brt means false or a plain action.
enum class Haptic(val id: Int) {
    BIP(VibrationEffect.EFFECT_CLICK),
    BRT(VibrationEffect.EFFECT_TICK),
}

object Feedback {
    private data class ActiveToast(val wm: WindowManager, val view: TextView, val display: Int)

    private val main = Handler(Looper.getMainLooper())
    private var last: ActiveToast? = null
    private val hide = Runnable { dismiss() }

    // Set by AynKeyService; its accessibility overlays survive HIDE_NON_SYSTEM_OVERLAY_WINDOWS
    // (e.g. the Bluetooth settings page), which hides plain app overlays on every display.
    @Volatile var a11y: Context? = null

    private fun sp(ctx: Context) = Prefs.prefs(ctx)

    fun toastOn(ctx: Context, t: FeedbackType) = sp(ctx).getBoolean("fb_toast_${t.key}", true)
    fun hapticOn(ctx: Context, t: FeedbackType) = sp(ctx).getBoolean("fb_haptic_${t.key}", true)
    fun inverted(ctx: Context) = sp(ctx).getBoolean("fb_haptic_invert", false)
    fun setToast(ctx: Context, t: FeedbackType, on: Boolean) = sp(ctx).edit().putBoolean("fb_toast_${t.key}", on).apply()
    fun setHaptic(ctx: Context, t: FeedbackType, on: Boolean) = sp(ctx).edit().putBoolean("fb_haptic_${t.key}", on).apply()
    fun setInverted(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("fb_haptic_invert", on).apply()

    fun hapticFor(ctx: Context, value: Boolean) = if (value != inverted(ctx)) Haptic.BIP else Haptic.BRT

    // System toasts are dropped while notifications are denied, so draw an overlay
    // on the screen the action concerns instead.
    fun show(ctx: Context, t: FeedbackType, text: String, value: Boolean, display: Int = 0) {
        val app = ctx.applicationContext
        if (hapticOn(app, t)) buzz(app, hapticFor(app, value))
        if (!toastOn(app, t)) return
        message(app, text, display)
    }

    internal fun message(ctx: Context, text: String, display: Int) {
        val app = ctx.applicationContext
        main.post { toast(app, text, display) }
    }

    private fun toast(app: Context, text: String, display: Int) {
        val cur = last
        if (cur != null && cur.display == display) {
            cur.view.text = text
            main.removeCallbacks(hide)
            main.postDelayed(hide, 1500)
            return
        }
        dismiss()
        val svc = a11y
        val base = svc ?: app.takeIf { Settings.canDrawOverlays(it) } ?: return
        val type = if (svc != null) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val d = app.getSystemService(DisplayManager::class.java).getDisplay(display) ?: return
        val rawDc = base.createDisplayContext(d).createWindowContext(type, null)
        val dc = PmdDisplayScale.wrapContext(rawDc)
        val dp = dc.resources.displayMetrics.density
        val v = TextView(dc).apply {
            this.text = text
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setBackgroundResource(R.drawable.bg_toast)
            setPadding((20 * dp).toInt(), (10 * dp).toInt(), (20 * dp).toInt(), (10 * dp).toInt())
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (64 * dp).toInt()
            alpha = 0.8f
            windowAnimations = android.R.style.Animation_Toast
            title = "ThorUtil toast"
        }
        val wm = rawDc.getSystemService(WindowManager::class.java)
        runCatching { wm.addView(v, lp) }.onSuccess {
            last = ActiveToast(wm, v, display)
            main.postDelayed(hide, 1500)
        }
    }

    private fun dismiss() {
        main.removeCallbacks(hide)
        last?.let { cur -> runCatching { cur.wm.removeView(cur.view) } }
        last = null
    }

    fun buzz(ctx: Context, h: Haptic) {
        val v = ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
        // Hardware feedback usage is not dropped for background callers.
        v.vibrate(
            VibrationEffect.createPredefined(h.id),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK),
        )
    }
}
