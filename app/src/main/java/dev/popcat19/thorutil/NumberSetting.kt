package dev.popcat19.thorutil

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.pmd.LocalPmdAllowFocus
import dev.popcat19.thorutil.pmd.LocalPmdMouseContract
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.LocalPmdSubBack
import dev.popcat19.thorutil.pmd.PmdControlCorners
import dev.popcat19.thorutil.pmd.PmdControlInput
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdIconButton
import dev.popcat19.thorutil.pmd.PmdMouseTokens
import dev.popcat19.thorutil.pmd.PmdTextField
import dev.popcat19.thorutil.pmd.pmdRailSegments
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
    val useContract = LocalPmdMouseContract.current && slider
    fun fmt(v: Float) = if (decimals == 0) v.roundToInt().toString() else "%.${decimals}f".format(v)
    fun snap(v: Float) = (Math.round(v / step) * step).coerceIn(range.start, range.endInclusive)
    var text by remember { mutableStateOf(fmt(value)) }
    LaunchedEffect(value) { if (text.toFloatOrNull() != value) text = fmt(value) }

    if (useContract) {
        val spokenLabel = if (unit.isEmpty()) label else "$label ($unit)"
        val invalid = text.toFloatOrNull()?.let { it !in range } ?: true
        Column(verticalArrangement = Arrangement.spacedBy(PmdMouseTokens.stencilGap.dp)) {
            Text(spokenLabel, style = MaterialTheme.typography.labelMedium, color = if (enabled) p.base05 else p.base03)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(PmdMouseTokens.pairGap.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PmdFlatSlider(
                    value, range, step,
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    semanticsLabel = spokenLabel,
                ) { onChange(snap(it)) }
                PmdTextField(
                    value = text,
                    onValueChange = { t ->
                        text = t
                        t.toFloatOrNull()?.takeIf { it in range }?.let(onChange)
                    },
                    isError = invalid,
                    enabled = enabled,
                    compact = true,
                    centered = true,
                    onEditingChange = { nowEditing, _ -> if (!nowEditing) text = fmt(value) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.widthIn(min = PmdMouseTokens.fieldMinWidth.dp, max = 96.dp).semantics {
                        contentDescription = spokenLabel
                        if (invalid) error("Enter a number between ${fmt(range.start)} and ${fmt(range.endInclusive)}")
                    },
                )
            }
        }
        return
    }

    val clusterRequester = remember { FocusRequester() }
    val clusterInteraction = remember { MutableInteractionSource() }
    val clusterRawFocused by clusterInteraction.collectIsFocusedAsState()
    var fieldEditing by remember { mutableStateOf(false) }
    var editSignal by remember { mutableIntStateOf(0) }
    var restoreClusterSignal by remember { mutableIntStateOf(0) }
    val clusterFocused = clusterRawFocused && allowFocus && enabled && !fieldEditing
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
                        editSignal++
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
                .then(if (clusterFocused) Modifier.border(PmdDimen.stroke0xs, p.base06, clusterShape) else Modifier)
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
                    editSignal = editSignal,
                    onEditingChange = { nowEditing, restoreParentFocus ->
                        val wasEditing = fieldEditing
                        fieldEditing = nowEditing
                        if (wasEditing && !nowEditing) {
                            text = fmt(value)
                            if (restoreParentFocus && allowFocus) {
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
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    semanticsLabel: String = "",
    onValueChange: (Float) -> Unit,
) {
    val p = LocalPmdPalette.current
    val useContract = LocalPmdMouseContract.current
    val allowFocus = LocalPmdAllowFocus.current
    val subBack = LocalPmdSubBack.current
    val density = LocalDensity.current
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestRange by rememberUpdatedState(range)
    val interaction = remember { MutableInteractionSource() }
    val rawFocused by interaction.collectIsFocusedAsState()
    val focused = rawFocused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    var pointerPressed by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf(false) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    val span = (range.endInclusive - range.start).coerceAtLeast(1e-6f)
    val frac = ((value - range.start) / span).coerceIn(0f, 1f)
    val sliderColors = resolvePmdSliderArgb(p, enabled, hovered, focused, adjusting, dragging)
    val input = if (useContract) PmdControlInput(enabled, hovered, focused, dragging || pointerPressed) else null
    val activeColor = input?.rail()?.color(p) ?: Color(sliderColors.active)
    val handleColor = activeColor
    val fillColor = activeColor
    val frameShape = RoundedCornerShape(if (useContract) PmdMouseTokens.stencilRadius.dp else PmdDimen.radius0md)
    val frameOutline = if (input != null) input.stencil()?.color(p) else sliderColors.rowRing?.let(::Color)
    val handleW = with(density) { (if (useContract) PmdMouseTokens.railKnob.dp else 4.dp).toPx() }
    val stroke = if (useContract) PmdMouseTokens.stroke.dp else PmdDimen.stroke0xs
    val horizontalPad = if (useContract) PmdMouseTokens.stencilPadding.dp else PmdDimen.space0sm
    val height = if (useContract) 48.dp else 24.dp
    val semantics = if (useContract) Modifier.semantics {
        contentDescription = semanticsLabel
        progressBarRangeInfo = ProgressBarRangeInfo(value, range)
        if (enabled) {
            setProgress { target ->
                latestOnValueChange(target.coerceIn(range))
                true
            }
        } else {
            disabled()
        }
    } else Modifier
    val usable = (trackWidthPx - handleW).coerceAtLeast(1f)
    val handleX = (frac * usable).roundToInt()

    LaunchedEffect(focused, enabled) {
        if (!focused || !enabled) adjusting = false
    }

    DisposableEffect(subBack, adjusting) {
        val handler: () -> Boolean = {
            if (adjusting) {
                adjusting = false
                true
            } else {
                false
            }
        }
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
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(frameShape)
            .then(if (!useContract && frameOutline != null) Modifier.border(stroke, frameOutline, frameShape) else Modifier)
            .padding(horizontal = horizontalPad)
            .then(semantics)
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .focusProperties { canFocus = allowFocus && enabled }
            .onPreviewKeyEvent { ev ->
                if (!enabled || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.DirectionLeft -> {
                        if (useContract && !adjusting) return@onPreviewKeyEvent false
                        onValueChange(value - step)
                        true
                    }
                    Key.DirectionRight -> {
                        if (useContract && !adjusting) return@onPreviewKeyEvent false
                        onValueChange(value + step)
                        true
                    }
                    Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.ButtonA -> {
                        adjusting = !adjusting
                        true
                    }
                    Key.Escape, Key.Back, Key.ButtonB -> {
                        if (adjusting) {
                            adjusting = false
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .focusable(enabled = allowFocus && enabled, interactionSource = interaction)
            .pointerInput(enabled, useContract) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        if (useContract) {
                            pointerPressed = true
                            try {
                                tryAwaitRelease()
                            } finally {
                                pointerPressed = false
                            }
                        }
                    },
                    onTap = { updateAt(it.x) },
                )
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
        if (useContract) {
            val trackColor = PmdMouseTokens.railTrack.color(p)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PmdMouseTokens.railHeight.dp)
                    .then(if (frameOutline != null) Modifier.border(stroke, frameOutline, frameShape) else Modifier),
            ) {
                ContractRail(frac, activeColor, trackColor)
            }
            return@Box
        }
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

@Composable
private fun ContractRail(fraction: Float, active: Color, track: Color) {
    fun PmdControlCorners.shape(): RoundedCornerShape {
        val radiusLimit = PmdMouseTokens.railBar / 2
        fun radius(value: Int) = minOf(value, radiusLimit).dp
        return RoundedCornerShape(radius(topLeft), radius(topRight), radius(bottomRight), radius(bottomLeft))
    }
    val leading = PmdMouseTokens.railLeading.shape()
    val trailing = PmdMouseTokens.railTrailing.shape()
    val handle = RoundedCornerShape(PmdMouseTokens.railRadius.dp)
    Canvas(Modifier.fillMaxWidth().height(PmdMouseTokens.railHeight.dp)) {
        val knob = PmdMouseTokens.railKnob.dp.toPx().coerceAtMost(size.width)
        val bar = PmdMouseTokens.railBar.dp.toPx()
        val segments = pmdRailSegments(size.width, knob, PmdMouseTokens.railGap.dp.toPx(), fraction)
        fun drawPart(x: Float, width: Float, height: Float, color: Color, shape: RoundedCornerShape) {
            if (width <= 0f) return
            val outline = shape.createOutline(Size(width, height), layoutDirection, this)
            translate(x, (size.height - height) / 2f) {
                if (outline is Outline.Rounded) {
                    val path = Path().apply { addRoundRect(outline.roundRect) }
                    drawPath(path, color)
                } else {
                    drawRect(color, size = Size(width, height))
                }
            }
        }
        drawPart(0f, segments.fillEnd, bar, active, leading)
        drawPart(segments.trackStart, size.width - segments.trackStart, bar, track, trailing)
        drawPart(segments.knobStart, knob, size.height, active, handle)
    }
}
