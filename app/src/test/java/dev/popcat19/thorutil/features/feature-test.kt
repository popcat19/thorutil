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
        assertEquals(26, builtInSettings.size)
        val standard = SettingsRegistry(builtInSettings).visible(false)
        assertEquals(24, standard.cards.size)
        assertEquals("2.9", standard.section(SettingsPane.DISPLAY).prefix(SettingsCardId.SATURATION))
        val tools = standard.section(SettingsPane.TOOLS)
        val toolCards = listOf(SettingsCardId.AUTOLAUNCH, SettingsCardId.EXPORT, SettingsCardId.DIAG)
        assertEquals(toolCards, tools.cards)
        assertEquals(listOf("6.1", "6.2", "6.3"), toolCards.map(tools::prefix))
        for (card in settingsRegistry.cards) assertEquals(card, settingsRegistry[card].card)
        if (externalFeatures.any { it.id == "example.counter" }) {
            val visible = settingsRegistry.visible(false)
            val counter = visible.cards.single { it.name == "example.counter" }
            assertEquals(counter, visible.stepPane(SettingsCardId.AUTOLAUNCH, 1))
            assertEquals(SettingsCardId.PRIVILEGE, visible.stepPane(counter, 1))
        }
    }

    @Test fun numberingAndControllerOrderFollowVisibleCardsRatherThanSourceCoordinates() {
        val hidden = SettingsCardId.LAUNCHER
        val pane = SettingsPane("local", 18, "Local", SettingsPaneWidth.NARROW)
        val first = SettingsCardId("first", pane, 6, "First")
        val last = first.copy(name = "last", row = 42, title = "Last")
        val middle = first.copy(name = "middle", row = 10, title = "Middle", experimental = true)
        val registry = SettingsRegistry(listOf(last, hidden, middle, first).map(::feature))
        val stable = registry.visible(false)
        val all = registry.visible(true)
        assertEquals("1.2", stable.section(pane).prefix(last))
        assertEquals("2.3", all.section(pane).prefix(last))
        assertEquals("1.1", all.section(hidden.pane).prefix(hidden))
        assertEquals(first, stable.browse(last, false, SettingsNavDir.UP))
        assertEquals(first, stable.browse(first, false, SettingsNavDir.DOWN))
        assertEquals(last, stable.browse(first, true, SettingsNavDir.DOWN))
        assertEquals(middle, all.browse(first, true, SettingsNavDir.DOWN))
        assertEquals(first, all.browse(hidden, false, SettingsNavDir.RIGHT))
        assertThrows(IllegalArgumentException::class.java) { stable.section(pane).prefix(middle) }
    }

    @Test fun supportsAdditionalPanesAndHidesEmptyOnes() {
        val pane = SettingsPane("local", 18, "Local", SettingsPaneWidth.MEDIUM)
        val a = SettingsCardId("local.a", pane, 9, "A", true)
        val b = SettingsCardId("local.b", pane, 4, "B", true)
        val first = SettingsCardId.PIN
        val registry = SettingsRegistry(listOf(feature(a), feature(first), feature(b)))
        assertEquals(listOf(first, b, a), registry.cards)
        assertEquals(listOf(first.pane), registry.visible(false).sections.map { it.pane })
        assertEquals(b, registry.visible(true).stepPane(first, 1))
        assertEquals(first, registry.visible(false).first)
        assertThrows(IllegalArgumentException::class.java) { SettingsRegistry(listOf(feature(a))) }
        for (bad in listOf(first.copy(row = 7), first.copy(name = "alt"),
            first.copy(name = "alt", pane = first.pane.copy(title = "different")))) {
            assertThrows(IllegalArgumentException::class.java) { SettingsRegistry(listOf(feature(first), feature(bad))) }
        }
    }
}
