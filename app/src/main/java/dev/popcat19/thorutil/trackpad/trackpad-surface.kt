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

// Purpose: Attach the bottom-screen touch surface without taking keyboard focus.
internal class TrackpadSurface(private val ctx: Context, private val onExit: () -> Unit) {
    private val displays = ctx.getSystemService(DisplayManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val layouts = mutableListOf<View>()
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
            val wm = layouts.firstOrNull()?.context?.getSystemService(WindowManager::class.java)
            if (display?.state != Display.STATE_ON || display.rotation != bottomRotation ||
                wm?.maximumWindowMetrics?.bounds != bottomBounds
            ) onExit()
        }
        override fun onDisplayRemoved(displayId: Int) {
            if (displayId == AynActions.BOTTOM) onExit()
        }
    }

    fun show(
        palette: PmdPalette,
        aimPlacement: AbsoluteAimMap.Placement?,
        mirrored: Boolean,
        tapLabel: Int?,
        createTap: ((Context) -> View)?,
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
        val areas = aimPlacement?.let {
            AbsoluteAimMap.bottomLayout(bounds.width(), bounds.height(), it, buttonsOnly = createTap == null)
        }
        val opacity = Prefs.trackpadAltOpacity(ctx)
        val background = ColorUtils.setAlphaComponent(palette.base00Argb, (opacity * 255 + 50) / 100)
        fun attach(view: View, area: AbsoluteAimMap.Region?, title: String, hint: String?) {
            val params = WindowManager.LayoutParams(
                area?.width ?: full, area?.height ?: full, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or WindowManager.LayoutParams.FLAG_SPLIT_TOUCH,
                PixelFormat.TRANSLUCENT,
            ).apply {
                this.title = title
                gravity = Gravity.TOP or Gravity.getAbsoluteGravity(Gravity.START, View.LAYOUT_DIRECTION_LTR)
                x = area?.left ?: 0
                y = area?.top ?: 0
                setFitInsetsTypes(0)
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            val content = FrameLayout(wc).apply {
                setBackgroundColor(background)
                addView(view, FrameLayout.LayoutParams(full, full))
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
            wm.addView(content, params)
            layouts.add(content)
        }
        val title = wc.getString(if (areas != null) R.string.trackpad_surface_absolute_title else R.string.trackpad_surface_title)
        val shortcut = wc.getString(if (Feedback.a11y != null && Prefs.aynTrackpadShortcut(ctx)) {
            R.string.trackpad_exit_shortcut
        } else R.string.trackpad_exit_gesture)
        val hint = if (mirrored) null else wc.getString(R.string.trackpad_center_hint, title, shortcut)
        attach(createTouch(wc), areas?.aim, "ThorUtil Trackpad", hint)
        areas?.taps?.let { attach(checkNotNull(createTap)(wc), it, "ThorUtil Aim Taps", tapLabel?.let(wc::getString)) }
        bottomRotation = display.rotation
        bottomBounds = bounds
        ContextCompat.registerReceiver(ctx, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
        displays.registerDisplayListener(displayListener, main)
        ctx.contentResolver.registerContentObserver(Settings.Global.getUriFor(DESKTOP_MODE), false, pointerRouting)
        return true
    }

    fun close() {
        if (registered) {
            ctx.unregisterReceiver(screenOff)
            displays.unregisterDisplayListener(displayListener)
            ctx.contentResolver.unregisterContentObserver(pointerRouting)
            registered = false
        }
        for (view in layouts) {
            view.context.getSystemService(WindowManager::class.java).removeViewImmediate(view)
        }
        layouts.clear()
    }

    companion object {
        const val DESKTOP_MODE = "force_desktop_mode_on_external_displays"
    }
}
