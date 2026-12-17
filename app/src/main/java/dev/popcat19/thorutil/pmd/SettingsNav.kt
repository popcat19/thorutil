package dev.popcat19.thorutil.pmd

import kotlin.math.abs

// Purpose: Define settings identities and traverse arbitrary card and pane sets.

enum class SettingsNavLevel {
    CARDS,
    INSIDE,
}

enum class SettingsNavDir {
    LEFT,
    RIGHT,
    UP,
    DOWN,
}

enum class SettingsPaneWidth {
    WIDE,
    MEDIUM,
    NARROW,
}

data class SettingsPane(val name: String, val col: Int, val title: String, val widthTier: SettingsPaneWidth) {
    init { require(name.isNotBlank() && title.isNotBlank() && col >= 0) }

    companion object {
        val SYSTEM = SettingsPane("SYSTEM", 0, "System", SettingsPaneWidth.MEDIUM)
        val DISPLAY = SettingsPane("DISPLAY", 1, "Display", SettingsPaneWidth.WIDE)
        val CONTROLS = SettingsPane("CONTROLS", 2, "Controls", SettingsPaneWidth.WIDE)
        val THERMAL = SettingsPane("THERMAL", 3, "Thermal", SettingsPaneWidth.MEDIUM)
        val SHELL = SettingsPane("SHELL", 4, "Shell", SettingsPaneWidth.NARROW)
        val TOOLS = SettingsPane("TOOLS", 5, "Tools", SettingsPaneWidth.NARROW)
    }
}

data class SettingsCardId(
    val name: String,
    val pane: SettingsPane,
    val row: Int,
    val title: String,
    val experimental: Boolean = false,
) {
    init { require(name.isNotBlank() && title.isNotBlank() && row >= 0) }

    companion object {
        val PRIVILEGE = SettingsCardId("PRIVILEGE", SettingsPane.SYSTEM, 0, "Privilege")
        val THEME = SettingsCardId("THEME", SettingsPane.SYSTEM, 1, "PMD Theme")
        val CHANGELOG = SettingsCardId("CHANGELOG", SettingsPane.SYSTEM, 2, "Changelog")
        val PROFILE = SettingsCardId("PROFILE", SettingsPane.SYSTEM, 3, "Setup profile")
        val PIN = SettingsCardId("PIN", SettingsPane.DISPLAY, 0, "IME Pin")
        val ROTATION = SettingsCardId("ROTATION", SettingsPane.DISPLAY, 1, "Rotation")
        val PIP = SettingsCardId("PIP", SettingsPane.DISPLAY, 2, "Bottom PiP")
        val DENSITY = SettingsCardId("DENSITY", SettingsPane.DISPLAY, 3, "Density")
        val VOLUME = SettingsCardId("VOLUME", SettingsPane.DISPLAY, 4, "Volume")
        val GESTURE_PILL = SettingsCardId("GESTURE_PILL", SettingsPane.DISPLAY, 5, "Gesture pill")
        val DSP = SettingsCardId("DSP", SettingsPane.DISPLAY, 6, "DSP")
        val AMOLED = SettingsCardId("AMOLED", SettingsPane.DISPLAY, 7, "AMOLED calibration")
        val AYN = SettingsCardId("AYN", SettingsPane.CONTROLS, 0, "AYN Combos")
        val MOUSE = SettingsCardId("MOUSE", SettingsPane.CONTROLS, 1, "Mouse & Trackpad")
        val MOUSE_MAP = SettingsCardId("MOUSE_MAP", SettingsPane.CONTROLS, 2, "Mouse Map")
        val STICK_RGB = SettingsCardId("STICK_RGB", SettingsPane.CONTROLS, 3, "Stick RGB")
        val FAN = SettingsCardId("FAN", SettingsPane.THERMAL, 0, "Fan Curve")
        val PERF = SettingsCardId("PERF", SettingsPane.THERMAL, 1, "Perf Profile")
        val FEEDBACK = SettingsCardId("FEEDBACK", SettingsPane.SHELL, 0, "Feedback")
        val EXPERIMENTAL = SettingsCardId("EXPERIMENTAL", SettingsPane.SHELL, 1, "Experimental")
        val RECENTS = SettingsCardId("RECENTS", SettingsPane.SHELL, 2, "Recents", experimental = true)
        val LAUNCHER = SettingsCardId("LAUNCHER", SettingsPane.SHELL, 3, "Home Screen", experimental = true)
        val AUTOLAUNCH = SettingsCardId("AUTOLAUNCH", SettingsPane.TOOLS, 0, "Boot & BG")
        val EXPORT = SettingsCardId("EXPORT", SettingsPane.TOOLS, 1, "Config")
        val DIAG = SettingsCardId("DIAG", SettingsPane.TOOLS, 2, "Diagnostics")
        val RAM_MODE = SettingsCardId("RAM_MODE", SettingsPane.TOOLS, 3, "RAM Mode")
    }
}

// Pure stratified parent-card traversal for the horizontal Niri bento settings strip.
// Fresh directional taps wrap cleanly; held key/stick repeat passes wrap=false so it stops at edges.
object SettingsNav {
    fun resolvePaneWidth(pane: SettingsPane, maxWidthDp: Float): Float = when {
        maxWidthDp < 600f -> (maxWidthDp - 16f).coerceAtLeast(280f)
        maxWidthDp < 960f -> when (pane.widthTier) {
            SettingsPaneWidth.WIDE, SettingsPaneWidth.MEDIUM -> 360f
            SettingsPaneWidth.NARROW -> 296f
        }
        else -> when (pane.widthTier) {
            SettingsPaneWidth.WIDE -> 408f
            SettingsPaneWidth.MEDIUM -> 344f
            SettingsPaneWidth.NARROW -> 296f
        }
    }

    fun cardsInPane(pane: SettingsPane, available: Set<SettingsCardId>): List<SettingsCardId> =
        available
            .filter { it.pane == pane }
            .sortedBy { it.row }

    fun availablePanes(available: Set<SettingsCardId>): List<SettingsPane> =
        available.map { it.pane }.distinct().sortedBy { it.col }

    fun initialCard(available: Set<SettingsCardId>): SettingsCardId =
        available.minWith(compareBy({ it.pane.col }, { it.row }))

    fun stepCard(
        current: SettingsCardId,
        dir: SettingsNavDir,
        available: Set<SettingsCardId>,
        wrap: Boolean = true,
    ): SettingsCardId {
        if (available.isEmpty()) return current
        val panes = availablePanes(available)
        val curPaneIdx = panes.indexOf(current.pane).coerceAtLeast(0)
        return when (dir) {
            SettingsNavDir.UP, SettingsNavDir.DOWN -> {
                val col = cardsInPane(current.pane, available)
                val idx = col.indexOf(current)
                if (idx < 0) return col.firstOrNull() ?: current
                val delta = if (dir == SettingsNavDir.UP) -1 else 1
                val next = if (wrap) (idx + delta).mod(col.size) else (idx + delta).coerceIn(0, col.lastIndex)
                col[next]
            }
            SettingsNavDir.LEFT, SettingsNavDir.RIGHT -> {
                val delta = if (dir == SettingsNavDir.LEFT) -1 else 1
                val targetIdx = if (wrap) {
                    (curPaneIdx + delta).mod(panes.size)
                } else {
                    (curPaneIdx + delta).coerceIn(0, panes.lastIndex)
                }
                if (targetIdx == curPaneIdx && !wrap) return current
                val targetPane = panes[targetIdx]
                val col = cardsInPane(targetPane, available)
                col.firstOrNull() ?: current
            }
        }
    }

    fun stepPane(
        current: SettingsCardId,
        delta: Int,
        available: Set<SettingsCardId>,
    ): SettingsCardId {
        val panes = availablePanes(available)
        if (panes.isEmpty()) return current
        val curIdx = panes.indexOf(current.pane).coerceAtLeast(0)
        val nextPane = panes[(curIdx + delta).mod(panes.size)]
        val col = cardsInPane(nextPane, available)
        return col.firstOrNull() ?: current
    }

    // Left stick & hat directional resolver with 0.55 enter / 0.30 exit thresholds and 0.7x
    // axis-dominance hysteresis so slight diagonal drift while holding never flips axes.
    fun resolveStickDir(
        hx: Float,
        hy: Float,
        lx: Float,
        ly: Float,
        prev: SettingsNavDir?,
    ): SettingsNavDir? {
        val ahx = abs(hx)
        val ahy = abs(hy)
        if (ahy >= 0.5f || ahx >= 0.5f) {
            return if (ahy >= ahx) {
                if (hy < 0f) SettingsNavDir.UP else SettingsNavDir.DOWN
            } else {
                if (hx < 0f) SettingsNavDir.LEFT else SettingsNavDir.RIGHT
            }
        }
        val ax = abs(lx)
        val ay = abs(ly)
        when (prev) {
            SettingsNavDir.UP -> if (ly <= -0.30f && ay >= ax * 0.7f) return SettingsNavDir.UP
            SettingsNavDir.DOWN -> if (ly >= 0.30f && ay >= ax * 0.7f) return SettingsNavDir.DOWN
            SettingsNavDir.LEFT -> if (lx <= -0.30f && ax >= ay * 0.7f) return SettingsNavDir.LEFT
            SettingsNavDir.RIGHT -> if (lx >= 0.30f && ax >= ay * 0.7f) return SettingsNavDir.RIGHT
            null -> Unit
        }
        if (ax < 0.55f && ay < 0.55f) return null
        return if (ay >= ax) {
            if (ly < 0f) SettingsNavDir.UP else SettingsNavDir.DOWN
        } else {
            if (lx < 0f) SettingsNavDir.LEFT else SettingsNavDir.RIGHT
        }
    }
}

// Endstop-first scroll positioning with symmetric 1/3 lookahead peek in both directions
// so wraparound endstops stay unmistakable whether scrolling down/right or up/left.
object PmdScroll {
    const val DEFAULT_LOOKAHEAD_FRACTION: Float = 1f / 3f

    fun lookaheadTarget(
        index: Int,
        count: Int,
        itemStart: Int,
        itemSize: Int,
        viewportSize: Int,
        currentScroll: Int,
        maxScroll: Int,
        margin: Int = 12,
        lookaheadFraction: Float = DEFAULT_LOOKAHEAD_FRACTION,
    ): Int {
        val clampedMax = maxScroll.coerceAtLeast(0)
        if (count <= 1 || clampedMax == 0 || viewportSize <= 0) return 0
        val safeMargin = margin.coerceAtLeast(0)
        val size = itemSize.coerceAtLeast(0)
        if (index <= 0) return 0
        if (index >= count - 1 && size < viewportSize - 2 * safeMargin) return clampedMax
        return focusTarget(itemStart, size, viewportSize, currentScroll, clampedMax, safeMargin, lookaheadFraction)
    }

    internal fun openTarget(
        card: VerticalBounds,
        control: VerticalBounds?,
        viewportSize: Int,
        currentScroll: Int,
        maxScroll: Int,
        margin: Int,
    ): Int {
        if (card.size <= viewportSize) {
            val fittingMargin = minOf(margin, (viewportSize - card.size) / 2)
            return focusTarget(card.start, card.size, viewportSize, currentScroll, maxScroll, fittingMargin)
        }
        val start = card.start + (control?.start ?: 0)
        return focusTarget(start, control?.size ?: card.size, viewportSize, currentScroll, maxScroll, margin)
    }

    internal fun focusTarget(
        itemStart: Int,
        itemSize: Int,
        viewportSize: Int,
        currentScroll: Int,
        maxScroll: Int,
        margin: Int,
        lookaheadFraction: Float = DEFAULT_LOOKAHEAD_FRACTION,
    ): Int {
        if (viewportSize <= 0 || maxScroll <= 0) return 0
        val clampedMax = maxScroll
        val safeMargin = margin.coerceAtLeast(0)
        val size = itemSize.coerceAtLeast(0)
        val clampedCurrent = currentScroll.coerceIn(0, clampedMax)
        val itemEnd = itemStart + size

        // Oversized intermediate card: anchor its top cleanly at safeMargin.
        if (size >= viewportSize - 2 * safeMargin) {
            return (itemStart - safeMargin).coerceIn(0, clampedMax)
        }

        // Reserve 1/3 viewport lookahead in BOTH scroll directions (up/left and down/right).
        // When item > 1/3 viewport, cap symmetric peek to (viewport - size) / 2 so leading
        // and trailing bands never overlap or oscillate.
        val rawPeek = (viewportSize * lookaheadFraction).toInt()
        val maxSymmetricPeek = ((viewportSize - size) / 2).coerceAtLeast(safeMargin)
        val peek = minOf(rawPeek, maxSymmetricPeek).coerceAtLeast(safeMargin)

        if (itemStart < clampedCurrent + peek) {
            return (itemStart - peek).coerceIn(0, clampedMax)
        }
        val trailingLimit = clampedCurrent + viewportSize - peek
        if (itemEnd > trailingLimit) {
            return (itemEnd - viewportSize + peek).coerceIn(0, clampedMax)
        }
        return clampedCurrent
    }
}
