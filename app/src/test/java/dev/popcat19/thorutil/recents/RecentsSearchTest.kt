package dev.popcat19.thorutil.recents

import android.content.ComponentName
import android.graphics.drawable.ColorDrawable
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.launcher.LauncherApp
import dev.popcat19.thorutil.launcher.LauncherApps
import dev.popcat19.thorutil.launcher.LauncherUsage
import dev.popcat19.thorutil.pmd.PromptGlyph
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentsSearchTest {
    private val icon = ColorDrawable(0)

    private fun task(root: Int, display: Int, pkg: String, label: String, visible: Boolean = false) =
        RecentsTask(
            rootId = root,
            taskId = root,
            display = display,
            pkg = pkg,
            component = "$pkg/.Main",
            visible = visible,
            label = label,
            icon = icon,
        )

    private fun app(pkg: String, label: String) = LauncherApp(
        pkg = pkg,
        label = label,
        component = ComponentName(pkg, "$pkg.Main"),
        icon = icon,
    )

    @Test
    fun fuzzyMatchRankingAndIndices() {
        val prefix = LauncherApps.match("Firefox", "fire")
        val word = LauncherApps.match("Retro Arch", "arch")
        val subseq = LauncherApps.match("Endfield", "efd")
        val miss = LauncherApps.match("Firefox", "xyz")

        assertNotNull(prefix)
        assertNotNull(word)
        assertNotNull(subseq)
        assertNull(miss)
        assertArrayEquals(intArrayOf(0, 1, 2, 3), prefix!!.indices)
        assertArrayEquals(intArrayOf(6, 7, 8, 9), word!!.indices)
        assertArrayEquals(intArrayOf(0, 3, 7), subseq!!.indices)
        assertTrue(prefix.score > word.score)
        assertTrue(word.score > subseq.score)
    }

    @Test
    fun packageFallbackMatch() {
        val m = LauncherApps.matchApp("Browser", "org.mozilla.firefox", "moz")
        assertNotNull(m)
        assertEquals(0, m!!.indices.size)
    }

    @Test
    fun emptyQueryShowsActiveTabTasksOnly() {
        val tasks = listOf(
            task(1, AynActions.TOP, "com.top.a", "TopApp", visible = true),
            task(2, AynActions.BOTTOM, "com.bot.b", "BotApp", visible = true),
        )
        val apps = listOf(app("com.other.c", "OtherApp"))

        val topItems = RecentsSearch.buildItems(tasks, apps, emptyMap(), RecentsTab.TOP, "")
        assertEquals(1, topItems.size)
        assertEquals("com.top.a", topItems[0].pkg)

        val botItems = RecentsSearch.buildItems(tasks, apps, emptyMap(), RecentsTab.BOTTOM, "")
        assertEquals(1, botItems.size)
        assertEquals("com.bot.b", botItems[0].pkg)

        val allItems = RecentsSearch.buildItems(tasks, apps, emptyMap(), RecentsTab.ALL, "")
        assertEquals(2, allItems.size)
    }

    @Test
    fun searchMixesTasksFirstThenInstalledAppsWithoutDuplicates() {
        val tasks = listOf(
            task(1, AynActions.BOTTOM, "com.termux", "Termux"),
            task(2, AynActions.TOP, "com.top.terminal", "Terminal Top"),
        )
        val apps = listOf(
            app("com.termux", "Termux"),
            app("com.top.terminal", "Terminal Top"),
            app("com.terracotta", "Terra"),
            app("com.terrier", "Terrier"),
        )
        val usage = mapOf("com.terrier" to 50.0, "com.terracotta" to 1.0)

        val items = RecentsSearch.buildItems(tasks, apps, usage, RecentsTab.TOP, "ter")
        assertEquals(4, items.size)
        // Running tasks first, active tab task prioritized before other-screen task.
        assertTrue(items[0] is RecentsItem.TaskItem)
        assertEquals("com.top.terminal", items[0].pkg)
        assertTrue(items[1] is RecentsItem.TaskItem)
        assertEquals("com.termux", items[1].pkg)
        // Non-running apps follow; exact same prefix length tie broken by usage or shorter label.
        assertTrue(items[2] is RecentsItem.AppItem)
        assertTrue(items[3] is RecentsItem.AppItem)
        assertEquals(setOf("com.terracotta", "com.terrier"), setOf(items[2].pkg, items[3].pkg))
    }

    @Test
    fun usageParsesWeeklyDumpAndDecay() {
        val dump = """
              package=com.termux totalTimeUsed="7:43:05" lastTimeUsed="2026-11-28 02:03:25" appLaunchCount=151 
              package=com.gryphline.endfield.gp totalTimeUsed="2:51:12" lastTimeUsed="2026-11-28 03:16:40" appLaunchCount=22 
              package=com.unused totalTimeUsed="00:00" appLaunchCount=0 
        """.trimIndent()
        val parsed = LauncherUsage.parseWeeklyDump(dump)
        assertTrue((parsed["com.termux"] ?: 0.0) > (parsed["com.gryphline.endfield.gp"] ?: 0.0))
        assertNull(parsed["com.unused"])

        assertEquals(463.0 + 5.0 / 60.0, LauncherUsage.parseMinutes("7:43:05"), 0.01)
        assertEquals(46.0 + 46.0 / 60.0, LauncherUsage.parseMinutes("46:46"), 0.01)

        val now = 1_000_000_000L
        val fresh = LauncherUsage.scoreLocal(3, now - 60_000L, now)
        val old = LauncherUsage.scoreLocal(3, now - 14L * 24 * 3600 * 1000, now)
        assertTrue(fresh > old * 3.0)
    }

    @Test
    fun homeComponentsExcludedFromRecentsAndPrev() {
        assertTrue(RecentsTasks.isHomeComponent("dev.popcat19.thorutil/dev.popcat19.thorutil.launcher.LauncherActivity"))
        assertTrue(RecentsTasks.isHomeComponent("dev.popcat19.thorutil/.launcher.LauncherSecondaryActivity"))
        assertTrue(RecentsTasks.isHomeComponent("com.android.launcher3/.secondarydisplay.SecondaryDisplayLauncher"))
        assertTrue(!RecentsTasks.isHomeComponent("dev.popcat19.thorutil/.MainActivity"))
        assertTrue(!RecentsTasks.isHomeComponent("org.mozilla.firefox/.App"))
    }

    @Test
    fun parseStackListDropsClosingZombieTasksAndHomeTasksAndKeepsPinnedPip() {
        val sample = """
RootTask id=1976 bounds=[0,0][1240,1080] displayId=4 userId=0
 configuration={1.0 winConfig={ mWindowingMode=fullscreen mActivityType=standard }}
  taskId=1976: com.android.settings/com.android.settings.Settings bounds=[0,0][1240,1080] userId=0 visible=false
RootTask id=1971 bounds=[0,0][1240,1080] displayId=4 userId=0
 configuration={1.0 winConfig={ mWindowingMode=fullscreen mActivityType=standard }}
  taskId=1971: dev.popcat19.thorutil/dev.popcat19.thorutil.launcher.LauncherSecondaryActivity bounds=[0,0][1240,1080] userId=0 visible=true topActivity=ComponentInfo{dev.popcat19.thorutil/dev.popcat19.thorutil.launcher.LauncherSecondaryActivity}
RootTask id=1952 bounds=[0,0][1240,1080] displayId=4 userId=0
 configuration={1.0 winConfig={ mWindowingMode=fullscreen mActivityType=standard }}
  taskId=1952: com.mixplorer/com.mixplorer.activities.BrowseActivity bounds=[0,0][1240,1080] userId=0 visible=false topActivity=ComponentInfo{com.mixplorer/com.mixplorer.activities.BrowseActivity}
RootTask id=1954 bounds=[1328,693][1892,1010] displayId=4 userId=0
 configuration={1.0 winConfig={ mWindowingMode=pinned mActivityType=standard }}
  taskId=1954: app.morphe.android.youtube/app.morphe.android.youtube.morphe_black_1 bounds=[1328,693][1892,1010] userId=0 visible=true topActivity=ComponentInfo{app.morphe.android.youtube/app.morphe.android.youtube.morphe_black_1}
        """.trimIndent()
        val tasks = RecentsTasks.parseStackList(sample)
        assertEquals(2, tasks.size)
        assertEquals(1952, tasks[0].rootId)
        assertEquals("com.mixplorer", tasks[0].pkg)
        assertTrue(!tasks[0].pinned)
        assertEquals(1954, tasks[1].rootId)
        assertEquals("app.morphe.android.youtube", tasks[1].pkg)
        assertEquals(AynActions.BOTTOM, tasks[1].display)
        assertTrue(tasks[1].pinned)
    }

    @Test
    fun recentsStateKeepsPipSelectedAndUsesRestoreLabel() {
        val pipTask = RecentsItem.TaskItem(
            RecentsTask(
                rootId = 10,
                taskId = 10,
                display = AynActions.BOTTOM,
                pkg = "com.pip.app",
                component = "com.pip.app/.Main",
                visible = true,
                pinned = true,
                label = "YouTube",
                icon = null,
            ),
        )
        val bgTask = RecentsItem.TaskItem(task(11, AynActions.BOTTOM, "com.bg.app", "BgApp", visible = false))
        assertEquals(0, RecentsState.initialSelectionIndex(listOf(pipTask, bgTask), AynActions.BOTTOM, hasQuery = false))

        val controls = RecentsState.resolveControls(
            selected = pipTask,
            activeTab = RecentsTab.BOTTOM,
            overlayDisplay = AynActions.BOTTOM,
            lockedDisplay = null,
            lockedPkgs = emptySet(),
            favoritePkgs = emptySet(),
            clearableCount = 2,
            clearConfirmPending = false,
            imeActive = false,
            hasQuery = false,
            dualPane = true,
        )
        assertEquals("Restore PiP", controls.primary?.label)
        assertEquals("Restore", controls.primary?.compactLabel)
        assertEquals("Move to Top", controls.secondary[1].label)
    }

    @Test
    fun recentsStateResolvesTaskControlsForNormalLockedAndScreenLocked() {
        val topTask = RecentsItem.TaskItem(task(1, AynActions.TOP, "com.top.a", "TopApp", visible = true))

        val normal = RecentsState.resolveControls(
            selected = topTask,
            activeTab = RecentsTab.TOP,
            overlayDisplay = AynActions.TOP,
            lockedDisplay = null,
            lockedPkgs = emptySet(),
            favoritePkgs = emptySet(),
            clearableCount = 2,
            clearConfirmPending = false,
            imeActive = false,
            hasQuery = false,
            dualPane = true,
        )
        assertEquals(RecentsButtonTone.CTA, normal.primary?.tone)
        assertEquals("Switch", normal.primary?.label)
        assertEquals(4, normal.secondary.size)
        assertEquals(RecentsButtonTone.STANDARD, normal.secondary[0].tone)
        assertEquals(PromptGlyph.L2L3, normal.secondary[0].glyph)
        assertEquals("Lock app", normal.secondary[0].label)
        assertEquals("Move to Bottom", normal.secondary[1].label)
        assertEquals("→ Bottom", normal.secondary[1].compactLabel)
        assertEquals("App info", normal.secondary[2].label)
        assertEquals(RecentsButtonTone.DANGER, normal.secondary[3].tone)
        assertEquals(RecentsButtonTone.DANGER, normal.clearAll.tone)
        assertEquals("Clear 2", normal.clearAll.label)
        assertEquals("Clear 2", normal.clearAll.compactLabel)
        assertEquals(listOf(RecentsFooterKind.NAVIGATE, RecentsFooterKind.BACK), normal.footerFocused.map { it.kind })
        assertEquals("Move", normal.footerFocused[0].label)
        assertEquals(listOf(RecentsFooterKind.TAB, RecentsFooterKind.SEARCH), normal.footerGlobal.map { it.kind })
        assertEquals(PromptGlyph.Y, normal.footerGlobal[1].glyph)
        assertEquals("Search", normal.footerGlobal[1].label)

        val appLocked = RecentsState.resolveControls(
            selected = topTask,
            activeTab = RecentsTab.TOP,
            overlayDisplay = AynActions.TOP,
            lockedDisplay = null,
            lockedPkgs = setOf("com.top.a"),
            favoritePkgs = emptySet(),
            clearableCount = 0,
            clearConfirmPending = false,
            imeActive = false,
            hasQuery = false,
            dualPane = false,
        )
        assertEquals(RecentsButtonTone.ACTIVE, appLocked.secondary[0].tone)
        assertEquals("Unlock app", appLocked.secondary[0].label)
        assertEquals(RecentsButtonTone.DISABLED, appLocked.secondary[3].tone)
        assertEquals(false, appLocked.secondary[3].enabled)
        assertEquals(RecentsButtonTone.DISABLED, appLocked.clearAll.tone)

        val screenLocked = RecentsState.resolveControls(
            selected = topTask,
            activeTab = RecentsTab.TOP,
            overlayDisplay = AynActions.BOTTOM,
            lockedDisplay = AynActions.TOP,
            lockedPkgs = emptySet(),
            favoritePkgs = emptySet(),
            clearableCount = 0,
            clearConfirmPending = false,
            imeActive = false,
            hasQuery = false,
            dualPane = true,
        )
        assertEquals(RecentsButtonTone.DISABLED, screenLocked.primary?.tone)
        assertEquals(RecentsButtonTone.DISABLED, screenLocked.secondary[1].tone)
        assertEquals(RecentsButtonTone.DISABLED, screenLocked.secondary[3].tone)
    }

    @Test
    fun recentsStateResolvesAppControlsConfirmAndBackPrecedence() {
        val appItem = RecentsItem.AppItem(app("com.foo.bar", "Foo"))
        val model = RecentsState.resolveControls(
            selected = appItem,
            activeTab = RecentsTab.BOTTOM,
            overlayDisplay = AynActions.TOP,
            lockedDisplay = null,
            lockedPkgs = emptySet(),
            favoritePkgs = setOf("com.foo.bar"),
            clearableCount = 3,
            clearConfirmPending = true,
            imeActive = false,
            hasQuery = true,
            dualPane = true,
        )
        assertEquals("Launch on Bottom", model.primary?.label)
        assertEquals(PromptGlyph.L2L3, model.secondary[0].glyph)
        assertEquals("Unfavorite", model.secondary[0].label)
        assertEquals(RecentsButtonTone.ACTIVE, model.secondary[0].tone)
        assertEquals("Launch on Top", model.secondary[1].label)
        assertEquals("→ Top", model.secondary[1].compactLabel)
        assertEquals(RecentsButtonTone.CONFIRM, model.clearAll.tone)
        assertEquals("Confirm 3 matches", model.clearAll.label)
        assertEquals("Confirm 3", model.clearAll.compactLabel)
        assertEquals(listOf(RecentsFooterKind.CLEAR, RecentsFooterKind.BACK), model.footerFocused.map { it.kind })
        assertEquals("Confirm 3 matches", model.footerFocused[0].label)
        assertTrue(model.footerGlobal.isEmpty())

        val queryClear = RecentsState.resolveControls(
            selected = appItem,
            activeTab = RecentsTab.BOTTOM,
            overlayDisplay = AynActions.TOP,
            lockedDisplay = null,
            lockedPkgs = emptySet(),
            favoritePkgs = emptySet(),
            clearableCount = 3,
            clearConfirmPending = false,
            imeActive = false,
            hasQuery = true,
            dualPane = true,
        )
        assertEquals(RecentsButtonTone.DANGER, queryClear.clearAll.tone)
        assertEquals("Clear 3 matches", queryClear.clearAll.label)
        assertEquals("Clear 3", queryClear.clearAll.compactLabel)

        val nonQueryConfirm = RecentsState.resolveControls(
            selected = appItem,
            activeTab = RecentsTab.BOTTOM,
            overlayDisplay = AynActions.TOP,
            lockedDisplay = null,
            lockedPkgs = emptySet(),
            favoritePkgs = emptySet(),
            clearableCount = 3,
            clearConfirmPending = true,
            imeActive = false,
            hasQuery = false,
            dualPane = true,
        )
        assertEquals("Confirm clear 3", nonQueryConfirm.clearAll.label)
        assertEquals("Confirm 3", nonQueryConfirm.clearAll.compactLabel)
        assertEquals("Confirm clear 3", nonQueryConfirm.footerFocused[0].label)

        assertEquals(
            RecentsBackOutcome.CANCEL_CLEAR_CONFIRM,
            RecentsState.resolveBack(clearConfirmPending = true, imeActive = true, hasQuery = true),
        )
        assertEquals(
            RecentsBackOutcome.EXIT_IME,
            RecentsState.resolveBack(clearConfirmPending = false, imeActive = true, hasQuery = true),
        )
        assertEquals(
            RecentsBackOutcome.CLEAR_QUERY,
            RecentsState.resolveBack(clearConfirmPending = false, imeActive = false, hasQuery = true),
        )
        assertEquals(
            RecentsBackOutcome.DISMISS,
            RecentsState.resolveBack(clearConfirmPending = false, imeActive = false, hasQuery = false),
        )
    }

    @Test
    fun clearConfirmGuardIgnoresPendingWhenNothingClearable() {
        val topTask = RecentsItem.TaskItem(task(1, AynActions.TOP, "com.top.a", "TopApp", visible = true))
        val model = RecentsState.resolveControls(
            selected = topTask,
            activeTab = RecentsTab.TOP,
            overlayDisplay = AynActions.TOP,
            lockedDisplay = null,
            lockedPkgs = setOf("com.top.a"),
            favoritePkgs = emptySet(),
            clearableCount = 0,
            clearConfirmPending = true,
            imeActive = false,
            hasQuery = false,
            dualPane = true,
        )
        assertEquals(RecentsButtonTone.DISABLED, model.clearAll.tone)
        assertEquals(false, model.clearAll.enabled)
        assertEquals("Clear all", model.clearAll.label)
        assertEquals(listOf(RecentsFooterKind.NAVIGATE, RecentsFooterKind.BACK), model.footerFocused.map { it.kind })
        assertEquals("Back", model.footerFocused[1].label)
        assertEquals(listOf(RecentsFooterKind.TAB, RecentsFooterKind.SEARCH), model.footerGlobal.map { it.kind })
    }

    @Test
    fun initialSelectionIndexFocusesPreviousAppWhenForegroundTaskOnOverlayDisplay() {
        val visTop = RecentsItem.TaskItem(task(1, AynActions.TOP, "com.a", "App A", visible = true))
        val bgTop = RecentsItem.TaskItem(task(2, AynActions.TOP, "com.b", "App B", visible = false))
        val visBot = RecentsItem.TaskItem(task(3, AynActions.BOTTOM, "com.c", "App C", visible = true))
        val appItem = RecentsItem.AppItem(app("com.d", "App D"))

        assertEquals(0, RecentsState.initialSelectionIndex(emptyList(), AynActions.TOP, hasQuery = false))
        assertEquals(0, RecentsState.initialSelectionIndex(listOf(visTop), AynActions.TOP, hasQuery = false))
        assertEquals(1, RecentsState.initialSelectionIndex(listOf(visTop, bgTop), AynActions.TOP, hasQuery = false))
        assertEquals(0, RecentsState.initialSelectionIndex(listOf(visTop, bgTop), AynActions.TOP, hasQuery = true))
        assertEquals(0, RecentsState.initialSelectionIndex(listOf(visBot, bgTop), AynActions.TOP, hasQuery = false))
        assertEquals(0, RecentsState.initialSelectionIndex(listOf(bgTop, visTop), AynActions.TOP, hasQuery = false))
        assertEquals(0, RecentsState.initialSelectionIndex(listOf(appItem, bgTop), AynActions.TOP, hasQuery = false))
    }

    @Test
    fun resolveSelectionIndexPreservesIdentityAndClampsOnRemoval() {
        val t1 = RecentsItem.TaskItem(task(10, AynActions.TOP, "com.a", "Alpha"))
        val t2 = RecentsItem.TaskItem(task(20, AynActions.TOP, "com.b", "Beta"))
        val a1 = RecentsItem.AppItem(app("com.c", "Gamma"))
        val a2 = RecentsItem.AppItem(app("com.d", "Delta"))

        // TaskItem moved from index 0 to index 1.
        assertEquals(
            1,
            RecentsState.resolveSelectionIndex(listOf(t1, t2), 0, listOf(t2, t1), keepSelection = true),
        )
        // AppItem moved from index 1 to index 2.
        assertEquals(
            2,
            RecentsState.resolveSelectionIndex(listOf(t1, a1, a2), 1, listOf(t1, a2, a1), keepSelection = true),
        )
        // Removed middle item keeps cursor at same index.
        assertEquals(
            1,
            RecentsState.resolveSelectionIndex(listOf(t1, t2, a1), 1, listOf(t1, a1), keepSelection = true),
        )
        // Removed tail item clamps to lastIndex.
        assertEquals(
            1,
            RecentsState.resolveSelectionIndex(listOf(t1, t2, a1), 2, listOf(t1, t2), keepSelection = true),
        )
        // keepSelection = false or empty nextItems always resets to 0.
        assertEquals(
            0,
            RecentsState.resolveSelectionIndex(listOf(t1, t2), 1, listOf(t1, t2), keepSelection = false),
        )
        assertEquals(
            0,
            RecentsState.resolveSelectionIndex(listOf(t1, t2), 1, emptyList(), keepSelection = true),
        )
    }

    @Test
    fun recentsStateResolvesScreenLockedAppItemControls() {
        val appItem = RecentsItem.AppItem(app("com.foo.bar", "Foo"))

        val primaryLocked = RecentsState.resolveControls(
            selected = appItem,
            activeTab = RecentsTab.TOP,
            overlayDisplay = AynActions.BOTTOM,
            lockedDisplay = AynActions.TOP,
            lockedPkgs = emptySet(),
            favoritePkgs = emptySet(),
            clearableCount = 0,
            clearConfirmPending = false,
            imeActive = false,
            hasQuery = true,
            dualPane = true,
        )
        assertEquals(RecentsButtonTone.DISABLED, primaryLocked.primary?.tone)
        assertEquals(false, primaryLocked.primary?.enabled)
        assertEquals("Launch on Top", primaryLocked.primary?.label)
        assertEquals(RecentsButtonTone.STANDARD, primaryLocked.secondary[0].tone)
        assertEquals(PromptGlyph.L2L3, primaryLocked.secondary[0].glyph)
        assertEquals(RecentsButtonTone.STANDARD, primaryLocked.secondary[1].tone)
        assertEquals(true, primaryLocked.secondary[1].enabled)
        assertEquals("→ Bottom", primaryLocked.secondary[1].compactLabel)
        assertEquals(true, primaryLocked.secondary[2].enabled)

        val otherLocked = RecentsState.resolveControls(
            selected = appItem,
            activeTab = RecentsTab.TOP,
            overlayDisplay = AynActions.TOP,
            lockedDisplay = AynActions.BOTTOM,
            lockedPkgs = emptySet(),
            favoritePkgs = emptySet(),
            clearableCount = 0,
            clearConfirmPending = false,
            imeActive = false,
            hasQuery = true,
            dualPane = true,
        )
        assertEquals(RecentsButtonTone.CTA, otherLocked.primary?.tone)
        assertEquals(true, otherLocked.primary?.enabled)
        assertEquals(RecentsButtonTone.DISABLED, otherLocked.secondary[1].tone)
        assertEquals(false, otherLocked.secondary[1].enabled)
    }

    @Test
    fun emptySelectionFooterLabelsAcrossImeAndQueryStates() {
        fun resolve(ime: Boolean, query: Boolean) = RecentsState.resolveControls(
            selected = null,
            activeTab = RecentsTab.TOP,
            overlayDisplay = AynActions.TOP,
            lockedDisplay = null,
            lockedPkgs = emptySet(),
            favoritePkgs = emptySet(),
            clearableCount = 0,
            clearConfirmPending = false,
            imeActive = ime,
            hasQuery = query,
            dualPane = true,
        )

        val idle = resolve(ime = false, query = false)
        assertNull(idle.primary)
        assertTrue(idle.secondary.isEmpty())
        assertEquals(listOf(RecentsFooterKind.BACK), idle.footerFocused.map { it.kind })
        assertEquals("Back", idle.footerFocused[0].label)
        assertEquals(PromptGlyph.Y, idle.footerGlobal[1].glyph)
        assertEquals("Search", idle.footerGlobal[1].label)

        val withQuery = resolve(ime = false, query = true)
        assertEquals("Clear", withQuery.footerFocused[0].label)
        assertEquals("Search", withQuery.footerGlobal[1].label)

        val imeEmpty = resolve(ime = true, query = false)
        assertEquals("Hide KB", imeEmpty.footerFocused[0].label)
        assertEquals("Hide KB", imeEmpty.footerGlobal[1].label)

        val imeWithQuery = resolve(ime = true, query = true)
        assertEquals("Hide KB", imeWithQuery.footerFocused[0].label)
        assertEquals("Clear", imeWithQuery.footerGlobal[1].label)
    }

    @Test
    fun recentsStateStepsTabsAndIndicesWithWrapAndRepeatClamp() {
        assertEquals(RecentsTab.BOTTOM, RecentsState.stepTab(RecentsTab.TOP, 1))
        assertEquals(RecentsTab.ALL, RecentsState.stepTab(RecentsTab.TOP, -1))
        assertEquals(2, RecentsState.stepIndex(0, 3, -1, wrap = true))
        assertEquals(0, RecentsState.stepIndex(0, 3, -1, wrap = false))
        assertEquals(0, RecentsState.stepIndex(2, 3, 1, wrap = true))
        assertEquals(2, RecentsState.stepIndex(2, 3, 1, wrap = false))
    }
}
