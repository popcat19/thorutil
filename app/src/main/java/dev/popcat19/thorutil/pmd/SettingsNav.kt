package dev.popcat19.thorutil.pmd

// Purpose: Map settings identities and pane layouts to Stratified navigation.

typealias SettingsNavLevel = CardLevel
typealias SettingsNavDir = PmdDirection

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
        val SATURATION = SettingsCardId("SATURATION", SettingsPane.DISPLAY, 8, "Display saturation")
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

internal class SettingsSection(val number: Int, val pane: SettingsPane, val cards: List<SettingsCardId>) {
    fun prefix(card: SettingsCardId): String {
        val index = cards.indexOf(card)
        require(index >= 0)
        return "$number.${index + 1}"
    }
}

internal class SettingsLayout(available: Collection<SettingsCardId>) {
    val cards = available.sortedWith(compareBy({ it.pane.col }, { it.row }))
    val sections = cards.groupBy { it.pane }.entries.mapIndexed { index, (pane, items) ->
        SettingsSection(index + 1, pane, items)
    }
    private val columns = sections.map { it.cards }
    val first = cards.first()

    fun section(pane: SettingsPane) = sections.first { it.pane == pane }

    fun browse(current: SettingsCardId, selected: Boolean, dir: SettingsNavDir) =
        if (!selected && dir.vertical) section(current.pane).cards.first() else stepCard(current, dir)

    fun stepCard(current: SettingsCardId, dir: SettingsNavDir, wrap: Boolean = NavPolicy.freshWrap) =
        Stratified.move(current, columns, dir, wrap)

    fun stepPane(current: SettingsCardId, delta: Int) = Stratified.pane(current, columns, delta)
}

object SettingsNav {
    fun resolvePaneWidth(pane: SettingsPane, maxWidthDp: Float): Float = with(PmdSettingsMeasures) {
        when {
            maxWidthDp < handheld -> (maxWidthDp - 2 * inset).coerceAtLeast(minColumn.toFloat())
            pane.widthTier == SettingsPaneWidth.NARROW -> narrow.toFloat()
            maxWidthDp < desktop -> landscape.toFloat()
            pane.widthTier == SettingsPaneWidth.WIDE -> wide.toFloat()
            else -> medium.toFloat()
        }
    }

    fun resolveStickDir(hx: Float, hy: Float, lx: Float, ly: Float, prev: SettingsNavDir?): SettingsNavDir? =
        Stratified.stick(hx, hy, lx, ly, prev)
}

object PmdScroll {
    fun lookaheadTarget(
        index: Int,
        count: Int,
        itemStart: Int,
        itemSize: Int,
        viewportSize: Int,
        currentScroll: Int,
        maxScroll: Int,
        margin: Int = NavPolicy.cardMargin,
    ): Int {
        val clampedMax = maxScroll.coerceAtLeast(0)
        if (count <= 1 || clampedMax == 0 || viewportSize <= 0) return 0
        val safeMargin = margin.coerceAtLeast(0)
        val size = itemSize.coerceAtLeast(0)
        if (index <= 0) return 0
        if (index >= count - 1 && size < viewportSize - 2 * safeMargin) return clampedMax
        return focusTarget(itemStart, size, viewportSize, currentScroll, clampedMax, safeMargin)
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

        // Cap the peek so leading and trailing bands never overlap or oscillate.
        val rawPeek = viewportSize / NavPolicy.peekDivisor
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
