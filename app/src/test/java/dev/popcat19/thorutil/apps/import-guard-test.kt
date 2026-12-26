package dev.popcat19.thorutil.apps

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Purpose: Keep Home, Recents and shared app data from depending on each other's UI.
class ImportGuardTest {
    private val root = File("src/main/java/dev/popcat19/thorutil")

    private fun references(from: String, to: List<String>): List<String> {
        val files = File(root, from).walk().filter { it.extension == "kt" }.toList()
        assertTrue("No sources in $from", files.isNotEmpty())
        val target = Regex("""dev\.popcat19\.thorutil\.(${to.joinToString("|")})\.""")
        return files.flatMap { file ->
            file.readLines().filter { '"' !in it && target.containsMatchIn(it) }.map { "${file.name}: ${it.trim()}" }
        }
    }

    @Test fun homeAndRecentsMeetOnlyThroughSharedDataAndPorts() {
        assertEquals(emptyList<String>(), references("launcher", listOf("recents")))
        assertEquals(emptyList<String>(), references("recents", listOf("launcher")))
        assertEquals(emptyList<String>(), references("apps", listOf("launcher", "recents", "pmd")))
        for (user in listOf("ayn", "audio")) {
            assertEquals(emptyList<String>(), references(user, listOf("launcher", "recents")))
        }
    }

    @Test fun pmdKnowsNothingAboutTheApp() {
        val app = Regex("""^import dev\.popcat19\.thorutil\.(?!pmd\.|R$)""")
        val leaks = File(root, "pmd").walk().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().filter(app::containsMatchIn).map { "${file.name}: $it" }
        }.toList()
        assertEquals(emptyList<String>(), leaks)
    }

    @Test fun settingsCardsLeaveSideEffectsToTheirHandlers() {
        // DSP cards are replaced by per-output profiles, and saturation serializes its own hold-to-compare.
        val exempt = setOf("dsp-card.kt", "saturation-card.kt")
        val effect = Regex("""\b(KeeperService\.sync|Bg\.post|Priv\.sh|(Fan|Perf)?Daemon\.(start|stop|restart|toggle)\w*)\(""")
        val cards = root.walk().filter { it.name.endsWith("Card.kt") || it.name.endsWith("-card.kt") }
        val closed = File("src/features/settings").walk().filter { it.extension == "kt" }
        val leaks = (cards + closed).filter { it.name !in exempt }.flatMap { file ->
            file.readLines().filter(effect::containsMatchIn).map { "${file.name}: ${it.trim()}" }
        }.toList()
        assertEquals(emptyList<String>(), leaks)
    }

    @Test fun homeAndRecentsUseThePmdTypeScale() {
        val raw = Regex("""setTextSize\([^)]*\d+(\.\d+)?f\)""")
        val leaks = listOf("launcher", "recents").flatMap { dir ->
            File(root, dir).walk().filter { it.extension == "kt" }.flatMap { file ->
                file.readLines().filter(raw::containsMatchIn).map { "${file.name}: ${it.trim()}" }
            }
        }
        assertEquals(emptyList<String>(), leaks)
    }
}
