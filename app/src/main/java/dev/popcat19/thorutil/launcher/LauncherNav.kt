package dev.popcat19.thorutil.launcher

import kotlin.math.abs

enum class NavLevel {
    CARDS,
    INSIDE,
}

enum class BentoCard(val col: Int, val row: Int, val title: String) {
    MEDIA(0, 0, "Media"),
    RUNNING(0, 1, "Running"),
    FAVORITES(1, 0, "Favorites"),
    FREQUENT(1, 1, "Frequent"),
    ALL_APPS(2, 0, "All apps"),
}

enum class NavDir {
    UP,
    DOWN,
    LEFT,
    RIGHT,
}

enum class HomeSelectAction {
    NONE,
    APP_INFO,
}

enum class TouchScrollAxis {
    NONE,
    HORIZONTAL,
    VERTICAL,
}

object LauncherNav {
    const val TOUCH_HORIZONTAL_DOMINANCE = 1.25f

    val INITIAL_ORDER = listOf(
        BentoCard.FAVORITES,
        BentoCard.FREQUENT,
        BentoCard.RUNNING,
        BentoCard.MEDIA,
        BentoCard.ALL_APPS,
    )

    // SELECT stays unbound at parent card level so double-press SELECT (thor-mouse toggle)
    // never launches ThorUtil Settings from Home; inside a card it still opens App Info.
    fun selectAction(navLevel: NavLevel): HomeSelectAction = when (navLevel) {
        NavLevel.CARDS -> HomeSelectAction.NONE
        NavLevel.INSIDE -> HomeSelectAction.APP_INFO
    }

    // Directional lock for nested horizontal strip vs vertical card scrolling.
    // Favors vertical scroll on slightly diagonal thumb drags unless horizontal motion clearly wins.
    fun resolveTouchAxis(
        dx: Float,
        dy: Float,
        touchSlop: Float,
        horizontalDominance: Float = TOUCH_HORIZONTAL_DOMINANCE,
    ): TouchScrollAxis {
        val slop = touchSlop.coerceAtLeast(1f)
        val ax = abs(dx)
        val ay = abs(dy)
        if (ax < slop && ay < slop) return TouchScrollAxis.NONE
        return if (ax > ay * horizontalDominance && ax >= slop) {
            TouchScrollAxis.HORIZONTAL
        } else if (ay >= slop) {
            TouchScrollAxis.VERTICAL
        } else {
            TouchScrollAxis.NONE
        }
    }

    fun initialCard(available: Set<BentoCard>): BentoCard =
        INITIAL_ORDER.firstOrNull { it in available } ?: BentoCard.ALL_APPS

    // Moves between parent bento cards: UP/DOWN stays in column; LEFT/RIGHT moves across columns
    // resetting to the start (top) card of the target column. Wraps on fresh press (wrap=true), clamps on repeat (wrap=false).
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
                colCards.firstOrNull() ?: cur
            }
        }
    }

    // Wraps across columns (used by L1/R1 pane stepping), resetting to the start card of the target column.
    fun stepPane(current: BentoCard, delta: Int, available: Set<BentoCard>): BentoCard {
        if (available.isEmpty()) return current
        val cur = if (current in available) current else initialCard(available)
        if (delta == 0) return cur
        val stepDir = if (delta > 0) 1 else -1
        var col = (cur.col + delta).mod(3)
        repeat(3) {
            val colCards = BentoCard.entries.filter { it.col == col && it in available }
            if (colCards.isNotEmpty()) {
                return colCards.first()
            }
            col = (col + stepDir).mod(3)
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
                    if (target <= last) target else last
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

    // Preserves selection by item identity across list refreshes; falls back to clamped previous index.
    fun <T, K> remapSelectionIndex(
        oldItems: List<T>,
        oldIndex: Int,
        newItems: List<T>,
        keySelector: (T) -> K,
    ): Int {
        if (newItems.isEmpty()) return 0
        val prev = oldItems.getOrNull(oldIndex)
        if (prev != null) {
            val prevKey = keySelector(prev)
            val found = newItems.indexOfFirst { keySelector(it) == prevKey }
            if (found >= 0) return found
        }
        return oldIndex.coerceIn(0, newItems.lastIndex)
    }

    // Resolves hat + left-stick input with hysteresis to prevent diagonal jitter.
    fun resolveStickDir(hatX: Float, hatY: Float, sx: Float, sy: Float, prev: NavDir?): NavDir? {
        val ahx = abs(hatX)
        val ahy = abs(hatY)
        if (ahy >= 0.5f || ahx >= 0.5f) {
            return if (ahy >= ahx) {
                if (hatY < 0f) NavDir.UP else NavDir.DOWN
            } else {
                if (hatX < 0f) NavDir.LEFT else NavDir.RIGHT
            }
        }
        val ax = abs(sx)
        val ay = abs(sy)
        when (prev) {
            NavDir.UP -> if (sy <= -0.30f && ay >= ax * 0.7f) return NavDir.UP
            NavDir.DOWN -> if (sy >= 0.30f && ay >= ax * 0.7f) return NavDir.DOWN
            NavDir.LEFT -> if (sx <= -0.30f && ax >= ay * 0.7f) return NavDir.LEFT
            NavDir.RIGHT -> if (sx >= 0.30f && ax >= ay * 0.7f) return NavDir.RIGHT
            null -> Unit
        }
        if (ax < 0.55f && ay < 0.55f) return null
        return if (ay >= ax) {
            if (sy < 0f) NavDir.UP else NavDir.DOWN
        } else {
            if (sx < 0f) NavDir.LEFT else NavDir.RIGHT
        }
    }
}
