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
}
