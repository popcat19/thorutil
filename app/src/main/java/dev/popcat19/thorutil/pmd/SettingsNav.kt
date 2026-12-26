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
        val SOUND = SettingsPane("SOUND", 2, "Sound", SettingsPaneWidth.WIDE)
        val CONTROLS = SettingsPane("CONTROLS", 3, "Controls", SettingsPaneWidth.WIDE)
        val PERFORMANCE = SettingsPane("PERFORMANCE", 4, "Performance", SettingsPaneWidth.MEDIUM)
        val APPS = SettingsPane("APPS", 5, "Apps", SettingsPaneWidth.NARROW)
    }
}

data class SettingsCardId(
    val name: String,
    val pane: SettingsPane,
    val row: Int,
    val title: String,
) {
    init { require(name.isNotBlank() && title.isNotBlank() && row >= 0) }

    companion object {
        val PRIVILEGE = SettingsCardId("PRIVILEGE", SettingsPane.SYSTEM, 0, "Privilege")
        val PROFILE = SettingsCardId("PROFILE", SettingsPane.SYSTEM, 1, "Setup profile")
        val AUTOLAUNCH = SettingsCardId("AUTOLAUNCH", SettingsPane.SYSTEM, 2, "Boot & BG")
        val EXPORT = SettingsCardId("EXPORT", SettingsPane.SYSTEM, 3, "Config")
        val THEME = SettingsCardId("THEME", SettingsPane.SYSTEM, 4, "PMD Theme")
        val FEEDBACK = SettingsCardId("FEEDBACK", SettingsPane.SYSTEM, 5, "Feedback")
        val CHANGELOG = SettingsCardId("CHANGELOG", SettingsPane.SYSTEM, 6, "Changelog")
        val DIAG = SettingsCardId("DIAG", SettingsPane.SYSTEM, 7, "Diagnostics")
        val ROTATION = SettingsCardId("ROTATION", SettingsPane.DISPLAY, 0, "Rotation")
        val DENSITY = SettingsCardId("DENSITY", SettingsPane.DISPLAY, 1, "Density")
        val SATURATION = SettingsCardId("SATURATION", SettingsPane.DISPLAY, 2, "Display saturation")
        val AMOLED = SettingsCardId("AMOLED", SettingsPane.DISPLAY, 3, "AMOLED calibration")
        val PIP = SettingsCardId("PIP", SettingsPane.DISPLAY, 4, "Bottom PiP")
        val GESTURE_PILL = SettingsCardId("GESTURE_PILL", SettingsPane.DISPLAY, 5, "Gesture pill")
        val VOLUME = SettingsCardId("VOLUME", SettingsPane.SOUND, 0, "Volume")
        val DSP = SettingsCardId("DSP", SettingsPane.SOUND, 1, "DSP")
        val AYN = SettingsCardId("AYN", SettingsPane.CONTROLS, 0, "AYN Combos")
        val MOUSE = SettingsCardId("MOUSE", SettingsPane.CONTROLS, 1, "Mouse & Trackpad")
        val PIN = SettingsCardId("PIN", SettingsPane.CONTROLS, 2, "IME Pin")
        val STICK_RGB = SettingsCardId("STICK_RGB", SettingsPane.CONTROLS, 3, "Stick RGB")
        val FAN = SettingsCardId("FAN", SettingsPane.PERFORMANCE, 0, "Fan Curve")
        val PERF = SettingsCardId("PERF", SettingsPane.PERFORMANCE, 1, "Perf Profile")
        val LAUNCHER = SettingsCardId("LAUNCHER", SettingsPane.APPS, 0, "Home Screen")
        val RECENTS = SettingsCardId("RECENTS", SettingsPane.APPS, 1, "Recents")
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
