package dev.popcat19.thorutil.pmd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun settingsNavVisibleCardsGatesWipHomeAndRecentsBehindExperimentalShell() {
        val stable = SettingsNav.visibleCards(experimentalShell = false)
        assertEquals(
            listOf(SettingsCardId.FEEDBACK, SettingsCardId.EXPERIMENTAL),
            SettingsNav.cardsInPane(SettingsPane.SHELL, stable),
        )
        assertEquals(SettingsCardId.EXPERIMENTAL, SettingsNav.stepCard(SettingsCardId.FEEDBACK, SettingsNavDir.DOWN, stable))
        assertEquals(SettingsCardId.FEEDBACK, SettingsNav.stepCard(SettingsCardId.EXPERIMENTAL, SettingsNavDir.DOWN, stable))

        val wip = SettingsNav.visibleCards(experimentalShell = true)
        assertEquals(
            listOf(SettingsCardId.FEEDBACK, SettingsCardId.EXPERIMENTAL, SettingsCardId.RECENTS, SettingsCardId.LAUNCHER),
            SettingsNav.cardsInPane(SettingsPane.SHELL, wip),
        )
    }

    @Test
    fun settingsNavUsesCompactDockAtTaggedBreakpoint() {
        assertTrue(SettingsNav.isCompactDock(600f))
        assertTrue(SettingsNav.isCompactDock(768f))
        assertFalse(SettingsNav.isCompactDock(768.1f))
        assertTrue(SettingsNav.isCompactDock(900f, splitDetail = true))
    }

    @Test
    fun settingsNavUsesDetailPaneOnlyForAnOpenCardInTouchLandscape() {
        val inside = SettingsNavLevel.INSIDE
        assertTrue(SettingsNav.usesDetailPane(600f, 500f, true, inside))
        assertFalse(SettingsNav.usesDetailPane(599f, 500f, true, inside))
        assertFalse(SettingsNav.usesDetailPane(600f, 501f, true, inside))
        assertFalse(SettingsNav.usesDetailPane(600f, 500f, false, inside))
        assertFalse(SettingsNav.usesDetailPane(600f, 500f, true, SettingsNavLevel.CARDS))
    }

    @Test
    fun settingsNavKeepsActiveEditorInItsOriginalPaneUntilDone() {
        assertFalse(SettingsNav.detailPlacement(requested = true, previous = false, subBackActive = true))
        assertTrue(SettingsNav.detailPlacement(requested = false, previous = true, subBackActive = true))
        assertTrue(SettingsNav.detailPlacement(requested = true, previous = false, subBackActive = false))
        assertFalse(SettingsNav.detailPlacement(requested = false, previous = true, subBackActive = false))
    }

    @Test
    fun settingsNavPageCountTracksScrollAndClampedEndstop() {
        val starts = listOf(0, 240, 480, 720)
        assertEquals(0, SettingsNav.visiblePage(starts, scroll = 0, maxScroll = 650))
        assertEquals(1, SettingsNav.visiblePage(starts, scroll = 160, maxScroll = 650))
        assertEquals(2, SettingsNav.visiblePage(starts, scroll = 500, maxScroll = 650))
        assertEquals(3, SettingsNav.visiblePage(starts, scroll = 650, maxScroll = 650))
    }

    @Test
    fun settingsNavSplitFlingKeepsTheCurrentOrAdjacentPage() {
        val starts = listOf(0, 240, 480, 720)
        assertEquals(1, SettingsNav.splitFlingPage(starts, origin = 1, scroll = 270, velocity = 0f))
        assertEquals(2, SettingsNav.splitFlingPage(starts, origin = 1, scroll = 270, velocity = 1500f))
        assertEquals(2, SettingsNav.splitFlingPage(starts, origin = 1, scroll = 700, velocity = 9000f))
        assertEquals(0, SettingsNav.splitFlingPage(starts, origin = 0, scroll = 0, velocity = -9000f))
        assertEquals(3, SettingsNav.splitFlingPage(starts, origin = 3, scroll = 720, velocity = 9000f))
    }

    @Test
    fun settingsNavBrowsePanePreservesSelectionOnlyWithinThatPane() {
        val cards = setOf(SettingsCardId.THEME, SettingsCardId.ROTATION, SettingsCardId.VOLUME)
        assertEquals(SettingsCardId.THEME, SettingsNav.cardOnBrowsePane(SettingsCardId.THEME, SettingsPane.SYSTEM, cards))
        assertEquals(SettingsCardId.ROTATION, SettingsNav.cardOnBrowsePane(SettingsCardId.THEME, SettingsPane.DISPLAY, cards))
        assertEquals(SettingsCardId.VOLUME, SettingsNav.cardOnBrowsePane(SettingsCardId.VOLUME, SettingsPane.DISPLAY, cards))
    }

    @Test
    fun settingsNavShortViewportUsesOneDockRow() {
        assertFalse(SettingsNav.wrapDockActions(120f))
        assertFalse(SettingsNav.wrapDockActions(239f))
        assertTrue(SettingsNav.wrapDockActions(240f))
    }

    @Test
    fun settingsNavReservesWorkspaceAndScrollsChromeWhenTheFixedLayoutWillNotFit() {
        val wideTarget = pmdControlTargetSize(900f, coarsePointer = true)
        val narrowTarget = pmdControlTargetSize(244f, coarsePointer = true)
        assertEquals(96f, SettingsNav.scrollableWorkspaceHeight(120f, wideTarget))
        assertEquals(96f, SettingsNav.scrollableWorkspaceHeight(120f, narrowTarget))
        assertEquals(96f, SettingsNav.scrollableWorkspaceHeight(231f, wideTarget))
        assertEquals(null, SettingsNav.scrollableWorkspaceHeight(232f, wideTarget))
        assertEquals(null, SettingsNav.scrollableWorkspaceHeight(208f, narrowTarget))
    }

    @Test
    fun settingsNavDockPreservesOneEnabledCardCtaWithoutReplacingEnterOrDone() {
        val actions = listOf(
            PmdQuickAction(PromptGlyph.X, "Disabled", enabled = false, style = PmdButtonStyle.CTA) {},
            PmdQuickAction(PromptGlyph.Y, "Apply tuning", style = PmdButtonStyle.CTA) {},
            PmdQuickAction(PromptGlyph.START, "Another", style = PmdButtonStyle.CTA) {},
        )
        assertEquals(1, SettingsNav.dockCardCtaIndex(SettingsDockAction.CLOSE, actions))
        assertEquals(null, SettingsNav.dockCardCtaIndex(SettingsDockAction.CLOSE, actions.take(1)))
        assertEquals(null, SettingsNav.dockCardCtaIndex(SettingsDockAction.ENTER, actions))
        assertEquals(null, SettingsNav.dockCardCtaIndex(SettingsDockAction.DONE, actions))
    }

    @Test
    fun pmdControlTargetSizeUsesViewportNotDockLayout() {
        assertEquals(24, pmdControlTargetSize(900f, coarsePointer = false))
        assertEquals(32, pmdControlTargetSize(768f, coarsePointer = true))
        assertTrue(SettingsNav.isCompactDock(900f, splitDetail = true))
        assertEquals(44, pmdControlTargetSize(900f, coarsePointer = true))
    }

    @Test
    fun settingsNavDockPrimaryTracksBackScope() {
        assertEquals(SettingsDockAction.ENTER, SettingsNav.primaryDockAction(SettingsNavLevel.CARDS, false))
        assertEquals(SettingsDockAction.CLOSE, SettingsNav.primaryDockAction(SettingsNavLevel.INSIDE, false))
        assertEquals(SettingsDockAction.DONE, SettingsNav.primaryDockAction(SettingsNavLevel.INSIDE, true))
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
        assertEquals(PmdButtonArgb(p.base02Argb, p.base05Argb, null), stdRest)
        val stdHover = resolvePmdButtonArgb(p, PmdButtonStyle.STANDARD, enabled = true, selected = false, hovered = true, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base02Argb, p.base05Argb, p.base05Argb), stdHover)
        val stdDisabled = resolvePmdButtonArgb(p, PmdButtonStyle.STANDARD, enabled = false, selected = false, hovered = false, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base00Argb, p.base03Argb, p.base03Argb), stdDisabled)

        // CTA button: borderless base06/base00, hover base05/base00.
        val ctaRest = resolvePmdButtonArgb(p, PmdButtonStyle.CTA, enabled = true, selected = false, hovered = false, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base06Argb, p.base00Argb, null), ctaRest)
        val ctaHover = resolvePmdButtonArgb(p, PmdButtonStyle.CTA, enabled = true, selected = false, hovered = true, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base05Argb, p.base00Argb, null), ctaHover)

        // Danger button: rest base01/base06 + base07 border; hover/selected invert to borderless base07/base00; pressed base06/base00.
        val dngRest = resolvePmdButtonArgb(p, PmdButtonStyle.DANGER, enabled = true, selected = false, hovered = false, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base01Argb, p.base06Argb, p.base07Argb), dngRest)
        val dngSelected = resolvePmdButtonArgb(p, PmdButtonStyle.DANGER, enabled = true, selected = true, hovered = false, focused = false, pressed = false)
        assertEquals(PmdButtonArgb(p.base07Argb, p.base00Argb, null), dngSelected)
        val dngPressed = resolvePmdButtonArgb(p, PmdButtonStyle.DANGER, enabled = true, selected = false, hovered = false, focused = false, pressed = true)
        assertEquals(PmdButtonArgb(p.base06Argb, p.base00Argb, null), dngPressed)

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
