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
        assertEquals(24, SettingsRegistry(builtInSettings).visible(false).size)
        for (card in settingsRegistry.cards) assertEquals(card, settingsRegistry[card].card)
        if (externalFeatures.any { it.id == "example.counter" }) {
            val visible = settingsRegistry.visible(false)
            val counter = visible.single { it.name == "example.counter" }
            assertEquals(counter, SettingsNav.stepPane(SettingsCardId.AUTOLAUNCH, 1, visible))
            assertEquals(SettingsCardId.PRIVILEGE, SettingsNav.stepPane(counter, 1, visible))
        }
    }

    @Test fun supportsAdditionalPanesAndHidesEmptyOnes() {
        val pane = SettingsPane("local", 18, "Local", SettingsPaneWidth.MEDIUM)
        val a = SettingsCardId("local.a", pane, 9, "A", true)
        val b = SettingsCardId("local.b", pane, 4, "B", true)
        val first = SettingsCardId.PIN
        val registry = SettingsRegistry(listOf(feature(a), feature(first), feature(b)))
        assertEquals(listOf(first, b, a), registry.cards)
        assertEquals(listOf(first.pane), SettingsNav.availablePanes(registry.visible(false)))
        assertEquals(b, SettingsNav.stepPane(first, 1, registry.visible(true)))
        assertEquals(first, SettingsNav.initialCard(registry.visible(false)))
        assertThrows(IllegalArgumentException::class.java) { SettingsRegistry(listOf(feature(a))) }
        for (bad in listOf(first.copy(row = 7), first.copy(name = "alt"),
            first.copy(name = "alt", pane = first.pane.copy(title = "different")))) {
            assertThrows(IllegalArgumentException::class.java) { SettingsRegistry(listOf(feature(first), feature(bad))) }
        }
    }
}
