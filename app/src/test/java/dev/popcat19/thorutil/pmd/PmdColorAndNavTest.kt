package dev.popcat19.thorutil.pmd

import dev.popcat19.thorutil.features.SettingsRegistry
import dev.popcat19.thorutil.features.builtInSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PmdColorAndNavTest {
    private val settingsRegistry = SettingsRegistry(builtInSettings)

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
        val all = settingsRegistry.visible(true)
        // Down within System pane
        assertEquals(SettingsCardId.THEME, all.stepCard(SettingsCardId.PRIVILEGE, SettingsNavDir.DOWN))
        assertEquals(SettingsCardId.CHANGELOG, all.stepCard(SettingsCardId.THEME, SettingsNavDir.DOWN))
        // Fresh tap wraps bottom -> top and left edge -> rightmost pane
        assertEquals(SettingsCardId.PROFILE, all.stepCard(SettingsCardId.CHANGELOG, SettingsNavDir.DOWN))
        assertEquals(SettingsCardId.PRIVILEGE, all.stepCard(SettingsCardId.PROFILE, SettingsNavDir.DOWN, wrap = true))
        assertEquals(SettingsCardId.AUTOLAUNCH, all.stepCard(SettingsCardId.PRIVILEGE, SettingsNavDir.LEFT, wrap = true))
        // Held repeat clamps at edges instead of spinning endlessly
        assertEquals(SettingsCardId.PROFILE, all.stepCard(SettingsCardId.PROFILE, SettingsNavDir.DOWN, wrap = false))
        assertEquals(SettingsCardId.PRIVILEGE, all.stepCard(SettingsCardId.PRIVILEGE, SettingsNavDir.LEFT, wrap = false))
        // Right from System row 1 (THEME) resets to start of Display pane (PIN row 0)
        assertEquals(SettingsCardId.PIN, all.stepCard(SettingsCardId.THEME, SettingsNavDir.RIGHT))
        // Right from Display row 4 (VOLUME) into Controls resets to start of Controls pane (AYN row 0)
        assertEquals(SettingsCardId.AYN, all.stepCard(SettingsCardId.VOLUME, SettingsNavDir.RIGHT))
    }

    @Test
    fun settingsNavPaneStepWrapsAcrossAllSixPanes() {
        val all = settingsRegistry.visible(true)
        // L1 from System wraps to Tools
        assertEquals(SettingsCardId.AUTOLAUNCH, all.stepPane(SettingsCardId.PRIVILEGE, -1))
        // R1 from Tools wraps to System
        assertEquals(SettingsCardId.PRIVILEGE, all.stepPane(SettingsCardId.AUTOLAUNCH, 1))
        // R1 from System row 1 resets to start of Display pane (PIN row 0)
        assertEquals(SettingsCardId.PIN, all.stepPane(SettingsCardId.THEME, 1))
    }

    @Test
    fun settingsNavVisibleCardsGatesWipHomeAndRecentsBehindExperimentalShell() {
        val stable = settingsRegistry.visible(experimental = false)
        assertEquals(
            listOf(SettingsCardId.FEEDBACK, SettingsCardId.EXPERIMENTAL),
            stable.section(SettingsPane.SHELL).cards,
        )
        assertEquals(SettingsCardId.EXPERIMENTAL, stable.stepCard(SettingsCardId.FEEDBACK, SettingsNavDir.DOWN))
        assertEquals(SettingsCardId.FEEDBACK, stable.stepCard(SettingsCardId.EXPERIMENTAL, SettingsNavDir.DOWN))

        val wip = settingsRegistry.visible(experimental = true)
        assertEquals(
            listOf(SettingsCardId.FEEDBACK, SettingsCardId.EXPERIMENTAL, SettingsCardId.RECENTS, SettingsCardId.LAUNCHER),
            wip.section(SettingsPane.SHELL).cards,
        )
    }

    @Test
    fun settingsFrameAppliesItsFloorInsetOnceAtTheViewportBoundaries() {
        val panes = listOf(SettingsPane.DISPLAY, SettingsPane.SYSTEM, SettingsPane.TOOLS)
        fun widths(viewport: Int) = panes.map { SettingsNav.resolvePaneWidth(it, viewport.toFloat()).toInt() }
        assertEquals(listOf(374, 374, 374), widths(390))
        assertEquals(listOf(583, 583, 583), widths(599))
        assertEquals(listOf(360, 360, 296), widths(600))
        assertEquals(widths(600), widths(959))
        assertEquals(listOf(408, 344, 296), widths(960))
        assertEquals(PmdAtomTokens.spacingPair, PmdSettingsMeasures.inset)
        assertEquals(12, PmdSettingsMeasures.columnGap)
    }

    @Test
    fun settingsNavResolvesAsymmetricBentoColumnWidths() {
        // >= 960dp: wide 408, medium 344, narrow 296
        assertEquals(344f, SettingsNav.resolvePaneWidth(SettingsPane.SYSTEM, 1280f), 0.01f)
        assertEquals(408f, SettingsNav.resolvePaneWidth(SettingsPane.DISPLAY, 1280f), 0.01f)
        assertEquals(296f, SettingsNav.resolvePaneWidth(SettingsPane.TOOLS, 1280f), 0.01f)

        // 600..959dp: wide/medium 360, narrow 296
        assertEquals(360f, SettingsNav.resolvePaneWidth(SettingsPane.DISPLAY, 720f), 0.01f)
        assertEquals(360f, SettingsNav.resolvePaneWidth(SettingsPane.SYSTEM, 720f), 0.01f)
        assertEquals(296f, SettingsNav.resolvePaneWidth(SettingsPane.TOOLS, 720f), 0.01f)

        // < 600dp: viewportWidth - 16 clamped >= 280
        assertEquals(384f, SettingsNav.resolvePaneWidth(SettingsPane.DISPLAY, 400f), 0.01f)
        assertEquals(280f, SettingsNav.resolvePaneWidth(SettingsPane.DISPLAY, 280f), 0.01f)
    }

    @Test
    fun lookaheadScrollReservesThirdViewportBothDirectionsAndSnapsEndstops() {
        // Viewport 900, 1/3 lookahead = 300 (leading limit = current + 300, trailing limit = current + 600), maxScroll = 1200.
        assertEquals(0, PmdScroll.lookaheadTarget(0, 5, itemStart = 0, itemSize = 240, viewportSize = 900, currentScroll = 400, maxScroll = 1200))
        assertEquals(1200, PmdScroll.lookaheadTarget(4, 5, itemStart = 1800, itemSize = 240, viewportSize = 900, currentScroll = 400, maxScroll = 1200))

        // Oversized final card anchors cleanly to its top edge instead of clipping header above viewport.
        assertEquals(888, PmdScroll.lookaheadTarget(4, 5, itemStart = 900, itemSize = 1100, viewportSize = 900, currentScroll = 400, maxScroll = 1200, margin = 12))

        // Intermediate item whose bottom (550) already leaves >= 300px below and top (320) >= 300px above stays at currentScroll = 0.
        assertEquals(0, PmdScroll.lookaheadTarget(1, 5, itemStart = 320, itemSize = 230, viewportSize = 900, currentScroll = 0, maxScroll = 1200))

        // Scrolling DOWN: item bottom (780) crosses 600 -> scrolls to 780 - 600 = 180, leaving 300px (1/3) peek below.
        assertEquals(180, PmdScroll.lookaheadTarget(2, 5, itemStart = 580, itemSize = 200, viewportSize = 900, currentScroll = 0, maxScroll = 1200))

        // Scrolling UP: item top (520) crosses current(400) + 300 = 700 -> scrolls to 520 - 300 = 220, leaving 300px (1/3) peek above.
        assertEquals(220, PmdScroll.lookaheadTarget(1, 5, itemStart = 520, itemSize = 200, viewportSize = 900, currentScroll = 400, maxScroll = 1200, margin = 12))

        // Medium item (420px > 1/3 viewport) uses symmetric capped peek (240px) and reaches a fixed point without oscillating.
        val midFirst = PmdScroll.lookaheadTarget(2, 5, itemStart = 500, itemSize = 420, viewportSize = 900, currentScroll = 0, maxScroll = 1200)
        assertEquals(260, midFirst)
        assertEquals(midFirst, PmdScroll.lookaheadTarget(2, 5, itemStart = 500, itemSize = 420, viewportSize = 900, currentScroll = midFirst, maxScroll = 1200))

        // Oversized intermediate card (920px > viewport - 2*margin) aligns top cleanly at margin.
        assertEquals(568, PmdScroll.lookaheadTarget(2, 5, itemStart = 580, itemSize = 920, viewportSize = 900, currentScroll = 0, maxScroll = 1200, margin = 12))
    }

    @Test
    fun resolveStickDirRespectsHatPriorityEnterExitAndDiagonalHysteresis() {
        // Hat (>= 0.5f) takes priority over analog stick even when stick is pegged opposite.
        assertEquals(SettingsNavDir.LEFT, SettingsNav.resolveStickDir(hx = -0.5f, hy = 0f, lx = 1f, ly = 0f, prev = SettingsNavDir.RIGHT))
        assertEquals(SettingsNavDir.DOWN, SettingsNav.resolveStickDir(hx = 0f, hy = 0.5f, lx = 0f, ly = -1f, prev = SettingsNavDir.UP))
        assertEquals(SettingsNavDir.UP, SettingsNav.resolveStickDir(hx = 0.5f, hy = -0.5f, lx = 0f, ly = 0f, prev = null))
        assertNull(SettingsNav.resolveStickDir(hx = 0.49f, hy = -0.49f, lx = 0f, ly = 0f, prev = null))

        // Enter threshold from neutral is 0.55f; sub-threshold stays null.
        assertNull(SettingsNav.resolveStickDir(0f, 0f, lx = 0.54f, ly = 0f, prev = null))
        assertNull(SettingsNav.resolveStickDir(0f, 0f, lx = 0f, ly = -0.54f, prev = null))
        assertEquals(SettingsNavDir.RIGHT, SettingsNav.resolveStickDir(0f, 0f, lx = 0.55f, ly = 0f, prev = null))
        assertEquals(SettingsNavDir.LEFT, SettingsNav.resolveStickDir(0f, 0f, lx = -0.55f, ly = 0f, prev = null))
        assertEquals(SettingsNavDir.UP, SettingsNav.resolveStickDir(0f, 0f, lx = 0f, ly = -0.55f, prev = null))
        assertEquals(SettingsNavDir.DOWN, SettingsNav.resolveStickDir(0f, 0f, lx = 0f, ly = 0.55f, prev = null))

        // Exit hysteresis holds previous direction down to 0.30f and releases below 0.30f.
        assertEquals(SettingsNavDir.RIGHT, SettingsNav.resolveStickDir(0f, 0f, lx = 0.30f, ly = 0f, prev = SettingsNavDir.RIGHT))
        assertNull(SettingsNav.resolveStickDir(0f, 0f, lx = 0.29f, ly = 0f, prev = SettingsNavDir.RIGHT))
        assertEquals(SettingsNavDir.UP, SettingsNav.resolveStickDir(0f, 0f, lx = 0f, ly = -0.30f, prev = SettingsNavDir.UP))
        assertNull(SettingsNav.resolveStickDir(0f, 0f, lx = 0f, ly = -0.29f, prev = SettingsNavDir.UP))
        assertNull(SettingsNav.resolveStickDir(0f, 0f, lx = -0.45f, ly = 0f, prev = SettingsNavDir.RIGHT))
        assertEquals(SettingsNavDir.LEFT, SettingsNav.resolveStickDir(0f, 0f, lx = -0.55f, ly = 0f, prev = SettingsNavDir.RIGHT))

        // Diagonal 0.7x axis-dominance preservation: slight drift across 45deg keeps held axis.
        assertEquals(SettingsNavDir.UP, SettingsNav.resolveStickDir(0f, 0f, lx = 0.65f, ly = -0.50f, prev = SettingsNavDir.UP))
        assertEquals(SettingsNavDir.DOWN, SettingsNav.resolveStickDir(0f, 0f, lx = -0.65f, ly = 0.50f, prev = SettingsNavDir.DOWN))
        assertEquals(SettingsNavDir.RIGHT, SettingsNav.resolveStickDir(0f, 0f, lx = 0.50f, ly = 0.65f, prev = SettingsNavDir.RIGHT))
        assertEquals(SettingsNavDir.LEFT, SettingsNav.resolveStickDir(0f, 0f, lx = -0.50f, ly = -0.65f, prev = SettingsNavDir.LEFT))

        // Clear dominance on the perpendicular axis (held < perp * 0.7 and perp >= 0.55) switches cleanly.
        assertEquals(SettingsNavDir.RIGHT, SettingsNav.resolveStickDir(0f, 0f, lx = 0.70f, ly = -0.40f, prev = SettingsNavDir.UP))
        assertEquals(SettingsNavDir.DOWN, SettingsNav.resolveStickDir(0f, 0f, lx = 0.40f, ly = 0.70f, prev = SettingsNavDir.RIGHT))
    }

    @Test
    fun pmdButtonAndPromptTokensFollowCanonicalStates() {
        val p = PmdColor.generate(hue = 20, dark = true)

        // Standard button: rest base02/base05, hover +border base05, pressed borderless base02.
        val stdRest = resolvePmdButtonArgb(p, PmdButtonStyle.STANDARD, enabled = true, selected = false, hovered = false, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base02Argb, p.base05Argb, null, 500), stdRest)
        val stdHover = resolvePmdButtonArgb(p, PmdButtonStyle.STANDARD, enabled = true, selected = false, hovered = true, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base02Argb, p.base05Argb, p.base05Argb, 500), stdHover)
        val stdDisabled = resolvePmdButtonArgb(p, PmdButtonStyle.STANDARD, enabled = false, selected = false, hovered = false, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base00Argb, p.base03Argb, p.base03Argb, 500), stdDisabled)

        // CTA button: borderless base06/base00, hover base05/base00.
        val ctaRest = resolvePmdButtonArgb(p, PmdButtonStyle.CTA, enabled = true, selected = false, hovered = false, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base06Argb, p.base00Argb, null, 500), ctaRest)
        val ctaHover = resolvePmdButtonArgb(p, PmdButtonStyle.CTA, enabled = true, selected = false, hovered = true, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base05Argb, p.base00Argb, null, 500), ctaHover)

        // Danger button: rest base01/base06 + base07 border; hover/selected invert to borderless base07/base00; pressed base06/base00.
        val dngRest = resolvePmdButtonArgb(p, PmdButtonStyle.DANGER, enabled = true, selected = false, hovered = false, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base01Argb, p.base06Argb, p.base07Argb, 500), dngRest)
        val dngSelected = resolvePmdButtonArgb(p, PmdButtonStyle.DANGER, enabled = true, selected = true, hovered = false, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base07Argb, p.base00Argb, null, 600), dngSelected)
        val dngHover = resolvePmdButtonArgb(p, PmdButtonStyle.DANGER, enabled = true, selected = false, hovered = true, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base07Argb, p.base00Argb, null, 600), dngHover)
        val dngFocused = resolvePmdButtonArgb(p, PmdButtonStyle.DANGER, enabled = true, selected = false, hovered = false, focused = true, pressed = false)
        assertEquals(PmdButtonArgb(p.base07Argb, p.base00Argb, null, 600), dngFocused)
        val dngPressed = resolvePmdButtonArgb(p, PmdButtonStyle.DANGER, enabled = true, selected = false, hovered = true, focused = true, pressed = true)
        assertEquals(PmdButtonArgb(p.base06Argb, p.base00Argb, null, 500), dngPressed)

        // Prompt glyph contrast: passive hints use muted base04/base02; CTA inverts to base00/base06; danger rest uses base07/base00.
        val passiveFace = resolvePmdPromptGlyphArgb(p, face = true, interactable = false, style = PmdButtonStyle.STANDARD, enabled = true, selected = false, hovered = false, focused = false, pressed = false)
        assertEquals(PmdGlyphArgb(p.base04Argb, p.base00Argb), passiveFace)
        val ctaFace = resolvePmdPromptGlyphArgb(p, face = true, interactable = true, style = PmdButtonStyle.CTA, enabled = true, selected = false, hovered = false, focused = false, pressed = false)
        assertEquals(PmdGlyphArgb(p.base00Argb, p.base06Argb), ctaFace)
        val dangerRestFace = resolvePmdPromptGlyphArgb(p, face = true, interactable = true, style = PmdButtonStyle.DANGER, enabled = true, selected = false, hovered = false, focused = false, pressed = false)
        assertEquals(PmdGlyphArgb(p.base07Argb, p.base00Argb), dangerRestFace)
        val dangerConfirmFace = resolvePmdPromptGlyphArgb(p, face = true, interactable = true, style = PmdButtonStyle.DANGER, enabled = true, selected = true, hovered = false, focused = false, pressed = false)
        assertEquals(PmdGlyphArgb(p.base00Argb, p.base07Argb), dangerConfirmFace)
    }

    @Test
    fun pmdDisplayScaleCapsHighDpiDefaultsAndPreservesLowerOverrides() {
        // Thor top (1920x1080, aspect 1.78) at stock 369dpi caps to 280dpi; user override 280 or 240 stays unchanged.
        assertEquals(280, PmdDisplayScale.targetDensityDpi(1920, 1080, 369))
        assertEquals(280, PmdDisplayScale.targetDensityDpi(1920, 1080, 280))
        assertEquals(240, PmdDisplayScale.targetDensityDpi(1920, 1080, 240))

        // Thor bottom (1240x1080, aspect 1.15) at stock 369dpi caps to 220dpi; user override 220 or 200 stays unchanged.
        assertEquals(220, PmdDisplayScale.targetDensityDpi(1240, 1080, 369))
        assertEquals(220, PmdDisplayScale.targetDensityDpi(1240, 1080, 220))
        assertEquals(200, PmdDisplayScale.targetDensityDpi(1240, 1080, 200))

        // Portrait orientation of the same physical panel keeps its aspect ratio (1080x1920 -> wide cap 280).
        assertEquals(280, PmdDisplayScale.targetDensityDpi(1080, 1920, 369))

        // Compose Density scales down proportionally at 369dpi and returns exact base when already <= cap.
        val base369 = androidx.compose.ui.unit.Density(369f / 160f, fontScale = 1.1f)
        val scaledTop = PmdDisplayScale.resolveComposeDensity(1920, 1080, 369, base369)
        assertEquals(280f / 160f, scaledTop.density, 0.001f)
        assertEquals(1.1f, scaledTop.fontScale, 0.001f)

        val base280 = androidx.compose.ui.unit.Density(280f / 160f, fontScale = 1f)
        val unscaledTop = PmdDisplayScale.resolveComposeDensity(1920, 1080, 280, base280)
        assertEquals(base280.density, unscaledTop.density, 0.0001f)
    }
}
