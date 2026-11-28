package dev.popcat19.thorutil.launcher

enum class NavLevel {
    CARDS,
    INSIDE,
}

enum class BentoCard(val col: Int, val row: Int) {
    MEDIA(0, 0),
    RUNNING(0, 1),
    FAVORITES(1, 0),
    FREQUENT(1, 1),
    ALL_APPS(2, 0),
}

enum class NavDir {
    UP,
    DOWN,
    LEFT,
    RIGHT,
}

object LauncherNav {
    val INITIAL_ORDER = listOf(
        BentoCard.FAVORITES,
        BentoCard.FREQUENT,
        BentoCard.RUNNING,
        BentoCard.MEDIA,
        BentoCard.ALL_APPS,
    )

    fun initialCard(available: Set<BentoCard>): BentoCard =
        INITIAL_ORDER.firstOrNull { it in available } ?: BentoCard.ALL_APPS

    // Moves between parent bento cards: UP/DOWN stays in column; LEFT/RIGHT moves across columns
    // picking the available card closest in row. Clamps at outer edges (no wrap).
    fun stepCard(current: BentoCard, dir: NavDir, available: Set<BentoCard>): BentoCard {
        if (available.isEmpty()) return current
        val cur = if (current in available) current else initialCard(available)
        return when (dir) {
            NavDir.UP, NavDir.DOWN -> {
                val colCards = BentoCard.entries.filter { it.col == cur.col && it in available }
                val idx = colCards.indexOf(cur)
                if (idx < 0) return cur
                val next = if (dir == NavDir.UP) idx - 1 else idx + 1
                colCards.getOrElse(next.coerceIn(0, colCards.lastIndex)) { cur }
            }
            NavDir.LEFT, NavDir.RIGHT -> {
                val delta = if (dir == NavDir.LEFT) -1 else 1
                var col = cur.col + delta
                while (col in 0..2) {
                    val colCards = BentoCard.entries.filter { it.col == col && it in available }
                    if (colCards.isNotEmpty()) {
                        return colCards.minBy { kotlin.math.abs(it.row - cur.row) }
                    }
                    col += delta
                }
                cur
            }
        }
    }

    // Wraps across columns (used by L1/R1 pane stepping).
    fun stepPane(current: BentoCard, delta: Int, available: Set<BentoCard>): BentoCard {
        if (available.isEmpty()) return current
        val cur = if (current in available) current else initialCard(available)
        var col = (cur.col + delta + 3) % 3
        repeat(3) {
            val colCards = BentoCard.entries.filter { it.col == col && it in available }
            if (colCards.isNotEmpty()) {
                return colCards.minBy { kotlin.math.abs(it.row - cur.row) }
            }
            col = (col + delta + 3) % 3
        }
        return cur
    }

    // Strict 2D grid step clamped inside [0, count - 1]. Never escapes outer edges.
    fun stepGrid(index: Int, count: Int, cols: Int, dir: NavDir): Int {
        if (count <= 0) return 0
        val c = cols.coerceAtLeast(1)
        val last = count - 1
        val cur = index.coerceIn(0, last)
        return when (dir) {
            NavDir.LEFT -> if (cur % c == 0) cur else cur - 1
            NavDir.RIGHT -> if (cur % c == c - 1 || cur == last) cur else cur + 1
            NavDir.UP -> if (cur < c) cur else cur - c
            NavDir.DOWN -> when {
                cur + c <= last -> cur + c
                cur / c < last / c -> last
                else -> cur
            }
        }
    }

    // Strict 1D linear step clamped inside [0, count - 1].
    fun stepLinear(index: Int, count: Int, delta: Int): Int {
        if (count <= 0) return 0
        return (index.coerceIn(0, count - 1) + delta).coerceIn(0, count - 1)
    }
}
