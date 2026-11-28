package dev.popcat19.thorutil.pmd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PmdColorAndNavTest {
    @Test
    fun oklchDarkAndLightFoundationsProduceDistinctOrderedLuminance() {
        val dark = PmdColor.generate(hue = 20, dark = true)
        val light = PmdColor.generate(hue = 20, dark = false)

        // Dark mode rises from base00 (4x) to base07 (100x pure white).
        assertEquals(0xFFFFFFFF.toInt(), dark.base07.value.shr(32).toInt())
        assertTrue(dark.base00.red < dark.base01.red)
        assertTrue(dark.base01.red < dark.base02.red)
        assertTrue(dark.base02.red < dark.base05.red)
        assertTrue(dark.base05.red < dark.base06.red)

        // Light mode descends from base00 (4x) to base07 (100x pure black).
        assertEquals(0xFF000000.toInt(), light.base07.value.shr(32).toInt())
        assertTrue(light.base00.red > light.base01.red)
        assertTrue(light.base01.red > light.base05.red)
        assertTrue(light.base05.red > light.base06.red)
    }

    @Test
    fun argbToOklchHueExtractsChromaticHueAndRejectsGrey() {
        // Pure neutral grey returns null so PMD falls back to manual HueDeg.
        assertNull(PmdColor.argbToOklchHue(0xFF808080.toInt()))

        // Round-trip a chromatic PMD preset hue within 2 degrees.
        for (preset in PmdColor.presets) {
            val argb = PmdColor.oklchToArgb(0.70, 0.14, preset.hue.toDouble())
            val extracted = PmdColor.argbToOklchHue(argb)
            assertNotNull(extracted)
            val diff = minOf(abs(extracted!! - preset.hue), 360 - abs(extracted - preset.hue))
            assertTrue("hue ${preset.hue} extracted $extracted", diff <= 2)
        }
    }

    @Test
    fun settingsNavTraversesCardsWithWrapAndRepeatClamp() {
        val all = SettingsCardId.entries.toSet()
        // Down within System pane
        assertEquals(SettingsCardId.THEME, SettingsNav.stepCard(SettingsCardId.PRIVILEGE, SettingsNavDir.DOWN, all))
        assertEquals(SettingsCardId.CHANGELOG, SettingsNav.stepCard(SettingsCardId.THEME, SettingsNavDir.DOWN, all))
        // Fresh tap wraps bottom -> top and left edge -> rightmost pane
        assertEquals(SettingsCardId.PRIVILEGE, SettingsNav.stepCard(SettingsCardId.CHANGELOG, SettingsNavDir.DOWN, all, wrap = true))
        assertEquals(SettingsCardId.AUTOLAUNCH, SettingsNav.stepCard(SettingsCardId.PRIVILEGE, SettingsNavDir.LEFT, all, wrap = true))
        // Held repeat clamps at edges instead of spinning endlessly
        assertEquals(SettingsCardId.CHANGELOG, SettingsNav.stepCard(SettingsCardId.CHANGELOG, SettingsNavDir.DOWN, all, wrap = false))
        assertEquals(SettingsCardId.PRIVILEGE, SettingsNav.stepCard(SettingsCardId.PRIVILEGE, SettingsNavDir.LEFT, all, wrap = false))
        // Right from System row 1 (THEME) resets to start of Display pane (PIN row 0)
        assertEquals(SettingsCardId.PIN, SettingsNav.stepCard(SettingsCardId.THEME, SettingsNavDir.RIGHT, all))
        // Right from Display row 4 (VOLUME) into Controls resets to start of Controls pane (AYN row 0)
        assertEquals(SettingsCardId.AYN, SettingsNav.stepCard(SettingsCardId.VOLUME, SettingsNavDir.RIGHT, all))
    }

    @Test
    fun settingsNavPaneStepWrapsAcrossAllSixPanes() {
        val all = SettingsCardId.entries.toSet()
        // L1 from System wraps to Tools
        assertEquals(SettingsCardId.AUTOLAUNCH, SettingsNav.stepPane(SettingsCardId.PRIVILEGE, -1, all))
        // R1 from Tools wraps to System
        assertEquals(SettingsCardId.PRIVILEGE, SettingsNav.stepPane(SettingsCardId.AUTOLAUNCH, 1, all))
        // R1 from System row 1 resets to start of Display pane (PIN row 0)
        assertEquals(SettingsCardId.PIN, SettingsNav.stepPane(SettingsCardId.THEME, 1, all))
    }
}
