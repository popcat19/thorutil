package dev.popcat19.thorutil.ayn

import org.junit.Assert.assertEquals
import org.junit.Test

class WindowSwapTest {
    @Test
    fun swapsOnlyTheForegroundAppsOnBothDisplays() {
        assertSwap(
            listOf("move 1 to 4", "move 2 to 0"),
            stack(1, 0), stack(11, 0, visible = false),
            stack(2, 4), stack(12, 4, visible = false),
            stack(3, 8),
        )
    }

    @Test
    fun movesTopAppToBottomHomeAndReturnsTopToHome() {
        assertSwap(
            listOf("move 1 to 4", "home 0"),
            stack(1, 0), stack(11, 0, visible = false),
            stack(21, 4, component = "dev.popcat19.thorutil/.launcher.LauncherSecondaryActivity"),
            stack(12, 4, visible = false),
        )
    }

    @Test
    fun movesBottomAppToTopHomeAndReturnsBottomToHome() {
        assertSwap(
            listOf("move 2 to 0", "home 4"),
            stack(21, 0, type = "home", component = "example.launcher/.Home"),
            stack(11, 0, visible = false),
            stack(2, 4), stack(12, 4, visible = false),
        )
    }

    @Test
    fun doesNothingWhenBothScreensAreOnHomeEvenWithAppsInHistory() {
        assertSwap(
            emptyList(),
            stack(21, 0, type = "home"), stack(11, 0, visible = false),
            stack(22, 4, type = "home"), stack(12, 4, visible = false),
        )
    }

    @Test
    fun ignoresPipAndDoesNotSwapAnAppVisibleBehindHome() {
        assertSwap(
            listOf("move 2 to 0", "home 4"),
            stack(31, 0, mode = "pinned"), stack(21, 0, type = "home"), stack(11, 0),
            stack(32, 4, mode = "pinned"), stack(2, 4),
        )
    }

    @Test
    fun findsTheNextVisibleRootAfterAnInvisibleRoot() {
        assertSwap(
            listOf("move 1 to 4", "home 0"),
            stack(11, 0, visible = false), stack(1, 0), stack(22, 4, type = "home"),
        )
    }

    @Test
    fun ignoresClosingTasksWithoutACompleteTopActivity() {
        assertSwap(
            listOf("move 1 to 4", "home 0"),
            stack(31, 0).substringBefore(" topActivity="),
            stack(32, 0).removeSuffix("}"),
            stack(1, 0), stack(22, 4, type = "home"),
        )
    }

    @Test
    fun repeatsFromTheNewForegroundTasks() {
        assertSwap(listOf("move 1 to 4", "home 0"), stack(1, 0), stack(22, 4, type = "home"))
        assertSwap(listOf("move 1 to 0", "home 4"), stack(21, 0, type = "home"), stack(1, 4))
    }

    @Test
    fun failedMoveDoesNotLaunchHomeOrRunTheSecondMove() {
        for (bottom in listOf(stack(2, 4), stack(22, 4, type = "home"))) {
            val calls = mutableListOf<String>()
            val moved = AynActions.executeWindowSwap(
                stack(1, 0) + "\n" + bottom,
                move = { root, target -> calls.add("move $root to $target"); false },
                showHome = { calls.add("home $it") },
            )
            assertEquals(0, moved)
            assertEquals(listOf("move 1 to 4"), calls)
        }
    }

    @Test
    fun normalTaskListStillIncludesBackgroundApps() {
        val out = listOf(stack(21, 0, type = "home"), stack(11, 0, visible = false)).joinToString("\n")
        assertEquals(listOf(AynActions.Task(11, 0, "example.app/.Main", visible = false)), AynActions.parseTasks(out))
    }

    private fun assertSwap(expected: List<String>, vararg stacks: String) {
        val actual = mutableListOf<String>()
        val moved = AynActions.executeWindowSwap(
            stacks.joinToString("\n"),
            move = { root, target -> actual.add("move $root to $target") },
            showHome = { actual.add("home $it") },
        )
        assertEquals(expected, actual)
        assertEquals(expected.count { it.startsWith("move ") }, moved)
    }

    private fun stack(
        id: Int,
        display: Int,
        type: String = "standard",
        mode: String = "fullscreen",
        visible: Boolean = true,
        component: String = "example.app/.Main",
    ) = """
        RootTask id=$id bounds=[0,0][1240,1080] displayId=$display userId=0
         configuration={1.0 winConfig={ mWindowingMode=$mode mActivityType=$type }}
          taskId=$id: $component bounds=[0,0][1240,1080] userId=0 visible=$visible topActivity=ComponentInfo{$component}
    """.trimIndent()
}
