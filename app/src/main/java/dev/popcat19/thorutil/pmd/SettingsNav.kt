package dev.popcat19.thorutil.pmd

import kotlin.math.abs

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

enum class SettingsPane(val col: Int, val title: String, val widthTier: SettingsPaneWidth) {
    SYSTEM(0, "System", SettingsPaneWidth.MEDIUM),
    DISPLAY(1, "Display", SettingsPaneWidth.WIDE),
    CONTROLS(2, "Controls", SettingsPaneWidth.WIDE),
    THERMAL(3, "Thermal", SettingsPaneWidth.MEDIUM),
    SHELL(4, "Shell", SettingsPaneWidth.NARROW),
    TOOLS(5, "Tools", SettingsPaneWidth.NARROW),
}

enum class SettingsCardId(val pane: SettingsPane, val row: Int, val title: String) {
    PRIVILEGE(SettingsPane.SYSTEM, 0, "Privilege"),
    THEME(SettingsPane.SYSTEM, 1, "PMD Theme"),
    CHANGELOG(SettingsPane.SYSTEM, 2, "Changelog"),

    PIN(SettingsPane.DISPLAY, 0, "IME Pin"),
    ROTATION(SettingsPane.DISPLAY, 1, "Rotation"),
    PIP(SettingsPane.DISPLAY, 2, "Bottom PiP"),
    DENSITY(SettingsPane.DISPLAY, 3, "Density"),
    VOLUME(SettingsPane.DISPLAY, 4, "Volume"),

    AYN(SettingsPane.CONTROLS, 0, "AYN Combos"),
    MOUSE(SettingsPane.CONTROLS, 1, "Mouse Emu"),
    MOUSE_MAP(SettingsPane.CONTROLS, 2, "Mouse Map"),

    FAN(SettingsPane.THERMAL, 0, "Fan Curve"),
    PERF(SettingsPane.THERMAL, 1, "Perf Profile"),

    FEEDBACK(SettingsPane.SHELL, 0, "Feedback"),
    EXPERIMENTAL(SettingsPane.SHELL, 1, "Experimental"),
    RECENTS(SettingsPane.SHELL, 2, "Recents"),
    LAUNCHER(SettingsPane.SHELL, 3, "Home Screen"),

    AUTOLAUNCH(SettingsPane.TOOLS, 0, "Boot & BG"),
    EXPORT(SettingsPane.TOOLS, 1, "Config"),
    DIAG(SettingsPane.TOOLS, 2, "Diagnostics"),
}

enum class SettingsDockAction(val glyph: PromptGlyph, val label: String) {
    ENTER(PromptGlyph.A, "Enter"),
    CLOSE(PromptGlyph.B, "Close card"),
    DONE(PromptGlyph.B, "Done"),
}

object SettingsNav {
    fun isCompactDock(widthDp: Float, splitDetail: Boolean = false): Boolean = widthDp <= 768f || splitDetail

    fun usesDetailPane(widthDp: Float, heightDp: Float, coarsePointer: Boolean, level: SettingsNavLevel): Boolean =
        coarsePointer && widthDp >= 600f && heightDp <= 500f && level == SettingsNavLevel.INSIDE

    // Keep the active input attached until its editor or adjustment scope ends.
    fun detailPlacement(requested: Boolean, previous: Boolean, subBackActive: Boolean): Boolean =
        if (subBackActive) previous else requested

    fun visiblePage(starts: List<Int>, scroll: Int, maxScroll: Int): Int = when {
        starts.isEmpty() || maxScroll <= 0 -> 0
        scroll >= maxScroll -> starts.lastIndex
        else -> starts.indices.minBy { abs(starts[it].coerceIn(0, maxScroll) - scroll) }
    }

    fun splitFlingPage(starts: List<Int>, origin: Int, scroll: Int, velocity: Float): Int {
        val projected = scroll + velocity * 0.12f
        val adjacent = (origin - 1).coerceAtLeast(0)..(origin + 1).coerceAtMost(starts.lastIndex)
        return adjacent.minBy { abs(starts[it] - projected) }
    }

    fun cardOnBrowsePane(
        selected: SettingsCardId,
        pane: SettingsPane,
        available: Set<SettingsCardId>,
    ): SettingsCardId = if (selected.pane == pane) selected else cardsInPane(pane, available).firstOrNull() ?: selected

    fun wrapDockActions(heightDp: Float): Boolean = heightDp >= 240f

    fun scrollableWorkspaceHeight(heightDp: Float, controlTargetDp: Int): Float? {
        val cardListMinHeight = 64f
        val headingAndGap = 32f
        val chromePaddingAndGaps = 48f
        val workspaceMinHeight = cardListMinHeight + headingAndGap
        val fixedChromeHeight = 2 * controlTargetDp + chromePaddingAndGaps
        return workspaceMinHeight.takeIf { heightDp < fixedChromeHeight + it }
    }

    fun dockCardCtaIndex(navigation: SettingsDockAction, actions: List<PmdQuickAction>): Int? =
        if (navigation == SettingsDockAction.CLOSE) {
            actions.indexOfFirst { it.enabled && it.style == PmdButtonStyle.CTA }.takeIf { it >= 0 }
        } else {
            null
        }

    fun primaryDockAction(level: SettingsNavLevel, subBackActive: Boolean): SettingsDockAction = when {
        level == SettingsNavLevel.CARDS -> SettingsDockAction.ENTER
        subBackActive -> SettingsDockAction.DONE
        else -> SettingsDockAction.CLOSE
    }

    fun visibleCards(experimentalShell: Boolean): Set<SettingsCardId> =
        if (experimentalShell) {
            SettingsCardId.entries.toSet()
        } else {
            SettingsCardId.entries.filterTo(LinkedHashSet()) {
                it != SettingsCardId.RECENTS && it != SettingsCardId.LAUNCHER
            }
        }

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
        SettingsCardId.entries
            .filter { it.pane == pane && it in available }
            .sortedBy { it.row }

    fun availablePanes(available: Set<SettingsCardId>): List<SettingsPane> =
        SettingsPane.entries.filter { p -> available.any { it.pane == p } }

    fun initialCard(available: Set<SettingsCardId>): SettingsCardId =
        SettingsCardId.entries.firstOrNull { it in available } ?: SettingsCardId.PRIVILEGE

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
        if (index >= count - 1) {
            // Keep an oversized final card anchored to its header rather than clipping the top off-screen.
            return if (size > viewportSize - 2 * safeMargin) {
                (itemStart - safeMargin).coerceIn(0, clampedMax)
            } else {
                clampedMax
            }
        }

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
