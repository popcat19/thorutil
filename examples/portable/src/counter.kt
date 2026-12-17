package example.portable

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import dev.popcat19.thorutil.features.*
import dev.popcat19.thorutil.pmd.*

// Purpose: Add a separate pane and a lifecycle-aware counter without patching the app.
internal val counter = ThorFeature("example.counter", setOf("settings", "keeper")) {
    val pane = SettingsPane("example", 100, "Example", SettingsPaneWidth.NARROW)
    val card = SettingsCardId("example.counter", pane, 0, "Counter")
    var count by mutableIntStateOf(0)
    Contribution(
        settings = listOf(
            SettingsFeature(
                card,
                summary = { PmdCardSummary(card.title, peek = "Count: $count") },
                actions = { listOf(PmdQuickAction(PromptGlyph.X, "Reset") { count = 0 }) },
                content = { PmdButton("Count: $count", onClick = { count++ }) },
            ),
        ),
        lifecycle = Lifecycle { _, event -> if (event == FeatureEvent.AppStarted) count = 0 },
    )
}
