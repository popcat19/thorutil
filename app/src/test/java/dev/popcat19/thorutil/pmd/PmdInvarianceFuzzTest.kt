package dev.popcat19.thorutil.pmd

import dev.popcat19.thorutil.audio.AppVolumeCodec
import dev.popcat19.thorutil.audio.AppVolumeEntry
import dev.popcat19.thorutil.launcher.BentoCard
import dev.popcat19.thorutil.launcher.LauncherNav
import dev.popcat19.thorutil.launcher.NavDir
import dev.popcat19.thorutil.features.settingsRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

// Exhaustive state-matrix and seeded fuzz invariance sweeps enforcing PMD tactile feedback
// ("unfocus when held"), contrast, disabled immunity, and navigation/codec invariants.
class PmdInvarianceFuzzTest {
    private val samplePalettes: List<PmdPalette> = listOf(0, 20, 60, 140, 195, 260, 290, 345)
        .flatMap { hue -> listOf(PmdColor.generate(hue, dark = true), PmdColor.generate(hue, dark = false)) }

    private val bools = listOf(false, true)

    @Test
    fun buttonChipMenuAndDropdownTriggerInvariantsHoldAcrossFullStateMatrix() {
        for (p in samplePalettes) {
            for (style in PmdButtonStyle.entries) {
                for (selected in bools) {
                    val disabledRef = resolvePmdButtonArgb(p, style, enabled = false, selected = selected, hovered = false, focused = false, pressed = false, open = false)
                    assertNotEquals("disabled fg must contrast bg", disabledRef.fg, disabledRef.bg)

                    for (hovered in bools) {
                        for (focused in bools) {
                            for (pressed in bools) {
                                for (open in bools) {
                                    // Disabled controls ignore hover, focus, press, and open states.
                                    val dis = resolvePmdButtonArgb(p, style, enabled = false, selected = selected, hovered = hovered, focused = focused, pressed = pressed, open = open)
                                    assertEquals("disabled must be invariant to pointer/focus/open", disabledRef, dis)

                                    val state = resolvePmdButtonArgb(p, style, enabled = true, selected = selected, hovered = hovered, focused = focused, pressed = pressed, open = open)
                                    assertNotEquals("enabled fg must contrast bg", state.fg, state.bg)

                                    // Held press ALWAYS clears inset outline ("unfocus when held"), even on open dropdown triggers.
                                    if (pressed) {
                                        assertNull("pressed must be borderless (style=$style sel=$selected open=$open)", state.border)
                                    }

                                    // Bright active fills (CTA or non-danger selected) stay strictly borderless in every state.
                                    val isBright = style == PmdButtonStyle.CTA || (style != PmdButtonStyle.DANGER && selected)
                                    if (isBright) {
                                        assertNull("bright fill must stay borderless", state.border)
                                    }

                                    // Danger rest carries mandatory 100x (base07) border; held press steps down to base06/base00.
                                    if (style == PmdButtonStyle.DANGER && !selected && !hovered && !focused && !pressed && !open) {
                                        assertEquals(p.base07Argb, state.border)
                                        assertEquals(p.base01Argb, state.bg)
                                        assertEquals(p.base06Argb, state.fg)
                                    }
                                    if (style == PmdButtonStyle.DANGER && pressed) {
                                        assertEquals(p.base06Argb, state.bg)
                                        assertEquals(p.base00Argb, state.fg)
                                    }

                                    // Tactile press delta: pressing from any hovered, focused, or open state MUST visibly change state.
                                    if (!pressed && (hovered || focused || open)) {
                                        val held = resolvePmdButtonArgb(p, style, enabled = true, selected = selected, hovered = hovered, focused = focused, pressed = true, open = open)
                                        assertNotEquals(
                                            "press must visibly change state from hover=$hovered focus=$focused open=$open (style=$style sel=$selected)",
                                            state,
                                            held,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun toggleSliderAndInputInvariantsHoldAcrossFullStateMatrix() {
        for (p in samplePalettes) {
            // Pill toggle / checkbox
            for (checked in bools) {
                val disRef = resolvePmdToggleArgb(p, checked, enabled = false, hovered = false, focused = false, pressed = false)
                for (hovered in bools) {
                    for (focused in bools) {
                        for (pressed in bools) {
                            assertEquals(disRef, resolvePmdToggleArgb(p, checked, enabled = false, hovered = hovered, focused = focused, pressed = pressed))
                            val st = resolvePmdToggleArgb(p, checked, enabled = true, hovered = hovered, focused = focused, pressed = pressed)
                            if (pressed || checked) {
                                assertNull("pressed or checked toggle must be borderless", st.ring)
                            }
                            if (!pressed && (hovered || focused)) {
                                val held = resolvePmdToggleArgb(p, checked, enabled = true, hovered = hovered, focused = focused, pressed = true)
                                assertNotEquals("pressing toggle must produce visible delta", st, held)
                            }
                        }
                    }
                }
            }

            // Editable slider
            for (hovered in bools) {
                for (focused in bools) {
                    for (adjusting in bools) {
                        for (dragging in bools) {
                            val dis = resolvePmdSliderArgb(p, enabled = false, hovered = hovered, focused = focused, adjusting = adjusting, dragging = dragging)
                            assertEquals(PmdSliderArgb(p.base03Argb, null), dis)

                            val st = resolvePmdSliderArgb(p, enabled = true, hovered = hovered, focused = focused, adjusting = adjusting, dragging = dragging)
                            if (dragging) {
                                assertEquals(p.base06Argb, st.active)
                                assertNull("dragging slider clears row focus ring", st.rowRing)
                            } else if (focused) {
                                assertNotNull("focused slider shows row focus ring", st.rowRing)
                                assertEquals(p.base07Argb, st.active)
                            }
                        }
                    }
                }
            }

            // Text / numeric input shell
            for (isError in bools) {
                for (editing in bools) {
                    for (hovered in bools) {
                        for (focused in bools) {
                            for (pressed in bools) {
                                val dis = resolvePmdInputArgb(p, enabled = false, isError = isError, editing = editing, hovered = hovered, focused = focused, pressed = pressed)
                                assertEquals(PmdInputArgb(p.base00Argb, p.base03Argb, p.base03Argb), dis)

                                val st = resolvePmdInputArgb(p, enabled = true, isError = isError, editing = editing, hovered = hovered, focused = focused, pressed = pressed)
                                assertNotEquals(st.fg, st.bg)
                                if (isError || editing) {
                                    assertEquals(p.base07Argb, st.border)
                                } else if (pressed) {
                                    assertNull("held input shell clears border", st.border)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun promptGlyphContrastInvariantsHoldAcrossFullStateMatrix() {
        for (p in samplePalettes) {
            for (face in bools) {
                val passiveRef = resolvePmdPromptGlyphArgb(
                    p = p,
                    face = face,
                    interactable = false,
                    style = PmdButtonStyle.STANDARD,
                    enabled = true,
                    selected = false,
                    hovered = false,
                    focused = false,
                    pressed = false,
                )
                assertNotEquals("passive glyph fg must contrast bg", passiveRef.fg, passiveRef.bg)

                for (style in PmdButtonStyle.entries) {
                    for (enabled in bools) {
                        for (selected in bools) {
                            for (hovered in bools) {
                                for (focused in bools) {
                                    for (pressed in bools) {
                                        // Passive hints ignore interactive states.
                                        val passive = resolvePmdPromptGlyphArgb(p, face, false, style, enabled, selected, hovered, focused, pressed)
                                        assertEquals(passiveRef, passive)

                                        // Interactable glyphs must always contrast both their own fill and the enclosing chip surface.
                                        val glyph = resolvePmdPromptGlyphArgb(p, face, true, style, enabled, selected, hovered, focused, pressed)
                                        val chip = resolvePmdButtonArgb(p, style, enabled, selected, hovered, focused, pressed)
                                        assertNotEquals("glyph fg must contrast glyph bg", glyph.fg, glyph.bg)
                                        if (enabled) {
                                            assertNotEquals(
                                                "glyph badge bg must stay distinct from chip surface (face=$face style=$style sel=$selected hov=$hovered foc=$focused prs=$pressed)",
                                                chip.bg,
                                                glyph.bg,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun fuzzSweepVolumeCodecAndBentoNavHoldInvariants() {
        val rng = Random(0x504D44)

        // Volume codec randomized walk
        var entry = AppVolumeEntry(100, false)
        var prevGain = -1f
        for (pct in 0..100) {
            val g = AppVolumeCodec.percentToGain(pct)
            assertTrue("gain in [0,1]", g in 0f..1f)
            assertTrue("gain monotonic", g >= prevGain)
            prevGain = g
        }
        repeat(500) {
            entry = when (rng.nextInt(4)) {
                0 -> AppVolumeCodec.stepPercent(entry, rng.nextInt(-3, 4))
                1 -> AppVolumeCodec.toggleMute(entry)
                2 -> AppVolumeCodec.setPercent(entry, rng.nextInt(-10, 111))
                else -> AppVolumeCodec.setPercent(entry, AppVolumeCodec.snapPercent(rng.nextFloat() * 100f))
            }
            assertTrue("effective percent bounded", entry.effectivePercent in 0..100)
            assertTrue("remembered percent bounded", entry.percent in 1..100)
            val map = if (entry.isDefault) emptyMap() else mapOf("pkg.fuzz" to entry)
            val decoded = AppVolumeCodec.decode(AppVolumeCodec.encode(map))
            assertEquals("codec round-trip", map, decoded)
        }

        // Bento navigation randomized walk across both Home and Settings
        val allHome = BentoCard.entries.toList()
        for (card in allHome) {
            assertTrue("home card title non-blank", card.title.isNotBlank())
        }
        for (card in settingsRegistry.cards) {
            assertTrue("settings card title non-blank", card.title.isNotBlank())
        }
        repeat(300) {
            val subset = allHome.filter { rng.nextBoolean() }.toSet().ifEmpty { setOf(BentoCard.ALL_APPS) }
            var cur = LauncherNav.initialCard(subset)
            assertTrue(cur in subset)
            repeat(15) {
                cur = if (rng.nextBoolean()) {
                    LauncherNav.stepCard(cur, NavDir.entries[rng.nextInt(NavDir.entries.size)], subset, wrap = rng.nextBoolean())
                } else {
                    LauncherNav.stepPane(cur, if (rng.nextBoolean()) 1 else -1, subset)
                }
                assertTrue("home nav stays in available subset", cur in subset)
            }
        }
        repeat(200) {
            val visible = settingsRegistry.visible(rng.nextBoolean())
            var cur = SettingsNav.initialCard(visible)
            assertTrue(cur in visible)
            repeat(15) {
                cur = if (rng.nextBoolean()) {
                    SettingsNav.stepCard(cur, SettingsNavDir.entries[rng.nextInt(SettingsNavDir.entries.size)], visible, wrap = rng.nextBoolean())
                } else {
                    SettingsNav.stepPane(cur, if (rng.nextBoolean()) 1 else -1, visible)
                }
                assertTrue("settings nav stays in visible subset", cur in visible)
            }
        }
    }
}
