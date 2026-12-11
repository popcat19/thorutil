package dev.popcat19.thorutil.display_chrome

import dev.popcat19.thorutil.Priv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturePillTest {
    @Test
    fun createsOverlayOnFirstEnableAndReusesItAfterDisable() {
        val shell = OverlayShell()
        val pill = GesturePill(shell::run)
        assertEquals(GesturePill.State.ABSENT, pill.state())
        assertTrue(pill.setHidden(false))
        assertTrue(pill.setHidden(true))
        assertEquals(GesturePill.State.ENABLED, pill.state())
        assertTrue(pill.setHidden(false))
        assertEquals(GesturePill.State.DISABLED, pill.state())
        assertTrue(pill.setHidden(true))
        assertEquals(listOf("fabricate", "enable", "disable", "enable"), shell.writes)
    }

    @Test
    fun existingProbeIsRecognizedAndCanBeDisabled() {
        val shell = OverlayShell(marker = "[x]")
        val pill = GesturePill(shell::run)
        assertEquals(GesturePill.State.ENABLED, pill.state())
        assertTrue(pill.setHidden(true))
        assertTrue(pill.setHidden(false))
        assertEquals(listOf("disable"), shell.writes)
    }

    @Test
    fun failedResourceVerificationRollsBackTheEnable() {
        val shell = OverlayShell(marker = "[ ]", radii = listOf("2.0dip"))
        val delays = mutableListOf<Long>()
        val pill = GesturePill(shell::run) { delays += it }
        assertFalse(pill.setHidden(true))
        assertEquals(listOf(150L, 150L, 150L), delays)
        assertEquals(listOf("enable", "disable"), shell.writes)
        assertEquals(GesturePill.State.DISABLED, pill.state())
    }

    @Test
    fun unavailableUserOrOverlayDoesNotWrite() {
        val shells = listOf(OverlayShell(user = "10; invalid"), OverlayShell(marker = "---"), OverlayShell(user = "-2"))
        for (shell in shells) {
            val pill = GesturePill(shell::run)
            assertNull(pill.state())
            assertFalse(pill.setHidden(true))
            assertTrue(shell.writes.isEmpty())
        }
    }

    @Test
    fun waitsForTheOverlayResourceWithoutReapplyingIt() {
        val shell = OverlayShell(radii = listOf("2.0dip", "0.0dip"))
        val delays = mutableListOf<Long>()
        val pill = GesturePill(shell::run) { delays += it }
        assertTrue(pill.setHidden(true))
        assertEquals(listOf(150L), delays)
        assertEquals(listOf("fabricate", "enable"), shell.writes)
    }

    @Test
    fun restoreVerifiesTheResourceReturnsAfterDisable() {
        val shell = OverlayShell(marker = "[x]", radii = listOf("0.0dip", "2.0dip"))
        val delays = mutableListOf<Long>()
        val pill = GesturePill(shell::run) { delays += it }
        assertTrue(pill.setHidden(false))
        assertEquals(listOf(150L), delays)
        assertEquals(listOf("disable"), shell.writes)
    }

    @Test
    fun disabledOverlayWithZeroRadiusDoesNotReportRestore() {
        val shell = OverlayShell(marker = "[x]", radii = listOf("0.0dip"))
        val pill = GesturePill(shell::run) { }
        assertFalse(pill.setHidden(false))
        assertEquals(GesturePill.State.DISABLED, pill.state())
        assertEquals(listOf("disable"), shell.writes)
    }

    private class OverlayShell(
        private var marker: String? = null,
        private val radii: List<String> = emptyList(),
        private val user: String = "10",
    ) {
        val writes = mutableListOf<String>()
        private var radiusReads = 0

        fun run(command: String): Priv.Result {
            val output = when (command) {
                "am get-current-user" -> user
                "cmd overlay list --user 10 com.android.systemui" ->
                    "com.android.systemui\n[x] com.android.systemui.overlay.common\n" +
                        (marker?.let { "$it com.android.shell:ThorUtilPillProbe\n" } ?: "")
                "cmd overlay fabricate --user 10 --target com.android.systemui --name ThorUtilPillProbe " +
                    "com.android.systemui:dimen/navigation_handle_radius 0x05 0x01" -> write("fabricate", "[ ]")
                "cmd overlay enable --user 10 com.android.shell:ThorUtilPillProbe" -> write("enable", "[x]")
                "cmd overlay disable --user 10 com.android.shell:ThorUtilPillProbe" -> write("disable", "[ ]")
                "cmd overlay lookup --user 10 com.android.systemui com.android.systemui:dimen/navigation_handle_radius" ->
                    radii.getOrElse(radiusReads++) { radii.lastOrNull() ?: if (marker == "[x]") "0.0dip" else "2.0dip" }
                else -> error("Unexpected command: $command")
            }
            return Priv.Result(0, output)
        }

        private fun write(action: String, nextMarker: String): String {
            writes += action
            marker = nextMarker
            return ""
        }
    }
}
