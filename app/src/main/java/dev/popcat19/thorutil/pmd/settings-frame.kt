package dev.popcat19.thorutil.pmd

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp

// Purpose: Host the PMD settings macros, independent scroll owners and contextual controller dock.
internal class SettingsScroll {
    val strip = ScrollState(0)
    private val panes = mutableMapOf<SettingsPane, ScrollState>()
    operator fun get(pane: SettingsPane) = panes.getOrPut(pane) { ScrollState(0) }
}

@Composable
private fun SettingsBar(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(LocalPmdPalette.current.base01, RoundedCornerShape(PmdDimen.radius0xl))
            .padding(horizontal = PmdDimen.space0md, vertical = PmdDimen.space0sm),
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun SettingsFrame(
    layout: SettingsLayout,
    cursor: SettingsCardId,
    selected: Boolean,
    inside: Boolean,
    navigation: CardNavigation,
    scroll: SettingsScroll,
    editing: Boolean,
    inDialog: Boolean,
    allowMotion: Boolean,
    onSelectPane: (SettingsPane) -> Unit,
    onOpen: (SettingsCardId) -> Unit,
    onClose: () -> Unit,
    summary: (SettingsCardId) -> PmdCardSummary,
    status: @Composable RowScope.() -> Unit,
    dock: @Composable () -> Unit,
    content: @Composable (SettingsCardId) -> Unit,
) {
    val p = LocalPmdPalette.current
    val section = layout.section(cursor.pane)
    val root = remember { FocusRequester() }
    val requester = remember(navigation) { FocusRequester() }
    val manager = LocalFocusManager.current
    val input = LocalInputModeManager.current
    var hasFocus by remember(navigation) { mutableStateOf(false) }
    var refocus by remember { mutableIntStateOf(0) }
    val activeSummary = summary(cursor)
    RevealSettingsCard(navigation, scroll[cursor.pane], section.cards.indexOf(cursor), section.cards.size,
        inside, inDialog, allowMotion)
    LaunchedEffect(navigation, refocus, hasFocus, editing, inDialog, inside) {
        if (editing || inDialog) return@LaunchedEffect
        if (!inside) {
            manager.clearFocus(force = true)
            root.requestFocus()
        } else if (!hasFocus) {
            if (!navigation.touchEntry) input.requestInputMode(InputMode.Keyboard)
            withFrameNanos {}
            if (!hasFocus) requester.requestFocus()
        }
    }
    // The strip and pane own reveal. Compose's automatic scrolling would race both.
    val manualReveal = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(p.base00).statusBarsPadding().navigationBarsPadding()) {
        val viewport = maxWidth.value
        val compact = viewport < PmdSettingsMeasures.handheld
        val titleWidth = maxWidth / 3
        Column(
            Modifier.fillMaxSize().focusRequester(root).focusable()
                .clickable(enabled = inside, interactionSource = remember { MutableInteractionSource() },
                    indication = null, onClick = onClose)
                .padding(PmdSettingsMeasures.inset.dp),
            verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            SettingsBar {
                if (!compact) Text("ThorUtil", style = MaterialTheme.typography.titleMedium)
                status()
                SectionTabs(layout, section, allowMotion, Modifier.weight(1f), onSelectPane)
                if (!compact) PmdBadge("${p.hue}°", surface = false)
            }
            CompositionLocalProvider(LocalBringIntoViewSpec provides manualReveal) {
                SectionStrip(layout, section, scroll.strip, allowMotion, Modifier.weight(1f).fillMaxWidth(),
                    PmdSettingsMeasures.columnGap.dp) { column, measure ->
                    val width = SettingsNav.resolvePaneWidth(column.pane, viewport).dp
                    SettingsColumn(column, scroll[column.pane], cursor, measure.width(width)) { id ->
                        val current = id == cursor
                        val focus = when {
                            current && inside -> PmdCardFocus.CARD_ACTIVE
                            current && selected -> PmdCardFocus.CARD_SELECTED
                            else -> PmdCardFocus.NONE
                        }
                        SettingsCard(
                            column.prefix(id), if (current) activeSummary else summary(id),
                            focus, navigation.takeIf { current }, requester,
                            onFocus = { hasFocus = it },
                            onRefocus = { refocus++ },
                            onToggle = { if (current && inside) onClose() else onOpen(id) },
                        ) { content(id) }
                    }
                }
            }
            SettingsBar {
                if (viewport > PmdSettingsMeasures.compactDock && (selected || inside)) {
                    DockTitle(section.prefix(cursor), activeSummary.title, Modifier.widthIn(max = titleWidth))
                }
                FlowRow(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
                    verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
                ) { dock() }
            }
        }
    }
}
