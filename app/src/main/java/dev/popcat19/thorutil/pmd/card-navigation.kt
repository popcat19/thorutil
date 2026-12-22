package dev.popcat19.thorutil.pmd

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

// Purpose: Bind the selected card's measured focus target to one scroll owner and one Select action.

internal val LocalCardNavigation = compositionLocalOf<CardNavigation?> { null }

internal data class VerticalBounds(val start: Int, val size: Int)

internal class CardActivation {
    private var consumedDown = false

    fun handle(down: Boolean, repeat: Int, inside: Boolean, editing: Boolean, navigation: CardNavigation?): Boolean {
        if (!down) {
            val handled = consumedDown
            consumedDown = false
            return handled
        }
        if (repeat > 0) return consumedDown
        consumedDown = inside && (!editing || navigation?.focused?.slider?.open == true)
        if (consumedDown) navigation?.select()
        return consumedDown
    }
}

internal class CardControl(val slider: SliderNavigation?, val select: (() -> Unit)?) {
    constructor(select: (() -> Unit)?) : this(null, select)
    val requester = FocusRequester()
    var layout: LayoutCoordinates? = null
}

internal class CardNavigation(val touchEntry: Boolean = false) {
    private val controls = mutableSetOf<CardControl>()
    private var card: LayoutCoordinates? = null
    private var initialTouchFocus = touchEntry
    private var followControl = !touchEntry

    fun register(control: CardControl) { controls.add(control) }

    fun unregister(control: CardControl) {
        controls.remove(control)
        blur(control)
    }

    fun move(direction: PmdDirection, layoutDensity: Float): Boolean {
        val source = focused ?: return false
        if (source.slider?.open == true || source.select == null) return false
        // Unclipped coordinates include the next stop even when it is outside the pane viewport.
        val stops = controls.mapNotNull { control ->
            val layout = control.layout?.takeIf { it.isAttached } ?: return@mapNotNull null
            if (layout.size.width == 0 || layout.size.height == 0) return@mapNotNull null
            val origin = layout.positionInRoot() / layoutDensity
            RowStop(control, Rect(origin.x, origin.y, origin.x + layout.size.width / layoutDensity,
                origin.y + layout.size.height / layoutDensity))
        }
        rowTarget(stops, source, direction)?.requester?.requestFocus()
        return true
    }

    var focused by mutableStateOf<CardControl?>(null)
        private set
    var bounds by mutableStateOf<VerticalBounds?>(null)
        private set
    var controlBounds by mutableStateOf<VerticalBounds?>(null)
        private set

    fun placeCard(layout: LayoutCoordinates, contentInset: Int) {
        card = layout
        // positionInParent starts inside the column's padding, scroll offsets include it.
        bounds = VerticalBounds(contentInset + layout.positionInParent().y.roundToInt(), layout.size.height)
        measureControl()
    }

    fun focus(control: CardControl) {
        if (focused === control) return
        followControl = !initialTouchFocus
        initialTouchFocus = false
        focused = control
        measureControl()
    }

    fun blur(control: CardControl) {
        if (control !== focused) return
        focused = null
        controlBounds = null
    }

    fun measureControl() {
        val parent = card
        val child = focused?.layout
        controlBounds = if (followControl && parent?.isAttached == true && child?.isAttached == true) {
            VerticalBounds(parent.localPositionOf(child, Offset.Zero).y.roundToInt(), child.size.height)
        } else null
    }

    fun select(): Boolean {
        val control = focused ?: return false
        val scope = control.slider?.level?.scope ?: NavScope.INSIDE
        return when (scope.action(NavIntent.ACTIVATE, control.select != null)) {
            NavAction.SELECT, NavAction.OPEN_SLIDER, NavAction.EDIT_VALUE, NavAction.FINISH -> {
                control.select?.invoke() ?: return false
                true
            }
            else -> false
        }
    }
}

@Composable
internal fun Modifier.cardControl(enabled: Boolean, onSelect: (() -> Unit)? = null): Modifier =
    cardControl(enabled, null, onSelect)

@Composable
internal fun Modifier.cardControl(enabled: Boolean, slider: SliderNavigation?, onSelect: (() -> Unit)?): Modifier {
    val navigation = LocalCardNavigation.current ?: return this
    if (!enabled) return this
    val latest by rememberUpdatedState(onSelect)
    val control = remember(navigation, slider, onSelect != null) {
        CardControl(slider, if (onSelect == null) null else ({ latest?.invoke() }))
    }
    DisposableEffect(control) {
        navigation.register(control)
        onDispose { navigation.unregister(control) }
    }
    return focusRequester(control.requester).onGloballyPositioned {
        control.layout = it
        if (navigation.focused === control) navigation.measureControl()
    }.onFocusChanged {
        if (it.isFocused) navigation.focus(control) else navigation.blur(control)
    }
}

@Composable
internal fun RevealSettingsCard(
    navigation: CardNavigation,
    scroll: ScrollState,
    index: Int,
    count: Int,
    inside: Boolean,
    inDialog: Boolean,
    allowMotion: Boolean,
) {
    val card = navigation.bounds ?: return
    val control = navigation.controlBounds
    val viewport = scroll.viewportSize
    val max = scroll.maxValue
    val margin = with(LocalDensity.current) { (if (inside) NavPolicy.focusMargin else NavPolicy.cardMargin).dp.roundToPx() }
    // Never key on scroll.value: dragging or right-stick scrolling must not trigger a reveal.
    LaunchedEffect(navigation, card, navigation.focused, control, viewport, max, index, count, margin, inDialog) {
        if (inDialog || viewport <= 0 || max == Int.MAX_VALUE) return@LaunchedEffect
        val target = if (inside) {
            PmdScroll.openTarget(card, control, viewport, scroll.value, max, margin)
        } else {
            PmdScroll.lookaheadTarget(index, count, card.start, card.size, viewport, scroll.value, max, margin)
        }
        if (target == scroll.value) return@LaunchedEffect
        if (allowMotion) scroll.animateScrollTo(target, tween(durationMillis = 160)) else scroll.scrollTo(target)
    }
}
