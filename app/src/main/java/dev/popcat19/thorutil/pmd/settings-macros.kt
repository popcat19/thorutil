package dev.popcat19.thorutil.pmd

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

// Purpose: Keep tab and column reveal in sync and limit inner focus to the open disclosure.
@Composable
internal fun SectionStrip(
    layout: SettingsLayout,
    current: SettingsSection,
    scroll: ScrollState,
    allowMotion: Boolean,
    modifier: Modifier,
    gap: Dp,
    item: @Composable (SettingsSection, Modifier) -> Unit,
) {
    // A new selection need not trigger placement. Keep the measured positions of every section.
    val positions = remember { mutableStateMapOf<SettingsPane, Pair<Int, Int>>() }
    val bounds = positions[current.pane]
    val margin = with(LocalDensity.current) { NavPolicy.focusMargin.dp.roundToPx() }
    LaunchedEffect(current, bounds, scroll.viewportSize, scroll.maxValue, margin) {
        val (left, width) = bounds ?: return@LaunchedEffect
        if (scroll.viewportSize == 0 || scroll.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        val target = if (width >= scroll.viewportSize) left.coerceIn(0, scroll.maxValue) else PmdScroll.lookaheadTarget(
            current.number - 1, layout.sections.size, left, width, scroll.viewportSize,
            scroll.value, scroll.maxValue, margin,
        )
        if (target != scroll.value) {
            if (allowMotion) scroll.animateScrollTo(target, tween(durationMillis = 180)) else scroll.scrollTo(target)
        }
    }
    Row(
        modifier.horizontalScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        layout.sections.forEach { section ->
            key(section.pane) {
                val measure = Modifier.onGloballyPositioned {
                    positions[section.pane] = it.positionInParent().x.roundToInt() to it.size.width
                }
                item(section, measure)
            }
        }
    }
}

@Composable
internal fun SectionTabs(
    layout: SettingsLayout,
    current: SettingsSection,
    allowMotion: Boolean,
    modifier: Modifier,
    onSelect: (SettingsPane) -> Unit,
) {
    SectionStrip(layout, current, rememberScrollState(), allowMotion, modifier, PmdDimen.space0sm) { section, measure ->
        PmdButton(
            text = "${section.number}  ${section.pane.title}",
            selected = section == current,
            modifier = measure.focusProperties { canFocus = false }.semantics { selected = section == current },
            onClick = { onSelect(section.pane) },
        )
    }
}

@Composable
internal fun SettingsColumn(
    section: SettingsSection,
    scroll: ScrollState,
    cursor: SettingsCardId,
    modifier: Modifier,
    card: @Composable (SettingsCardId) -> Unit,
) {
    Column(modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        SectionHeading(section, cursor)
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = NavPolicy.cardMargin.dp),
                verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
            ) {
                section.cards.forEach { id -> key(id.name) { card(id) } }
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun SettingsCard(
    number: String,
    summary: PmdCardSummary,
    focus: PmdCardFocus,
    navigation: CardNavigation?,
    requester: FocusRequester,
    dimmed: Boolean,
    onFocus: (Boolean) -> Unit,
    onRefocus: () -> Unit,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val open = focus == PmdCardFocus.CARD_ACTIVE
    val density = LocalDensity.current
    val inset = with(density) { NavPolicy.cardMargin.dp.roundToPx() }
    var placement by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(navigation, placement, inset) {
        placement?.takeIf { it.isAttached }?.let { navigation?.placeCard(it, inset) }
    }
    Box(
        Modifier.fillMaxWidth().alpha(if (dimmed) 0.72f else 1f)
            .onGloballyPositioned {
                placement = it
                navigation?.placeCard(it, inset)
            }
            .onFocusChanged { if (open) onFocus(it.hasFocus) }
            .focusProperties {
                enter = { if (open) FocusRequester.Default else FocusRequester.Cancel }
                exit = { if (open) FocusRequester.Cancel else FocusRequester.Default }
            }
            .onKeyEvent { event ->
                if (!open || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val dir = Stratified.direction(event.nativeKeyEvent.keyCode) ?: return@onKeyEvent false
                navigation?.move(dir, density.density) == true
            }
            .focusGroup(),
    ) {
        CompositionLocalProvider(
            LocalPmdAllowFocus provides open,
            LocalCardNavigation provides navigation.takeIf { open },
            LocalPmdCardRefocus provides onRefocus,
        ) {
            SettingsDisclosure(number, summary, focus, onToggle) {
                // The disclosure shell is deliberately non-focusable. Enter the live body directly.
                Column(Modifier.fillMaxWidth().focusRequester(requester)) { content() }
            }
        }
    }
}
