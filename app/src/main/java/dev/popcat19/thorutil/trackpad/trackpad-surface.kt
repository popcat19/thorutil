package dev.popcat19.thorutil.trackpad

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.R
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.pmd.PmdFonts
import dev.popcat19.thorutil.pmd.PmdPalette
import dev.popcat19.thorutil.pmd.PmdPrompts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

// Purpose: Attach the lower touch surface and reserve keyboard focus for the HID deck.
internal class TrackpadSurface(private val ctx: Context, private val onExit: () -> Unit) {
    private val displays = ctx.getSystemService(DisplayManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var content: View? = null
    private var activity: HidActivity? = null
    private var bottomRotation: Int? = null
    private var bottomBounds: Rect? = null
    private var registered = false
    private val pointerRouting = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            if (Settings.Global.getInt(ctx.contentResolver, DESKTOP_MODE, 0) != 0) onExit()
        }
    }
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onExit()
    }
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != AynActions.BOTTOM) return
            val display = displays.getDisplay(displayId)
            val wm = content?.context?.getSystemService(WindowManager::class.java) ?: return
            if (display?.state != Display.STATE_ON || display.rotation != bottomRotation ||
                wm.maximumWindowMetrics.bounds != bottomBounds
            ) onExit()
        }
        override fun onDisplayRemoved(displayId: Int) {
            if (displayId == AynActions.BOTTOM) onExit()
        }
    }

    suspend fun show(
        palette: PmdPalette,
        absolute: Boolean,
        hid: Boolean,
        createTouch: (Context) -> View,
    ): Boolean {
        val display = displays.getDisplay(AynActions.BOTTOM) ?: return false
        if (display.state != Display.STATE_ON || ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return false
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val wc = ctx.createDisplayContext(display).createWindowContext(type, null)
        val wm = wc.getSystemService(WindowManager::class.java)
        val full = WindowManager.LayoutParams.MATCH_PARENT
        val bounds = wm.maximumWindowMetrics.bounds
        if (bounds.width() <= 0 || bounds.height() <= 1) return false
        val opacity = Prefs.trackpadAltOpacity(ctx)
        val background = ColorUtils.setAlphaComponent(palette.base00Argb, (opacity * 255 + 50) / 100)
        bottomRotation = display.rotation
        bottomBounds = bounds
        ContextCompat.registerReceiver(ctx, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
        displays.registerDisplayListener(displayListener, main)
        ctx.contentResolver.registerContentObserver(Settings.Global.getUriFor(DESKTOP_MODE), false, pointerRouting)
        if (hid) {
            // A focusable overlay alone leaves Android's active IME client on the upper display.
            val attached = CompletableDeferred<Boolean>()
            HidActivity.pending = { host ->
                activity = host
                val deck = createTouch(host) as HidDeck
                deck.setBackgroundColor(background)
                content = deck
                host.attach(deck, onExit)
                attached.complete(true)
            }
            HidActivity.foreground(ctx)
            return withTimeoutOrNull(3500L) { attached.await() } == true
        }
        val title = wc.getString(R.string.trackpad_surface_title)
        val shortcut = wc.getString(if (Feedback.a11y != null && Prefs.aynTrackpadShortcut(ctx)) {
            R.string.trackpad_exit_shortcut
        } else R.string.trackpad_exit_gesture)
        val hint = if (absolute) null else wc.getString(R.string.trackpad_center_hint, title, shortcut)
        val params = WindowManager.LayoutParams(
            full, full, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or WindowManager.LayoutParams.FLAG_SPLIT_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            this.title = "ThorUtil Trackpad"
            gravity = Gravity.TOP or Gravity.getAbsoluteGravity(Gravity.START, View.LAYOUT_DIRECTION_LTR)
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        val root = FrameLayout(wc).apply {
            setBackgroundColor(background)
            addView(createTouch(wc), FrameLayout.LayoutParams(full, full))
            if (hint != null && opacity > 0) {
                addView(TextView(wc).apply {
                    text = hint
                    setTextColor(palette.base05Argb)
                    typeface = PmdFonts.fredokaTypeface(wc, 500)
                    textSize = 14f
                    this.gravity = Gravity.CENTER
                    val padding = PmdPrompts.dp(wc, 12)
                    setPadding(padding, padding, padding, padding)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, FrameLayout.LayoutParams(full, WindowManager.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            }
        }
        wm.addView(root, params)
        content = root
        return true
    }

    fun pointerReleased() {
        (content as? HidDeck)?.pointerReleased()
    }

    fun close() {
        if (registered) {
            ctx.unregisterReceiver(screenOff)
            displays.unregisterDisplayListener(displayListener)
            ctx.contentResolver.unregisterContentObserver(pointerRouting)
            registered = false
        }
        HidActivity.pending = null
        val view = content ?: return
        content = null
        activity?.let {
            activity = null
            it.close()
            return
        }
        view.context.getSystemService(WindowManager::class.java).removeViewImmediate(view)
    }

    companion object {
        const val DESKTOP_MODE = "force_desktop_mode_on_external_displays"
    }
}
