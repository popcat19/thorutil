package dev.popcat19.thorutil.pmd

import android.view.KeyEvent
import androidx.compose.ui.geometry.Rect
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.popcat19.thorutil.launcher.BentoCard
import dev.popcat19.thorutil.launcher.HomeBack
import dev.popcat19.thorutil.launcher.LauncherNav
import dev.popcat19.thorutil.recents.RecentsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Purpose: Verify shared PMD vectors and Android mappings without a live Home or overlay session.
class StratifiedTest {
    private fun resource(name: String): JsonObject = checkNotNull(javaClass.getResourceAsStream("/$name.json")).reader().use {
        JsonParser.parseReader(it).asJsonObject
    }

    private fun JsonObject.position() = CardPosition(get("col").asInt, get("row").asInt)
    private fun String.enumName() = replace(Regex("[A-Z]")) { "_${it.value}" }.uppercase()

    @Test
    fun sharedCardTargetsMatchAfterFiltering() {
        val fixture = resource("stratified-navigation")
        assertEquals(1, fixture.get("schemaVersion").asInt)
        for (entry in fixture.getAsJsonArray("cards")) {
            val row = entry.asJsonObject
            val name = row.get("name").asString
            val counts = row.getAsJsonArray("counts").map { it.asInt }
            val current = row.position()
            val direction = PmdDirection.valueOf(row.get("input").asString.uppercase())
            val wrap = Stratified.wrap(row.get("repeat").asBoolean)
            val expected = row.getAsJsonObject("expected").position()
            assertEquals(name, expected, Stratified.cardTarget(current, direction, counts, wrap))
            if (counts.isEmpty()) continue
            val columns = counts.mapIndexed { col, count ->
                val pane = SettingsPane("pane$col", col, "Column", SettingsPaneWidth.MEDIUM)
                List(count) { i -> SettingsCardId("$col:$i", pane, i * 2, "Card") }
            }
            val layout = SettingsLayout(columns.flatten().reversed())
            val next = layout.stepCard(columns[current.col][current.row], direction, wrap)
            assertEquals(name, columns[expected.col][expected.row], next)
        }
    }

    @Test
    fun everyStepInThePmdMixerTraceReachesTheRightEnabledControl() {
        val trace = resource("stratified-navigation").getAsJsonObject("reachability")
        val disabled = trace.getAsJsonArray("disabled").map { it.asString }
        val stops = trace.getAsJsonArray("rows").flatMapIndexed { row, items ->
            items.asJsonArray.mapIndexedNotNull { col, item ->
                val id = item.asString
                if (id in disabled) return@mapIndexedNotNull null
                val top = row * 48f
                val left = col * 56f
                val inset = if (col % 2 == 0) 0f else 6f
                val width = if (items.asJsonArray.size() == 1) 300f else 52f
                RowStop(id, Rect(left, top + inset, left + width, top + 40f - inset))
            }
        }.reversed()
        var current = trace.get("start").asString
        val slider = SliderNavigation(null, {}, {}).also { it.focus(true) }
        for (step in trace.getAsJsonArray("steps")) {
            val row = step.asJsonObject
            val input = row.get("input").asString.uppercase()
            val dir = PmdDirection.entries.firstOrNull { it.name == input }
            if (dir != null) {
                current = rowTarget(stops, current, dir) ?: current
            } else {
                val volume = current.startsWith("volume")
                val scope = if (volume) slider.level.scope else NavScope.INSIDE
                val action = scope.action(NavIntent.valueOf(input))
                assertEquals(row.get("action").asString.enumName(), action?.name)
                if (volume) assertTrue(slider.handle(SliderInput.valueOf(input)))
                if (action == NavAction.CLOSE_CARD) current = "card"
            }
            val suffix = if (slider.open) ".${slider.level.name.lowercase()}" else ""
            assertEquals(input, row.get("expected").asString, current + suffix)
        }
    }

    @Test
    fun actionIdsAndLabelsComeFromTheSameContract() {
        val fixture = resource("stratified-navigation")
        val spec = resource("pmd-components").getAsJsonObject("stratified")
        for (entry in fixture.getAsJsonArray("actions")) {
            val row = entry.asJsonObject
            val scope = NavScope.valueOf(row.get("scope").asString.uppercase())
            val input = NavIntent.valueOf(row.get("input").asString.uppercase())
            val actual = scope.action(input, row.get("enabled").asBoolean)
            val expected = row.get("expected").takeUnless { it.isJsonNull }?.asString
            assertEquals(row.get("name").asString, expected?.enumName(), actual?.name)
            if (expected != null) assertEquals(spec.getAsJsonObject("labels").get(expected).asString, actual!!.label)
        }
    }

    @Test
    fun allHomeCardSubsetsUseTheSameCoordinatesAndRetainTheOnlyColumn() {
        val cards = BentoCard.entries
        for (mask in 1 until (1 shl cards.size)) {
            val available = cards.filterIndexed { index, _ -> mask and (1 shl index) != 0 }.toSet()
            val columns = (0..2).map { col -> available.filter { it.col == col } }
            for (card in available) for (dir in PmdDirection.entries) for (repeat in listOf(false, true)) {
                val start = CardPosition(card.col, columns[card.col].indexOf(card))
                val wrap = Stratified.wrap(repeat)
                val end = Stratified.cardTarget(start, dir, columns.map { it.size }, wrap)
                assertEquals(columns[end.col][end.row], LauncherNav.stepCard(card, dir, available, wrap))
            }
        }
    }

    @Test
    fun homeAndRecentsKeepHostBackPriorityAndBlockUnavailableActions() {
        val inside = CardLevel.INSIDE
        assertNull(LauncherNav.activate(CardLevel.CARDS, hasItem = false, searchable = false))
        assertEquals(NavAction.ENTER, LauncherNav.activate(CardLevel.CARDS, hasItem = false, searchable = true))
        assertNull(LauncherNav.activate(inside, hasItem = false, searchable = true))
        assertEquals(NavAction.SELECT, LauncherNav.activate(inside, hasItem = true, searchable = true))
        assertEquals(HomeBack.DISMISS_MENU, LauncherNav.back(inside, true, true, true))
        assertEquals(HomeBack.HIDE_IME, LauncherNav.back(inside, false, true, true))
        assertEquals(HomeBack.CLEAR_QUERY, LauncherNav.back(inside, false, false, true))
        assertEquals(HomeBack.CLOSE_CARD, LauncherNav.back(inside, false, false, false))
        assertEquals(HomeBack.HOST, LauncherNav.back(CardLevel.CARDS, false, false, false))
        assertFalse(RecentsState.canActivate(false))
        assertTrue(RecentsState.canActivate(true))
        for (wrap in listOf(NavPolicy.freshWrap, NavPolicy.repeatWrap)) {
            for (index in 0..3) for (delta in listOf(-1, 1)) {
                assertEquals(LauncherNav.stepLinear(index, 4, delta, wrap), RecentsState.stepIndex(index, 4, delta, wrap))
            }
        }
    }

    @Test
    fun controllerBindingsRoundTripBetweenAndroidAndDock() {
        val keys = mapOf(
            KeyEvent.KEYCODE_BUTTON_A to PromptGlyph.A, KeyEvent.KEYCODE_BUTTON_B to PromptGlyph.B,
            KeyEvent.KEYCODE_BUTTON_X to PromptGlyph.X, KeyEvent.KEYCODE_BUTTON_Y to PromptGlyph.Y,
            KeyEvent.KEYCODE_BUTTON_L1 to PromptGlyph.L1R1, KeyEvent.KEYCODE_BUTTON_R1 to PromptGlyph.L1R1,
        )
        assertEquals(NavIntent.entries.toSet(), keys.keys.map { Stratified.intent(it) }.toSet())
        for ((code, glyph) in keys) {
            assertEquals(glyph, Stratified.glyph(checkNotNull(Stratified.intent(code))))
            assertEquals(glyph, Stratified.boundGlyph(keys.getValue(Stratified.logicalCode(code))))
        }
        assertEquals(KeyEvent.KEYCODE_BACK, Stratified.logicalCode(KeyEvent.KEYCODE_BACK))
        assertNull(Stratified.intent(KeyEvent.KEYCODE_VOLUME_UP))
    }
}
