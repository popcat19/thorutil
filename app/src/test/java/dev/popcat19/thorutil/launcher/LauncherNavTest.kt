package dev.popcat19.thorutil.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherNavTest {
    @Test
    fun parentCardTraversalMatchesRowsAndColumns() {
        val all = setOf(
            BentoCard.MEDIA,
            BentoCard.RUNNING,
            BentoCard.FAVORITES,
            BentoCard.FREQUENT,
            BentoCard.ALL_APPS,
        )
        assertEquals(BentoCard.FAVORITES, LauncherNav.initialCard(all))
        assertEquals(BentoCard.FREQUENT, LauncherNav.stepCard(BentoCard.FAVORITES, NavDir.DOWN, all))
        assertEquals(BentoCard.FAVORITES, LauncherNav.stepCard(BentoCard.FREQUENT, NavDir.UP, all))
        // Left/right jumps across columns reset to the start (top) card of the target column.
        assertEquals(BentoCard.MEDIA, LauncherNav.stepCard(BentoCard.FAVORITES, NavDir.LEFT, all))
        assertEquals(BentoCard.MEDIA, LauncherNav.stepCard(BentoCard.FREQUENT, NavDir.LEFT, all))
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepCard(BentoCard.FAVORITES, NavDir.RIGHT, all))
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepCard(BentoCard.FREQUENT, NavDir.RIGHT, all))
        // Fresh tap wraps across columns and within a column.
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepCard(BentoCard.MEDIA, NavDir.LEFT, all, wrap = true))
        assertEquals(BentoCard.MEDIA, LauncherNav.stepCard(BentoCard.ALL_APPS, NavDir.RIGHT, all, wrap = true))
        assertEquals(BentoCard.FREQUENT, LauncherNav.stepCard(BentoCard.FAVORITES, NavDir.UP, all, wrap = true))
        // Held repeat clamps at outer edges.
        assertEquals(BentoCard.MEDIA, LauncherNav.stepCard(BentoCard.MEDIA, NavDir.LEFT, all, wrap = false))
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepCard(BentoCard.ALL_APPS, NavDir.RIGHT, all, wrap = false))
    }

    @Test
    fun parentCardTraversalSkipsMissingCards() {
        val noMid = setOf(BentoCard.RUNNING, BentoCard.ALL_APPS)
        assertEquals(BentoCard.RUNNING, LauncherNav.initialCard(noMid))
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepCard(BentoCard.RUNNING, NavDir.RIGHT, noMid))
        assertEquals(BentoCard.RUNNING, LauncherNav.stepCard(BentoCard.ALL_APPS, NavDir.LEFT, noMid))
    }

    @Test
    fun paneSteppingWrapsAcrossAvailableColumns() {
        val all = BentoCard.entries.toSet()
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepPane(BentoCard.FAVORITES, 1, all))
        assertEquals(BentoCard.MEDIA, LauncherNav.stepPane(BentoCard.ALL_APPS, 1, all))
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepPane(BentoCard.MEDIA, -1, all))
    }

    @Test
    fun strictGridStepWrapsOnTapAndClampsOnRepeat() {
        // 8 items in 4-col grid: row 0 = 0..3, row 1 = 4..7
        // Fresh tap wraps inside the card (never escapes to another card).
        assertEquals(3, LauncherNav.stepGrid(0, 8, 4, NavDir.LEFT, wrap = true))
        assertEquals(4, LauncherNav.stepGrid(0, 8, 4, NavDir.UP, wrap = true))
        assertEquals(0, LauncherNav.stepGrid(3, 8, 4, NavDir.RIGHT, wrap = true))
        assertEquals(7, LauncherNav.stepGrid(3, 8, 4, NavDir.DOWN, wrap = true))
        assertEquals(3, LauncherNav.stepGrid(7, 8, 4, NavDir.DOWN, wrap = true))
        assertEquals(4, LauncherNav.stepGrid(7, 8, 4, NavDir.RIGHT, wrap = true))
        // Held repeat clamps cleanly at inner edges.
        assertEquals(0, LauncherNav.stepGrid(0, 8, 4, NavDir.LEFT, wrap = false))
        assertEquals(0, LauncherNav.stepGrid(0, 8, 4, NavDir.UP, wrap = false))
        assertEquals(3, LauncherNav.stepGrid(3, 8, 4, NavDir.RIGHT, wrap = false))
        assertEquals(7, LauncherNav.stepGrid(7, 8, 4, NavDir.DOWN, wrap = false))
        // Partial bottom row: 5 items in 4-col grid (row 0 = 0..3, row 1 = 4).
        assertEquals(4, LauncherNav.stepGrid(2, 5, 4, NavDir.DOWN, wrap = true))
        assertEquals(4, LauncherNav.stepGrid(4, 5, 4, NavDir.RIGHT, wrap = true))
        assertEquals(0, LauncherNav.stepGrid(4, 5, 4, NavDir.DOWN, wrap = true))
        assertEquals(4, LauncherNav.stepGrid(2, 5, 4, NavDir.UP, wrap = true))
        assertEquals(2, LauncherNav.stepGrid(2, 5, 4, NavDir.UP, wrap = false))
    }

    @Test
    fun edgeCasesForEmptySingleAndNegativePaneDeltas() {
        val empty = emptySet<BentoCard>()
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepCard(BentoCard.ALL_APPS, NavDir.RIGHT, empty))
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepPane(BentoCard.ALL_APPS, 1, empty))

        val onlyApps = setOf(BentoCard.ALL_APPS)
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepCard(BentoCard.ALL_APPS, NavDir.LEFT, onlyApps))
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepCard(BentoCard.ALL_APPS, NavDir.DOWN, onlyApps))
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepPane(BentoCard.ALL_APPS, -4, onlyApps))

        val all = BentoCard.entries.toSet()
        // Negative deltas beyond -3 wrap cleanly via Kotlin mod(3).
        assertEquals(BentoCard.MEDIA, LauncherNav.stepPane(BentoCard.FAVORITES, -4, all))
        assertEquals(BentoCard.ALL_APPS, LauncherNav.stepPane(BentoCard.FAVORITES, 4, all))
        assertEquals(BentoCard.FAVORITES, LauncherNav.stepPane(BentoCard.FAVORITES, 0, all))

        // Linear step wraps on fresh tap, clamps on repeat, handles count <= 1.
        assertEquals(0, LauncherNav.stepLinear(0, 0, 1, wrap = true))
        assertEquals(0, LauncherNav.stepLinear(0, 1, -1, wrap = true))
        assertEquals(2, LauncherNav.stepLinear(0, 3, -1, wrap = true))
        assertEquals(0, LauncherNav.stepLinear(0, 3, -1, wrap = false))
        assertEquals(0, LauncherNav.stepLinear(2, 3, 1, wrap = true))
        assertEquals(2, LauncherNav.stepLinear(2, 3, 1, wrap = false))
    }

    @Test
    fun remapSelectionIndexFollowsIdentityAndClampsOnRemoval() {
        val old = listOf("a", "b", "c")
        // Reordered: "b" moved to index 0 -> follows "b"
        assertEquals(0, LauncherNav.remapSelectionIndex(old, 1, listOf("b", "a", "c")) { it })
        // Removed middle item "b" -> clamps to index 1 ("c")
        assertEquals(1, LauncherNav.remapSelectionIndex(old, 1, listOf("a", "c")) { it })
        // Removed last item "c" -> clamps to new lastIndex 1 ("b")
        assertEquals(1, LauncherNav.remapSelectionIndex(old, 2, listOf("a", "b")) { it })
        // Empty new list -> 0
        assertEquals(0, LauncherNav.remapSelectionIndex(old, 1, emptyList<String>()) { it })
    }

    @Test
    fun resolveStickDirRespectsHatAndHysteresis() {
        // Hat overrides stick
        assertEquals(NavDir.LEFT, LauncherNav.resolveStickDir(-1f, 0f, 0.9f, 0f, null))
        // Deadzone entry >= 0.55
        assertEquals(null, LauncherNav.resolveStickDir(0f, 0f, 0.40f, 0.20f, null))
        assertEquals(NavDir.RIGHT, LauncherNav.resolveStickDir(0f, 0f, 0.60f, 0.20f, null))
        // Hold hysteresis stays latched at 0.35 and releases below 0.30
        assertEquals(NavDir.RIGHT, LauncherNav.resolveStickDir(0f, 0f, 0.35f, 0.20f, NavDir.RIGHT))
        assertEquals(null, LauncherNav.resolveStickDir(0f, 0f, 0.25f, 0.10f, NavDir.RIGHT))
        // Diagonal 0.7f dominance preserves prior axis
        assertEquals(NavDir.DOWN, LauncherNav.resolveStickDir(0f, 0f, 0.60f, 0.50f, NavDir.DOWN))
        // Dominant orthogonal axis switches direction
        assertEquals(NavDir.RIGHT, LauncherNav.resolveStickDir(0f, 0f, 0.85f, 0.35f, NavDir.DOWN))
    }

    @Test
    fun selectActionStaysUnboundAtCardsLevelAndOpensAppInfoInside() {
        assertEquals(HomeSelectAction.NONE, LauncherNav.selectAction(NavLevel.CARDS))
        assertEquals(HomeSelectAction.APP_INFO, LauncherNav.selectAction(NavLevel.INSIDE))
    }

    @Test
    fun touchAxisLockFavorsVerticalCardScrollOnDiagonalDrags() {
        val slop = 18f
        // Sub-slop movement remains unlocked.
        assertEquals(TouchScrollAxis.NONE, LauncherNav.resolveTouchAxis(10f, 12f, slop))
        // Pure vertical and slightly diagonal vertical drags lock vertical.
        assertEquals(TouchScrollAxis.VERTICAL, LauncherNav.resolveTouchAxis(0f, 24f, slop))
        assertEquals(TouchScrollAxis.VERTICAL, LauncherNav.resolveTouchAxis(22f, 24f, slop))
        assertEquals(TouchScrollAxis.VERTICAL, LauncherNav.resolveTouchAxis(-25f, 22f, slop))
        // Clear horizontal drag (> 1.25x vertical) locks horizontal.
        assertEquals(TouchScrollAxis.HORIZONTAL, LauncherNav.resolveTouchAxis(30f, 20f, slop))
        assertEquals(TouchScrollAxis.HORIZONTAL, LauncherNav.resolveTouchAxis(-24f, 5f, slop))
        // Horizontal slightly past slop while vertical is below slop still locks horizontal.
        assertEquals(TouchScrollAxis.HORIZONTAL, LauncherNav.resolveTouchAxis(20f, 12f, slop))
    }
}
