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
        assertEquals(2, LauncherNav.stepGrid(2, 5, 4, NavDir.UP, wrap = true))
    }
}
