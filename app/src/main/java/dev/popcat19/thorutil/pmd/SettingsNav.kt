package dev.popcat19.thorutil.pmd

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

enum class SettingsPane(val col: Int, val title: String) {
    SYSTEM(0, "System"),
    DISPLAY(1, "Display"),
    CONTROLS(2, "Controls"),
    THERMAL(3, "Thermal"),
    SHELL(4, "Shell"),
    TOOLS(5, "Tools"),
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

    RECENTS(SettingsPane.SHELL, 0, "Recents"),
    LAUNCHER(SettingsPane.SHELL, 1, "Home Screen"),
    FEEDBACK(SettingsPane.SHELL, 2, "Feedback"),

    AUTOLAUNCH(SettingsPane.TOOLS, 0, "Boot & BG"),
    EXPORT(SettingsPane.TOOLS, 1, "Config"),
}

// Pure stratified parent-card traversal for the horizontal Niri bento settings strip.
// Fresh directional taps wrap cleanly; held key/stick repeat passes wrap=false so it stops at edges.
object SettingsNav {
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
                if (col.isEmpty()) return current
                col.minByOrNull { kotlin.math.abs(it.row - current.row) } ?: col.first()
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
        return col.minByOrNull { kotlin.math.abs(it.row - current.row) } ?: col.firstOrNull() ?: current
    }
}
