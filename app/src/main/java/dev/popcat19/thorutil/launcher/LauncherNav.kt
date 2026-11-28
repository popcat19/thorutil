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
    // picking the available card closest in row. Wraps on fresh press (wrap=true), clamps on repeat (wrap=false).
    fun stepCard(
        current: BentoCard,
        dir: NavDir,
        available: Set<BentoCard>,
        wrap: Boolean = true,
    ): BentoCard {
        if (available.isEmpty()) return current
        val cur = if (current in available) current else initialCard(available)
        return when (dir) {
            NavDir.UP, NavDir.DOWN -> {
                val colCards = BentoCard.entries.filter { it.col == cur.col && it in available }
                val idx = colCards.indexOf(cur)
                if (idx < 0) return cur
                val delta = if (dir == NavDir.UP) -1 else 1
                val next = if (wrap) (idx + delta).mod(colCards.size) else (idx + delta).coerceIn(0, colCards.lastIndex)
                colCards[next]
            }
            NavDir.LEFT, NavDir.RIGHT -> {
                val availCols = (0..2).filter { c -> BentoCard.entries.any { it.col == c && it in available } }
                if (availCols.isEmpty()) return cur
                val curIdx = availCols.indexOf(cur.col).coerceAtLeast(0)
                val delta = if (dir == NavDir.LEFT) -1 else 1
                val targetIdx = if (wrap) {
                    (curIdx + delta).mod(availCols.size)
                } else {
                    (curIdx + delta).coerceIn(0, availCols.lastIndex)
                }
                if (targetIdx == curIdx && !wrap) return cur
                val targetCol = availCols[targetIdx]
                val colCards = BentoCard.entries.filter { it.col == targetCol && it in available }
                colCards.minByOrNull { kotlin.math.abs(it.row - cur.row) } ?: cur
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

    // Strict 2D grid step inside [0, count - 1]. Never escapes outer card.
    // Wraps within the row/column on fresh press (wrap=true), clamps on held repeat (wrap=false).
    fun stepGrid(index: Int, count: Int, cols: Int, dir: NavDir, wrap: Boolean = true): Int {
        if (count <= 0) return 0
        val c = cols.coerceAtLeast(1)
        val last = count - 1
        val cur = index.coerceIn(0, last)
        val row = cur / c
        val col = cur % c
        val rowStart = row * c
        val rowEnd = minOf(rowStart + c - 1, last)
        val lastRow = last / c
        return when (dir) {
            NavDir.LEFT -> when {
                cur > rowStart -> cur - 1
                wrap -> rowEnd
                else -> cur
            }
            NavDir.RIGHT -> when {
                cur < rowEnd -> cur + 1
                wrap -> rowStart
                else -> cur
            }
            NavDir.UP -> when {
                cur >= c -> cur - c
                wrap -> {
                    val target = lastRow * c + col
                    if (target <= last) target else ((lastRow - 1).coerceAtLeast(0) * c + col).coerceAtMost(last)
                }
                else -> cur
            }
            NavDir.DOWN -> when {
                cur + c <= last -> cur + c
                row < lastRow -> last
                wrap -> col.coerceAtMost(last)
                else -> cur
            }
        }
    }

    // Strict 1D linear step inside [0, count - 1]. Wraps on fresh press, clamps on held repeat.
    fun stepLinear(index: Int, count: Int, delta: Int, wrap: Boolean = true): Int {
        if (count <= 0) return 0
        val cur = index.coerceIn(0, count - 1)
        return if (wrap) (cur + delta).mod(count) else (cur + delta).coerceIn(0, count - 1)
    }
}
