package dev.popcat19.thorutil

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.pmd.LocalPmdAllowFocus
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdTextField
import kotlin.math.roundToInt

// PMD paired slider + numeric input + step pills: flat rail (6dp, borderless) + 4dp x 16dp handle.
@Composable
fun NumberSetting(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    decimals: Int,
    unit: String = "",
    slider: Boolean = true,
    onChange: (Float) -> Unit,
) {
    val p = LocalPmdPalette.current
    fun fmt(v: Float) = if (decimals == 0) v.roundToInt().toString() else "%.${decimals}f".format(v)
    fun snap(v: Float) = (Math.round(v / step) * step).coerceIn(range.start, range.endInclusive)
    var text by remember { mutableStateOf(fmt(value)) }
    LaunchedEffect(value) { if (text.toFloatOrNull() != value) text = fmt(value) }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
        Text(
            if (unit.isEmpty()) label else "$label ($unit)",
            style = MaterialTheme.typography.labelLarge,
            color = p.base04,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
        ) {
            PmdButton("−", onClick = { onChange(snap(value - step)) })
            PmdTextField(
                value = text,
                onValueChange = { t ->
                    text = t
                    t.toFloatOrNull()?.takeIf { it in range }?.let(onChange)
                },
                isError = text.toFloatOrNull()?.let { it !in range } ?: true,
                monospace = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.width(88.dp),
            )
            PmdButton("+", onClick = { onChange(snap(value + step)) })
        }
        if (slider) {
            PmdFlatSlider(
                value = value,
                range = range,
                step = step,
                onValueChange = { onChange(snap(it)) },
            )
        }
    }
}

@Composable
private fun PmdFlatSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val interaction = remember { MutableInteractionSource() }
    val rawFocused by interaction.collectIsFocusedAsState()
    val focused = rawFocused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    val span = (range.endInclusive - range.start).coerceAtLeast(1e-6f)
    val frac = ((value - range.start) / span).coerceIn(0f, 1f)
    val handleColor = when {
        !enabled -> p.base03
        dragging || focused -> p.base07
        hovered -> p.base05
        else -> p.base06
    }
    val fillColor = if (enabled) p.base06 else p.base03
    val frameShape = RoundedCornerShape(PmdDimen.radius0md)
    // PMD editable slider: rail stays borderless in every state; keyboard/gamepad focus puts a 2dp inset base06 ring (8dp radius) on the enclosing row wrapper.
    val frameOutline: Color? = if (enabled && focused && !dragging) p.base06 else null
    val handleW = with(density) { 4.dp.toPx() }
    val usable = (trackWidthPx - handleW).coerceAtLeast(1f)
    val handleX = (frac * usable).roundToInt()

    fun updateAt(x: Float) {
        if (!enabled) return
        val f = ((x - handleW * 0.5f) / usable).coerceIn(0f, 1f)
        onValueChange(range.start + f * span)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
            .clip(frameShape)
            .then(if (frameOutline != null) Modifier.border(PmdDimen.stroke0xs, frameOutline, frameShape) else Modifier)
            .padding(horizontal = PmdDimen.space0sm)
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .focusable(enabled = allowFocus && enabled, interactionSource = interaction)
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
                    else -> false
                }
            }
            .pointerInput(range, enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    updateAt(offset.x)
                    focusManager.clearFocus(force = false)
                }
            }
            .pointerInput(range, enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = {
                        dragging = false
                        focusManager.clearFocus(force = false)
                    },
                    onDragCancel = {
                        dragging = false
                        focusManager.clearFocus(force = false)
                    },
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
