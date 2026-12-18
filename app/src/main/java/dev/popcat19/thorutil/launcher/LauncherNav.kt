package dev.popcat19.thorutil.launcher

import dev.popcat19.thorutil.pmd.CardLevel
import dev.popcat19.thorutil.pmd.NavAction
import dev.popcat19.thorutil.pmd.NavIntent
import dev.popcat19.thorutil.pmd.NavPolicy
import dev.popcat19.thorutil.pmd.NavScope
import dev.popcat19.thorutil.pmd.PmdDirection
import dev.popcat19.thorutil.pmd.Stratified
import dev.popcat19.thorutil.pmd.action
import dev.popcat19.thorutil.pmd.scope
import kotlin.math.abs

// Purpose: Map available Home cards, app grids and native overlays onto Stratified navigation.

typealias NavLevel = CardLevel
typealias NavDir = PmdDirection

enum class BentoCard(val col: Int, val row: Int, val title: String) {
    MEDIA(0, 0, "Media"),
    RUNNING(0, 1, "Running"),
    FAVORITES(1, 0, "Favorites"),
    FREQUENT(1, 1, "Frequent"),
    ALL_APPS(2, 0, "All apps"),
}

enum class HomeSelectAction { NONE, APP_INFO }
enum class TouchScrollAxis { NONE, HORIZONTAL, VERTICAL }

internal enum class HomeBack { DISMISS_MENU, HIDE_IME, CLEAR_QUERY, CLOSE_CARD, HOST }

object LauncherNav {
    const val TOUCH_HORIZONTAL_DOMINANCE = 1.25f
    val INITIAL_ORDER = listOf(BentoCard.FAVORITES, BentoCard.FREQUENT, BentoCard.RUNNING, BentoCard.MEDIA, BentoCard.ALL_APPS)

    // Keep Select unbound on cards for the system double-press mouse toggle.
    fun selectAction(navLevel: NavLevel): HomeSelectAction = when (navLevel) {
        NavLevel.CARDS -> HomeSelectAction.NONE
        NavLevel.INSIDE -> HomeSelectAction.APP_INFO
    }

    internal fun activate(level: NavLevel, hasItem: Boolean, searchable: Boolean): NavAction? =
        level.scope.action(NavIntent.ACTIVATE, hasItem || (level == NavLevel.CARDS && searchable))

    internal fun back(level: NavLevel, menu: Boolean, ime: Boolean, query: Boolean): HomeBack = when {
        menu && NavScope.MODAL.back == NavAction.DISMISS -> HomeBack.DISMISS_MENU
        ime && NavScope.EDITOR.back == NavAction.FINISH -> HomeBack.HIDE_IME
        query -> HomeBack.CLEAR_QUERY
        level.scope.back == NavAction.CLOSE_CARD -> HomeBack.CLOSE_CARD
        else -> HomeBack.HOST
    }

    fun resolveTouchAxis(
        dx: Float, dy: Float, touchSlop: Float, horizontalDominance: Float = TOUCH_HORIZONTAL_DOMINANCE,
    ): TouchScrollAxis {
        val slop = touchSlop.coerceAtLeast(1f)
        val ax = abs(dx)
        val ay = abs(dy)
        return when {
            ax > ay * horizontalDominance && ax >= slop -> TouchScrollAxis.HORIZONTAL
            ay >= slop -> TouchScrollAxis.VERTICAL
            else -> TouchScrollAxis.NONE
        }
    }

    fun initialCard(available: Set<BentoCard>): BentoCard =
        INITIAL_ORDER.firstOrNull { it in available } ?: BentoCard.ALL_APPS

    private fun columns(available: Set<BentoCard>) = BentoCard.entries.groupBy { it.col }.toSortedMap().values.map { column ->
        column.filter { it in available }.sortedBy { it.row }
    }

    fun stepCard(current: BentoCard, dir: NavDir, available: Set<BentoCard>, wrap: Boolean = NavPolicy.freshWrap): BentoCard {
        if (available.isEmpty()) return current
        return Stratified.move(current.takeIf { it in available } ?: initialCard(available), columns(available), dir, wrap)
    }

    fun stepPane(current: BentoCard, delta: Int, available: Set<BentoCard>): BentoCard {
        if (available.isEmpty()) return current
        return Stratified.pane(current.takeIf { it in available } ?: initialCard(available), columns(available), delta)
    }

    // A short final app row lands on its last cell when the requested column is missing.
    fun stepGrid(index: Int, count: Int, cols: Int, dir: NavDir, wrap: Boolean = NavPolicy.freshWrap): Int {
        if (count <= 0) return 0
        val c = cols.coerceAtLeast(1)
        val cur = index.coerceIn(0, count - 1)
        val row = cur / c
        val col = cur % c
        if (dir.vertical) {
            val next = Stratified.linear(row, (count - 1) / c + 1, dir.delta, wrap)
            return minOf(next * c + col, count - 1)
        }
        val start = row * c
        return start + Stratified.linear(col, minOf(c, count - start), dir.delta, wrap)
    }

    fun stepLinear(index: Int, count: Int, delta: Int, wrap: Boolean = NavPolicy.freshWrap): Int =
        Stratified.linear(index, count, delta, wrap)

    fun <T, K> remapSelectionIndex(oldItems: List<T>, oldIndex: Int, newItems: List<T>, keySelector: (T) -> K): Int {
        if (newItems.isEmpty()) return 0
        val prev = oldItems.getOrNull(oldIndex)
        if (prev != null) {
            val prevKey = keySelector(prev)
            val found = newItems.indexOfFirst { keySelector(it) == prevKey }
            if (found >= 0) return found
        }
        return oldIndex.coerceIn(0, newItems.lastIndex)
    }

    fun resolveStickDir(hatX: Float, hatY: Float, sx: Float, sy: Float, prev: NavDir?): NavDir? =
        Stratified.stick(hatX, hatY, sx, sy, prev)
}
