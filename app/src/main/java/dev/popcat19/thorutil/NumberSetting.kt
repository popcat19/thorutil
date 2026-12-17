package dev.popcat19.thorutil

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.pmd.LocalPmdAllowFocus
import dev.popcat19.thorutil.pmd.PmdAtomTokens
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.LocalPmdSubBack
import dev.popcat19.thorutil.pmd.PmdControlCorners
import dev.popcat19.thorutil.pmd.PmdIconButton
import dev.popcat19.thorutil.pmd.PmdTextField
import dev.popcat19.thorutil.pmd.cardControl
import dev.popcat19.thorutil.pmd.pmdRailFractionAt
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
    inlineRail: Boolean = false,
    onEditingChange: ((Boolean) -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val spokenLabel = if (unit.isEmpty()) label else "$label ($unit)"
    fun fmt(v: Float) = if (decimals == 0) v.roundToInt().toString() else "%.${decimals}f".format(v)
    fun snap(v: Float) = (Math.round(v / step) * step).coerceIn(range.start, range.endInclusive)
    var text by remember { mutableStateOf(fmt(value)) }
    LaunchedEffect(value) { if (text.toFloatOrNull() != value) text = fmt(value) }

    val invalid = text.toFloatOrNull()?.let { it !in range } ?: true

    val standaloneField = inlineRail && slider
    val clusterRequester = remember { FocusRequester() }
    val railRequester = remember { FocusRequester() }
    val clusterInteraction = remember { MutableInteractionSource() }
    val clusterRawFocused by clusterInteraction.collectIsFocusedAsState()
    var fieldEditing by remember { mutableStateOf(false) }
    var editSignal by remember { mutableIntStateOf(0) }
    var restoreClusterSignal by remember { mutableIntStateOf(0) }
    val clusterFocused = clusterRawFocused && allowFocus && enabled && !fieldEditing
    val clusterShape = RoundedCornerShape(PmdAtomTokens.stencilRadius.dp)

    LaunchedEffect(restoreClusterSignal) {
        if (restoreClusterSignal > 0 && allowFocus && enabled && !fieldEditing) {
            withFrameNanos {}
            if (allowFocus && enabled && !fieldEditing) {
                runCatching { clusterRequester.requestFocus() }
            }
        }
    }

    val clusterFocusMod = if (!standaloneField && allowFocus && enabled && !fieldEditing) {
        Modifier
            .cardControl(true) { editSignal++ }
            .focusRequester(clusterRequester)
            .focusProperties {
                canFocus = true
                if (slider) down = railRequester
            }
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

    val decShape = PmdAtomTokens.joinedLeft.shape()
    val incShape = PmdAtomTokens.joinedRight.shape()

    val editor: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .then(if (clusterFocused) Modifier.border(PmdAtomTokens.stroke.dp, p.base06, clusterShape) else Modifier)
                .then(clusterFocusMod)
                .then(if (!standaloneField) Modifier.padding(PmdAtomTokens.spacingCompact.dp) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdAtomTokens.spacingCompact.dp),
        ) {
            if (!standaloneField) {
                PmdIconButton(
                    painter = painterResource(R.drawable.ic_tabler_minus),
                    contentDescription = "Decrease $label",
                    enabled = enabled,
                    focusable = false,
                    shape = decShape,
                    onClick = { onChange(snap(value - step)) },
                )
            }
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
                focusableShell = standaloneField,
                editSignal = editSignal,
                onEditingChange = { nowEditing, restoreParentFocus ->
                    val wasEditing = fieldEditing
                    fieldEditing = nowEditing
                    if (wasEditing != nowEditing) onEditingChange?.invoke(nowEditing)
                    if (!nowEditing && (standaloneField || wasEditing)) {
                        text = fmt(value)
                        if (!standaloneField && restoreParentFocus && allowFocus) restoreClusterSignal++
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.widthIn(min = PmdAtomTokens.fieldMinWidth.dp, max = 96.dp).semantics {
                    contentDescription = spokenLabel
                    if (invalid) error("Enter a number between ${fmt(range.start)} and ${fmt(range.endInclusive)}")
                },
            )
            if (!standaloneField) {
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
    }
    val caption: @Composable (Modifier) -> Unit = { modifier ->
        Text(spokenLabel, modifier = modifier, style = MaterialTheme.typography.labelLarge, color = if (enabled) p.base05 else p.base03)
    }
    if (slider) {
        PmdFlatSlider(
            value, range, step,
            enabled = enabled,
            semanticsLabel = spokenLabel,
            activateBeforeStepping = standaloneField,
            onEditingChange = onEditingChange,
            frame = { outline, rail ->
                Column(
                    modifier = Modifier.fillMaxWidth().sliderOutline(outline).padding(PmdAtomTokens.spacingCompact.dp),
                    verticalArrangement = Arrangement.spacedBy(PmdAtomTokens.spacingCompact.dp),
                ) {
                    caption(Modifier)
                    val railFocus = if (standaloneField) Modifier else Modifier
                        .focusRequester(railRequester)
                        .focusProperties { if (!fieldEditing) up = clusterRequester }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (!standaloneField && maxWidth < 256.dp) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.End,
                            ) {
                                editor()
                                rail(railFocus)
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(PmdAtomTokens.spacingPair.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                rail(Modifier.weight(1f).then(railFocus))
                                editor()
                            }
                        }
                    }
                }
            },
        ) { onChange(snap(it)) }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            caption(Modifier.weight(1f).padding(start = PmdAtomTokens.spacingCompact.dp, end = PmdAtomTokens.spacingPair.dp))
            editor()
        }
    }
}

private fun Modifier.sliderOutline(outline: Color?): Modifier = if (outline == null) this else border(
    PmdAtomTokens.stroke.dp, outline, RoundedCornerShape(PmdAtomTokens.stencilRadius.dp),
)

@Composable
private fun PmdFlatSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    enabled: Boolean = true,
    semanticsLabel: String,
    activateBeforeStepping: Boolean,
    onEditingChange: ((Boolean) -> Unit)?,
    frame: @Composable (Color?, @Composable (Modifier) -> Unit) -> Unit,
    onValueChange: (Float) -> Unit,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val subBack = LocalPmdSubBack.current
    val density = LocalDensity.current
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnEditingChange by rememberUpdatedState(onEditingChange)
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
    val paint = resolvePmdSliderArgb(
        p, enabled, hovered, focused, adjusting && !activateBeforeStepping, dragging || pointerPressed,
    )
    val frameOutline = paint.rowRing?.let { Color(it) }
    val latestHandleW by rememberUpdatedState(with(density) { PmdAtomTokens.railKnob.dp.toPx() })
    val steps = ((range.endInclusive - range.start) / step).roundToInt().minus(1).coerceAtLeast(0)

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
        val f = pmdRailFractionAt(trackWidthPx, latestHandleW, x) ?: return
        latestOnValueChange(latestRange.start + f * curSpan)
    }

    val rail: @Composable (Modifier) -> Unit = { modifier ->
        Box(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = PmdAtomTokens.actionHeight.dp)
                .semantics {
                    contentDescription = semanticsLabel
                    progressBarRangeInfo = ProgressBarRangeInfo(value, range, steps)
                    if (enabled) {
                        setProgress { target ->
                            latestOnValueChange(target.coerceIn(range))
                            true
                        }
                    } else {
                        disabled()
                    }
                }
                .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .cardControl(allowFocus && enabled) { adjusting = !adjusting }
                .focusProperties { canFocus = allowFocus && enabled }
                .onPreviewKeyEvent { ev ->
                    if (!enabled || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.DirectionLeft -> {
                            if (activateBeforeStepping && !adjusting) return@onPreviewKeyEvent false
                            onValueChange(value - step)
                            true
                        }
                        Key.DirectionRight -> {
                            if (activateBeforeStepping && !adjusting) return@onPreviewKeyEvent false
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
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures(
                        onPress = {
                            pointerPressed = true
                            try {
                                tryAwaitRelease()
                            } finally {
                                pointerPressed = false
                            }
                        },
                        onTap = { updateAt(it.x) },
                    )
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    fun finishDrag() {
                        if (dragging) {
                            dragging = false
                            latestOnEditingChange?.invoke(false)
                        }
                    }
                    try {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                dragging = true
                                latestOnEditingChange?.invoke(true)
                            },
                            onDragEnd = ::finishDrag,
                            onDragCancel = ::finishDrag,
                        ) { change, _ ->
                            change.consume()
                            updateAt(change.position.x)
                        }
                    } finally {
                        finishDrag()
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            PmdRail(frac, Color(paint.active), PmdAtomTokens.railTrack.color(p))
        }
    }
    frame(frameOutline, rail)
}

@Composable
private fun PmdRail(fraction: Float, active: Color, track: Color) {
    fun PmdControlCorners.railShape(): RoundedCornerShape {
        val radiusLimit = PmdAtomTokens.railBar / 2
        fun radius(value: Int) = minOf(value, radiusLimit).dp
        return RoundedCornerShape(radius(topLeft), radius(topRight), radius(bottomRight), radius(bottomLeft))
    }
    val leading = PmdAtomTokens.railLeading.railShape()
    val trailing = PmdAtomTokens.railTrailing.railShape()
    val handle = RoundedCornerShape(PmdAtomTokens.railOuter.dp)
    Canvas(Modifier.fillMaxWidth().height(PmdAtomTokens.railHeight.dp)) {
        val knob = PmdAtomTokens.railKnob.dp.toPx().coerceAtMost(size.width)
        val bar = PmdAtomTokens.railBar.dp.toPx()
        val segments = pmdRailSegments(size.width, knob, PmdAtomTokens.railGap.dp.toPx(), fraction)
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
