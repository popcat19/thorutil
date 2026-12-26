package dev.popcat19.thorutil.features

import dev.popcat19.thorutil.pmd.*
import org.junit.Assert.*
import org.junit.Test

// Purpose: Exercise feature discovery and sparse pane navigation with a fake host.
class FeatureTest {
    @Test fun rejectsConflictsBeforeBinding() {
        var calls = 0
        val a = Feature<Unit, Int>("a") { ++calls }
        val b = Feature<Unit, Int>("b", setOf("missing")) { ++calls }
        assertThrows(IllegalArgumentException::class.java) { FeatureCatalog(listOf(a, a)) }
        val catalog = FeatureCatalog(listOf(a, b))
        assertThrows(IllegalArgumentException::class.java) { catalog.bind(Unit, emptySet()) }
        assertEquals(0, calls)
        assertEquals(listOf(1, 2), catalog.bind(Unit, setOf("missing")))
    }

    private fun feature(card: SettingsCardId) = SettingsFeature(
        card, summary = { PmdCardSummary(card.title, peek = "Preview") }, content = {},
    )

    @Test fun builtInsAndOptionalSourcesAreReachable() {
        assertEquals(24, builtInSettings.size)
        val standard = SettingsRegistry(builtInSettings).layout
        assertEquals(24, standard.cards.size)
        assertEquals("2.3", standard.section(SettingsPane.DISPLAY).prefix(SettingsCardId.SATURATION))
        assertEquals("6.2", standard.section(SettingsPane.APPS).prefix(SettingsCardId.RECENTS))
        for (card in settingsRegistry.cards) assertEquals(card, settingsRegistry[card].card)
        if (externalFeatures.any { it.id == "example.counter" }) {
            val visible = settingsRegistry.layout
            val counter = visible.cards.single { it.name == "example.counter" }
            assertEquals(counter, visible.stepPane(SettingsCardId.LAUNCHER, 1))
            assertEquals(SettingsCardId.PRIVILEGE, visible.stepPane(counter, 1))
        }
    }

    @Test fun numberingAndControllerOrderFollowCardsRatherThanSourceCoordinates() {
        val other = SettingsCardId.LAUNCHER
        val pane = SettingsPane("local", 18, "Local", SettingsPaneWidth.NARROW)
        val first = SettingsCardId("first", pane, 6, "First")
        val last = first.copy(name = "last", row = 42, title = "Last")
        val middle = first.copy(name = "middle", row = 10, title = "Middle")
        val sparse = SettingsRegistry(listOf(last, first).map(::feature)).layout
        val all = SettingsRegistry(listOf(last, other, middle, first).map(::feature)).layout
        assertEquals("1.2", sparse.section(pane).prefix(last))
        assertEquals("2.3", all.section(pane).prefix(last))
        assertEquals("1.1", all.section(other.pane).prefix(other))
        assertEquals(first, sparse.browse(last, false, SettingsNavDir.UP))
        assertEquals(first, sparse.browse(first, false, SettingsNavDir.DOWN))
        assertEquals(last, sparse.browse(first, true, SettingsNavDir.DOWN))
        assertEquals(middle, all.browse(first, true, SettingsNavDir.DOWN))
        assertEquals(first, all.browse(other, false, SettingsNavDir.RIGHT))
        assertThrows(IllegalArgumentException::class.java) { sparse.section(pane).prefix(middle) }
    }

    @Test fun supportsAdditionalPanesAndRejectsConflictingCards() {
        val pane = SettingsPane("local", 18, "Local", SettingsPaneWidth.MEDIUM)
        val a = SettingsCardId("local.a", pane, 9, "A")
        val b = SettingsCardId("local.b", pane, 4, "B")
        val first = SettingsCardId.PIN
        val registry = SettingsRegistry(listOf(feature(a), feature(first), feature(b)))
        assertEquals(listOf(first, b, a), registry.cards)
        assertEquals(listOf(first.pane, pane), registry.layout.sections.map { it.pane })
        assertEquals(b, registry.layout.stepPane(first, 1))
        assertEquals(first, registry.layout.first)
        assertThrows(IllegalArgumentException::class.java) { SettingsRegistry(emptyList()) }
        for (bad in listOf(first.copy(row = 7), first.copy(name = "alt"),
            first.copy(name = "alt", pane = first.pane.copy(title = "different")))) {
            assertThrows(IllegalArgumentException::class.java) { SettingsRegistry(listOf(feature(first), feature(bad))) }
        }
    }
}
