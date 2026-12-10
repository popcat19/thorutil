package dev.popcat19.thorutil

import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.View
import android.view.WindowManager
import dev.popcat19.thorutil.feedback.Feedback

// The Thor's DisplayRotation.setUserRotation discards the requested rotation and stores
// persist.panel.orientation instead, so `wm user-rotation lock` cannot force portrait.
// DisplayArea.Tokens still honours screenOrientation on visible non-app windows, so an
// invisible overlay on the top display decides its orientation. Odin Settings' Force
// Landscape tile (system force_landscape) adds a higher MAGNIFICATION_OVERLAY requesting
// landscape, which wins, so it is switched off while a fixed mode is held and restored
// afterwards.
//
// On the lockscreen, SystemUI's NotificationShade (type 2040, Leaf:17) sits above
// TYPE_APPLICATION_OVERLAY (type 2038, Leaf:3:12), so TYPE_APPLICATION_OVERLAY cannot
// override keyguard orientation. When lockscreen landscape is active, hold an invisible
// TYPE_ACCESSIBILITY_OVERLAY (type 2032, Leaf:29:31, above NotificationShade) via
// AynKeyService so keyguard stays landscape even if the device is held upright.
enum class RotationMode(val id: Int, val label: String, val shortLabel: String, val orientation: Int) {
    AUTO(0, "Auto", "Auto", ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED),
    PORTRAIT(1, "Portrait", "Port", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT),
    REVERSE_PORTRAIT(3, "Reverse Portrait", "Rev", ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT),
    LANDSCAPE(2, "Landscape", "Land", ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);

    fun next(includeReverse: Boolean = false): RotationMode {
        val list = if (includeReverse) listOf(AUTO, PORTRAIT, REVERSE_PORTRAIT, LANDSCAPE)
        else listOf(AUTO, PORTRAIT, LANDSCAPE)
        val idx = list.indexOf(this)
        return list[(idx + 1) % list.size]
    }

    companion object {
        fun of(id: Int) = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

data class RotationPlan(
    val mode: RotationMode,
    val bottomFollows: Boolean,
    val useA11yOverlay: Boolean,
)

object RotationPolicy {
    fun resolve(
        userMode: RotationMode,
        rotationBottom: Boolean,
        lockscreenLandscape: Boolean,
        keyguardLocked: Boolean,
    ): RotationPlan {
        if (lockscreenLandscape && keyguardLocked) {
            return RotationPlan(
                mode = RotationMode.LANDSCAPE,
                bottomFollows = true,
                useA11yOverlay = true,
            )
        }
        return RotationPlan(
            mode = userMode,
            bottomFollows = rotationBottom,
            useA11yOverlay = false,
        )
    }
}

object Rotation {
    private const val TAG = "ThorUtil/Rotation"
    const val BOTTOM_DISPLAY = 4

    private data class HeldWindow(val view: View, val type: Int, val baseCtx: Context)

    private val views = mutableMapOf<Int, HeldWindow>()

    private const val FORCE_LANDSCAPE = "force_landscape"

    fun canOverlay(ctx: Context) = Settings.canDrawOverlays(ctx)

    // SYSTEM_ALERT_WINDOW is an appop, so shell (Shizuku) or root can grant it without UI.
    fun grantOverlay(ctx: Context): Boolean =
        Priv.sh("appops set ${ctx.packageName} SYSTEM_ALERT_WINDOW allow").code == 0

    // Blocking shell call, so off the main thread.
    fun syncForceLandscape(ctx: Context, mode: RotationMode) {
        val saved = Prefs.savedForceLandscape(ctx)
        if (mode == RotationMode.AUTO && saved <= 0) return
        val cur = Settings.System.getInt(ctx.contentResolver, FORCE_LANDSCAPE, 0)
        if (mode != RotationMode.AUTO) {
            if (cur != 0) {
                Prefs.setSavedForceLandscape(ctx, cur)
                Priv.sh("settings put system $FORCE_LANDSCAPE 0")
            }
        } else {
            if (cur == 0) Priv.sh("settings put system $FORCE_LANDSCAPE $saved")
            Prefs.setSavedForceLandscape(ctx, 0)
        }
    }

    // Main thread only. The bottom display follows when plan.bottomFollows is true.
    fun apply(ctx: Context, mode: RotationMode, keyguardLocked: Boolean = false) {
        val plan = RotationPolicy.resolve(
            userMode = mode,
            rotationBottom = Prefs.rotationBottom(ctx),
            lockscreenLandscape = Prefs.rotationLockscreenLandscape(ctx),
            keyguardLocked = keyguardLocked,
        )
        if (plan.mode == RotationMode.AUTO) {
            remove()
            return
        }
        val a11yCtx = if (plan.useA11yOverlay) Feedback.a11y else null
        val type: Int
        val baseCtx: Context
        if (a11yCtx != null) {
            type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            baseCtx = a11yCtx
        } else if (canOverlay(ctx)) {
            type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            baseCtx = ctx
        } else {
            remove()
            return
        }
        hold(ctx, baseCtx, Display.DEFAULT_DISPLAY, plan.mode, type)
        if (plan.bottomFollows) hold(ctx, baseCtx, BOTTOM_DISPLAY, plan.mode, type) else release(BOTTOM_DISPLAY)
    }

    private fun hold(appCtx: Context, baseCtx: Context, id: Int, mode: RotationMode, type: Int) {
        val d = appCtx.getSystemService(DisplayManager::class.java).getDisplay(id) ?: return
        val lp = WindowManager.LayoutParams(
            1, 1,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            screenOrientation = mode.orientation
            alpha = 0f
            title = if (type == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
                "ThorUtil lock rotation"
            } else {
                "ThorUtil rotation"
            }
        }
        val cur = views[id]
        if (cur != null && cur.type == type && cur.baseCtx === baseCtx) {
            val ok = runCatching {
                cur.view.context.getSystemService(WindowManager::class.java).updateViewLayout(cur.view, lp)
            }.isSuccess
            if (ok) return
            release(id)
        } else if (cur != null) {
            release(id)
        }
        runCatching {
            val wctx = baseCtx.createDisplayContext(d).createWindowContext(type, null)
            val v = View(wctx).also {
                it.setBackgroundColor(Color.TRANSPARENT)
                wctx.getSystemService(WindowManager::class.java).addView(it, lp)
            }
            views[id] = HeldWindow(v, type, baseCtx)
        }.onFailure { err ->
            Log.w(TAG, "hold display=$id type=$type failed: ${err.message}")
            if (type == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY && canOverlay(appCtx)) {
                hold(appCtx, appCtx, id, mode, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            }
        }
    }

    private fun release(id: Int) {
        val h = views.remove(id) ?: return
        runCatching { h.view.context.getSystemService(WindowManager::class.java).removeView(h.view) }
    }

    fun remove() {
        views.keys.toList().forEach(::release)
    }

    fun removeA11y() {
        views.entries
            .filter { it.value.type == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY }
            .map { it.key }
            .forEach(::release)
    }
}
