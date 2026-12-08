package dev.popcat19.thorutil

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.pmd.LocalPmdAllowFocus
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.LocalPmdFocusedControl
import dev.popcat19.thorutil.pmd.LocalPmdSubBack
import dev.popcat19.thorutil.pmd.PmdControlAction
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdIconButton
import dev.popcat19.thorutil.pmd.PmdTextField
import dev.popcat19.thorutil.pmd.rememberPmdControlFocus
import dev.popcat19.thorutil.pmd.resolvePmdSliderArgb
import kotlin.math.roundToInt

// PMD paired slider + grouped NumStep cluster: [- value +] is ONE focus stop for D-pad
// (Left/Right step directly, A enters SUB-EDITOR text input, B returns focus to the cluster).
// Minus/plus Tabler buttons remain directly clickable for touch & mouse.
@Composable
fun NumberSetting(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    decimals: Int,
    unit: String = "",
    slider: Boolean = true,
    enabled: Boolean = true,
    onChange: (Float) -> Unit,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    fun fmt(v: Float) = if (decimals == 0) v.roundToInt().toString() else "%.${decimals}f".format(v)
    fun snap(v: Float) = (Math.round(v / step) * step).coerceIn(range.start, range.endInclusive)
    var text by remember { mutableStateOf(fmt(value)) }
    LaunchedEffect(value) { if (text.toFloatOrNull() != value) text = fmt(value) }

    val clusterRequester = remember { FocusRequester() }
    val clusterInteraction = remember { MutableInteractionSource() }
    val railRequester = remember { FocusRequester() }
    var fieldEditing by remember { mutableStateOf(false) }
    var editRequest by remember { mutableStateOf<((Boolean) -> Boolean)?>(null) }
    var restoreClusterSignal by remember { mutableIntStateOf(0) }
    var restoreRailSignal by remember { mutableIntStateOf(0) }
    var editingFromRail by remember { mutableStateOf(false) }
    fun requestNumberEdit(fromRail: Boolean, stillValid: () -> Boolean) {
        editRequest = object : (Boolean) -> Boolean {
            override fun invoke(canEdit: Boolean): Boolean {
                if (editRequest !== this) return false
                editRequest = null
                if (!canEdit || !stillValid()) return false
                editingFromRail = fromRail
                return true
            }
        }
    }
    val editNumber: () -> Unit = { requestNumberEdit(fromRail = false) { true } }
    val clusterFocus = rememberPmdControlFocus(allowFocus && enabled && !fieldEditing, { PmdControlAction.EDIT_NUMBER }, editNumber)

    LaunchedEffect(restoreRailSignal) {
        if (restoreRailSignal > 0 && editingFromRail && !fieldEditing) {
            withFrameNanos {}
            if (editingFromRail && !fieldEditing) {
                if (allowFocus && enabled) runCatching { railRequester.requestFocus() }
                editingFromRail = false
            }
        }
    }
    val clusterShape = RoundedCornerShape(PmdDimen.radius0md)

    LaunchedEffect(restoreClusterSignal) {
        if (restoreClusterSignal > 0 && allowFocus && enabled && !fieldEditing) {
            withFrameNanos {}
            if (allowFocus && enabled && !fieldEditing) {
                runCatching { clusterRequester.requestFocus() }
            }
        }
    }

    val clusterFocusMod = if (allowFocus && enabled && !fieldEditing) {
        Modifier
            .focusRequester(clusterRequester)
            .then(clusterFocus.modifier)
            .focusProperties { canFocus = true }
            .onPreviewKeyEvent { ev ->
                if (!enabled || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.DirectionLeft -> {
                        onChange(snap(value - step))
                        true
                    }
                    Key.DirectionRight -> {
                        onChange(snap(value + step))
                        true
                    }
                    Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.ButtonA -> {
                        if (ev.nativeKeyEvent.repeatCount == 0) editNumber()
                        true
                    }
                    else -> false
                }
            }
            .focusable(enabled = true, interactionSource = clusterInteraction)
    } else {
        Modifier
    }

    val decShape = RoundedCornerShape(
        topStart = PmdDimen.radius0xl,
        bottomStart = PmdDimen.radius0xl,
        topEnd = PmdDimen.radius0md,
        bottomEnd = PmdDimen.radius0md,
    )
    val incShape = RoundedCornerShape(
        topStart = PmdDimen.radius0md,
        bottomStart = PmdDimen.radius0md,
        topEnd = PmdDimen.radius0xl,
        bottomEnd = PmdDimen.radius0xl,
    )

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(clusterShape)
                .then(if (clusterFocus.focused) Modifier.border(PmdDimen.stroke0xs, p.base06, clusterShape) else Modifier)
                .then(clusterFocusMod)
                .padding(PmdDimen.space0sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                if (unit.isEmpty()) label else "$label ($unit)",
                style = MaterialTheme.typography.labelMedium,
                color = if (enabled) p.base05 else p.base03,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = PmdDimen.space0md),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
            ) {
                PmdIconButton(
                    painter = painterResource(R.drawable.ic_tabler_minus),
                    contentDescription = "Decrease $label",
                    enabled = enabled,
                    focusable = false,
                    shape = decShape,
                    onClick = { onChange(snap(value - step)) },
                )
                PmdTextField(
                    value = text,
                    onValueChange = { t ->
                        text = t
                        t.toFloatOrNull()?.takeIf { it in range }?.let(onChange)
                    },
                    isError = text.toFloatOrNull()?.let { it !in range } ?: true,
                    enabled = enabled,
                    monospace = true,
                    compact = true,
                    centered = true,
                    focusableShell = false,
                    editRequest = editRequest,
                    onEditingChange = { nowEditing, restoreParentFocus ->
                        val wasEditing = fieldEditing
                        fieldEditing = nowEditing
                        if (wasEditing && !nowEditing) {
                            text = fmt(value)
                            if (!restoreParentFocus || !allowFocus) {
                                editingFromRail = false
                            } else if (editingFromRail) {
                                restoreRailSignal++
                            } else {
                                restoreClusterSignal++
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.width(64.dp),
                )
                PmdIconButton(
                    painter = painterResource(R.drawable.ic_tabler_plus),
                    contentDescription = "Increase $label",
                    enabled = enabled,
                    focusable = false,
                    shape = incShape,
                    onClick = { onChange(snap(value + step)) },
                )
            }
        }
        if (slider) {
            PmdFlatSlider(
                value = value,
                range = range,
                step = step,
                enabled = enabled,
                focusRequester = railRequester,
                editingFromRail = editingFromRail,
                onEditValue = { stillValid -> requestNumberEdit(fromRail = true, stillValid) },
                onValueChange = { onChange(snap(it)) },
            )
        }
    }
}

@Composable
internal fun PmdFlatSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    enabled: Boolean,
    focusRequester: FocusRequester,
    editingFromRail: Boolean,
    onEditValue: (() -> Boolean) -> Unit,
    onValueChange: (Float) -> Unit,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val subBack = LocalPmdSubBack.current
    val focusedControl = LocalPmdFocusedControl.current
    val density = LocalDensity.current
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestRange by rememberUpdatedState(range)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    val span = (range.endInclusive - range.start).coerceAtLeast(1e-6f)
    val frac = ((value - range.start) / span).coerceIn(0f, 1f)
    // Each adjustment has its own identity so a delayed edit cannot survive Back and re-entry.
    var railSession by remember { mutableStateOf<Any?>(null) }
    val adjusting = railSession != null
    fun activateRail() {
        focusedControl?.cancelPress()
        val session = railSession
        if (session == null) railSession = Any() else onEditValue { railSession === session }
    }
    val control = rememberPmdControlFocus(allowFocus && enabled, {
        if (railSession != null) PmdControlAction.EDIT_VALUE else PmdControlAction.ADJUST_SLIDER
    }, ::activateRail)
    val focused = control.focused
    val sliderColors = resolvePmdSliderArgb(p, enabled, hovered, focused, adjusting, dragging)
    val activeColor = Color(sliderColors.active)
    val handleColor = activeColor
    val fillColor = activeColor
    val frameShape = RoundedCornerShape(PmdDimen.radius0md)
    // PMD editable slider: rail stays borderless in every state; keyboard/gamepad focus puts a 2dp inset base06 ring (base07 while locked in adjusting) on the enclosing row wrapper.
    val frameOutline: Color? = sliderColors.rowRing?.let(::Color)
    val handleW = with(density) { 4.dp.toPx() }
    val usable = (trackWidthPx - handleW).coerceAtLeast(1f)
    val handleX = (frac * usable).roundToInt()

    DisposableEffect(Unit) {
        onDispose { railSession = null }
    }

    LaunchedEffect(focused, allowFocus, enabled, editingFromRail) {
        if (!allowFocus || !enabled || (!focused && !editingFromRail)) railSession = null
    }

    fun finishRailAdjustment(): Boolean {
        if (railSession == null) return false
        focusedControl?.cancelPress()
        railSession = null
        return true
    }

    DisposableEffect(subBack, adjusting) {
        val handler = ::finishRailAdjustment
        if (adjusting) subBack?.push(handler)
        onDispose { subBack?.remove(handler) }
    }

    fun updateAt(x: Float) {
        if (!enabled) return
        val curSpan = (latestRange.endInclusive - latestRange.start).coerceAtLeast(1e-6f)
        val curUsable = (trackWidthPx - handleW).coerceAtLeast(1f)
        val f = ((x - handleW * 0.5f) / curUsable).coerceIn(0f, 1f)
        latestOnValueChange(latestRange.start + f * curSpan)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
            .clip(frameShape)
            .then(if (frameOutline != null) Modifier.border(PmdDimen.stroke0xs, frameOutline, frameShape) else Modifier)
            .padding(horizontal = PmdDimen.space0sm)
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .focusRequester(focusRequester)
            .then(control.modifier)
            .onFocusChanged { if (!it.isFocused && !editingFromRail) railSession = null }
            .focusProperties { canFocus = allowFocus && enabled }
            .onPreviewKeyEvent { ev ->
                if (!enabled || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.DirectionLeft -> {
                        onValueChange(value - step)
                        true
                    }
                    Key.DirectionRight -> {
                        onValueChange(value + step)
                        true
                    }
                    Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.ButtonA -> {
                        if (ev.nativeKeyEvent.repeatCount == 0) activateRail()
                        true
                    }
                    Key.Escape, Key.Back, Key.ButtonB -> {
                        if (railSession == null) return@onPreviewKeyEvent false
                        if (ev.nativeKeyEvent.repeatCount == 0) {
                            focusedControl?.cancelPress()
                            if (subBack?.consume() != true) finishRailAdjustment()
                        }
                        true
                    }
                    else -> false
                }
            }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .focusable(enabled = allowFocus && enabled, interactionSource = interaction)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    updateAt(offset.x)
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, _ ->
                    change.consume()
                    updateAt(change.position.x)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val railShape = RoundedCornerShape(PmdDimen.radiusPill)
        val fillShape = RoundedCornerShape(
            topStart = PmdDimen.radiusPill,
            bottomStart = PmdDimen.radiusPill,
            topEnd = 0.dp,
            bottomEnd = 0.dp,
        )
        val handleShape = RoundedCornerShape(PmdDimen.radiusPill)
        // 6dp borderless pill rail (outer radius-px-max, inner fill edge 0dp square under the 4x16 pill handle).
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(railShape)
                .background(p.base02, railShape),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(frac.coerceAtLeast(0f))
                    .height(6.dp)
                    .background(fillColor, fillShape),
            )
        }
        Box(
            Modifier
                .offset { IntOffset(handleX, 0) }
                .width(4.dp)
                .height(16.dp)
                .clip(handleShape)
                .background(handleColor, handleShape),
        )
    }
}
