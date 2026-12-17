package dev.popcat19.thorutil.features

import android.content.Context
import androidx.compose.runtime.Composable
import dev.popcat19.thorutil.Export
import dev.popcat19.thorutil.Priv
import dev.popcat19.thorutil.pmd.PmdCardSummary
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.SettingsCardId

// Purpose: Bind a settings feature to a single screen lifetime.
internal class SettingsHost(
    val services: FeatureHost,
    val context: Context,
    val backend: Priv.Backend,
    val pendingCount: Int,
    val inheritM3: Boolean,
    val m3SeedHue: Int?,
    val manualHue: Int,
    val dark: Boolean,
    val onBumpPrefs: () -> Unit,
    val onRequestShizuku: () -> Unit,
    val onRecheckPriv: () -> Unit,
    val onOpenChangelog: (Boolean) -> Unit,
    val onDismissPending: () -> Unit,
    val onInheritM3Change: (Boolean) -> Unit,
    val onManualHueChange: (Int) -> Unit,
    val onDarkChange: (Boolean) -> Unit,
    val prefsEpoch: Int,
    val uiActive: Boolean,
    val experimentalShell: Boolean,
    val exportPicked: MutableList<Export.Section>,
    val onReviewProfile: () -> Unit,
    val onExperimentalShellChange: (Boolean) -> Unit,
    val onImported: () -> Unit,
)

internal class SettingsFeature(
    val card: SettingsCardId,
    val summary: SettingsHost.() -> PmdCardSummary,
    val actions: SettingsHost.() -> List<PmdQuickAction> = { emptyList() },
    val content: @Composable SettingsHost.() -> Unit,
)

internal class SettingsRegistry(features: List<SettingsFeature>) {
    private val byId = features.associateBy { it.card.name }
    val cards = features.map { it.card }.sortedWith(compareBy({ it.pane.col }, { it.row }))

    init {
        require(byId.size == cards.size) { "Duplicate feature ID" }
        require(cards.any { !it.experimental }) { "At least one stable card is required" }
        val panes = cards.map { it.pane }.distinct()
        require(panes.distinctBy { it.name }.size == panes.size) { "Conflicting pane metadata" }
        require(panes.distinctBy { it.col }.size == panes.size) { "Duplicate pane column" }
        require(cards.distinctBy { it.pane to it.row }.size == cards.size) { "Duplicate card position" }
    }

    fun visible(experimental: Boolean) = cards.filterTo(linkedSetOf()) { experimental || !it.experimental }
    operator fun get(card: SettingsCardId) = byId.getValue(card.name)
}
