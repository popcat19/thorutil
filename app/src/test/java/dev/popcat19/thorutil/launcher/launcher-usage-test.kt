package dev.popcat19.thorutil.launcher

import dev.popcat19.thorutil.apps.AppUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherUsageTest {
    @Test
    fun scoresOnlyTheNewestWeeklyFile() {
        val dump = """
            file=200
              packages
                package=com.example.current totalTimeUsed=240000 appLaunchCount=3
                package=com.example.idle totalTimeUsed=0 appLaunchCount=0
              events
                time=220 type=ACTIVITY_RESUMED package=com.example.current
            file=100
              packages
                package=com.example.current totalTimeUsed=600000 appLaunchCount=5
                package=com.example.old totalTimeUsed=600000 appLaunchCount=5
        """.trimIndent()

        assertEquals(mapOf("com.example.current" to 12.0), AppUsage.parsePersistedWeeklyDump(dump))
    }

    @Test
    fun missingWeeklyFileProducesNoSystemScores() {
        assertTrue(AppUsage.parsePersistedWeeklyDump("the specified interval does not exist.").isEmpty())
    }
}
