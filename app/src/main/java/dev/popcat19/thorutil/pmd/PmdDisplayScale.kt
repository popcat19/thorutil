package dev.popcat19.thorutil.pmd

import android.content.Context
import android.content.res.Configuration
import android.util.DisplayMetrics
import androidx.compose.ui.unit.Density
import kotlin.math.min
import kotlin.math.roundToInt

// Caps ThorUtil's internal UI density on high-DPI default panels (e.g. AYN Thor 369dpi stock)
// so Settings, Home, and Recents preserve airy bento proportions without touching system wm density.
// When the user already lowered wm density (e.g. 280dpi top / 220dpi bottom), returns the system
// density unchanged.
object PmdDisplayScale {
    // Target minimum logical widths/heights for Thor-class panels:
    // - Landscape wide (>= 1.45 aspect, e.g. 1920x1080 top): cap at 280dpi -> 1097x617dp (3 full bento columns).
    // - Near-square / compact secondary (< 1.45 aspect, e.g. 1240x1080 bottom): cap at 220dpi -> 902x785dp.
    const val CAP_DPI_WIDE = 280
    const val CAP_DPI_COMPACT = 220
    const val MIN_DPI = 120
    const val WIDE_ASPECT_THRESHOLD = 1.45f

    fun targetDensityDpi(widthPx: Int, heightPx: Int, currentDpi: Int): Int {
        if (currentDpi <= 0 || widthPx <= 0 || heightPx <= 0) return currentDpi
        val longSide = maxOf(widthPx, heightPx)
        val shortSide = min(widthPx, heightPx)
        val aspect = longSide.toFloat() / shortSide.toFloat()
        val capDpi = if (aspect >= WIDE_ASPECT_THRESHOLD) CAP_DPI_WIDE else CAP_DPI_COMPACT
        return min(currentDpi, capDpi).coerceAtLeast(MIN_DPI)
    }

    fun scaleFactor(widthPx: Int, heightPx: Int, currentDpi: Int): Float {
        if (currentDpi <= 0) return 1f
        val target = targetDensityDpi(widthPx, heightPx, currentDpi)
        return target.toFloat() / currentDpi.toFloat()
    }

    fun resolveComposeDensity(
        widthPx: Int,
        heightPx: Int,
        currentDpi: Int,
        base: Density,
    ): Density {
        val factor = scaleFactor(widthPx, heightPx, currentDpi)
        if (factor >= 0.999f) return base
        return Density(
            density = base.density * factor,
            fontScale = base.fontScale,
        )
    }

    fun wrapContext(ctx: Context): Context {
        val dm = ctx.resources.displayMetrics
        val currentDpi = dm.densityDpi.takeIf { it > 0 }
            ?: (dm.density * DisplayMetrics.DENSITY_DEFAULT).roundToInt()
        val targetDpi = targetDensityDpi(dm.widthPixels, dm.heightPixels, currentDpi)
        if (targetDpi == currentDpi) return ctx
        val cfg = Configuration(ctx.resources.configuration).apply {
            densityDpi = targetDpi
            screenWidthDp = (dm.widthPixels * DisplayMetrics.DENSITY_DEFAULT / targetDpi.toFloat()).roundToInt()
            screenHeightDp = (dm.heightPixels * DisplayMetrics.DENSITY_DEFAULT / targetDpi.toFloat()).roundToInt()
            smallestScreenWidthDp = min(screenWidthDp, screenHeightDp)
        }
        return ctx.createConfigurationContext(cfg)
    }
}
