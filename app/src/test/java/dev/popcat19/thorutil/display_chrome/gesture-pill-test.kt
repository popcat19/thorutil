package dev.popcat19.thorutil.display_chrome

import dev.popcat19.thorutil.Priv
import dev.popcat19.thorutil.display_chrome.GesturePill.Bar
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturePillTest {
    private class Shell(vararg val reads: String, val code: Int = 0, val nudgeCode: Int = 0) {
        var probes = 0
        var nudges = 0
        fun run(command: String) = when (command) {
            GesturePill.PROBE -> Priv.Result(code, reads[minOf(probes++, reads.lastIndex)])
            GesturePill.NUDGE -> { nudges++; Priv.Result(nudgeCode, "") }
            else -> error("Unexpected command: $command")
        }
        fun pill() = GesturePill(::run) { }
    }

    private val shown = "mode=2\nmViewVisibility=0x0"
    private val gone = "mode=2\nmViewVisibility=0x8"

    @Test fun hidesOnlyAVisibleBarAndWaitsForTheWindow() {
        val shell = Shell(shown, shown, gone)
        var reports = 0
        assertEquals(Bar.HIDDEN, shell.pill().hide { reports++ })
        assertEquals(1, shell.nudges)
        val hidden = Shell(gone)
        assertEquals(Bar.HIDDEN, hidden.pill().hide { reports++ })
        assertEquals(1, reports)
        assertEquals(0, hidden.nudges)
    }

    @Test fun ignoredOrRejectedNudgeReportsTheBarAsShown() {
        val ignored = Shell(shown)
        assertEquals(Bar.SHOWN, ignored.pill().hide())
        assertEquals(1, ignored.nudges)
        assertEquals(Bar.SHOWN, Shell(shown, nudgeCode = 1).pill().hide())
    }

    @Test fun otherNavigationModesAndUnreadableStatesAreNeverWritten() {
        for (mode in 0..1) {
            val shell = Shell("mode=$mode\nmViewVisibility=0x0")
            assertEquals(Bar.UNSUPPORTED, shell.pill().hide())
            assertEquals(0, shell.nudges)
        }
        val unreadable = listOf(Shell("mode=2"), Shell("mode=null\nmViewVisibility=0x0"), Shell(""),
            Shell("$shown\nmViewVisibility=0x8"), Shell(shown, code = -1))
        for (shell in unreadable) {
            assertNull(shell.pill().hide())
            assertEquals(0, shell.nudges)
        }
    }

    @Test fun nudgeAlwaysPutsTheOriginalSettingBack() {
        assertEquals("null" to listOf("put 0", "delete"), nudge("null"))
        assertEquals("0" to listOf("delete", "put 0"), nudge("0"))
        assertEquals("1" to listOf("delete", "put 1"), nudge("1"))
        assertEquals("odd" to emptyList<String>(), nudge("odd"))
    }

    private fun nudge(initial: String): Pair<String, List<String>> {
        val dir = Files.createTempDirectory("pill").toFile()
        try {
            val value = File(dir, "value").apply { writeText(initial) }
            val log = File(dir, "log").apply { writeText("") }
            val settings = "settings() { case \"\$1\" in get) cat '$value';; " +
                "put) printf %s \"\$4\" > '$value'; echo \"put \$4\" >> '$log';; " +
                "delete) printf null > '$value'; echo delete >> '$log';; esac; }\nsleep() { :; }\n"
            val process = ProcessBuilder("sh", "-c", settings + GesturePill.NUDGE).start()
            assertTrue(process.waitFor(10, TimeUnit.SECONDS))
            assertEquals(if (initial == "odd") 1 else 0, process.exitValue())
            return value.readText() to log.readLines()
        } finally {
            dir.deleteRecursively()
        }
    }
}
