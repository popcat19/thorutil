package dev.popcat19.thorutil.pmd

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import dev.popcat19.thorutil.R

// Purpose: Keep one controller focus stop per paired slider and route its nested actions.

internal enum class SliderLevel { ROW, RAIL, NUMBER }
internal enum class SliderInput { ACTIVATE, BACK, UP, DOWN, LEFT, RIGHT }

internal class SliderNavigation(
    private val back: PmdSubBackRegistry?,
    private val editing: (Boolean) -> Unit,
    private val step: (Int) -> Unit,
) {
    var level by mutableStateOf(SliderLevel.ROW)
        private set
    val open get() = level != SliderLevel.ROW
    var focused by mutableStateOf(false)
        private set
    private val backHandler: () -> Boolean = { handle(SliderInput.BACK) }

    fun focus(active: Boolean) {
        focused = active
        if (!active) close()
    }

    private fun enter(next: SliderLevel) {
        val wasOpen = open
        level = next
        if (open == wasOpen) return
        if (open) back?.push(backHandler) else back?.remove(backHandler)
        editing(open)
    }

    fun close() = enter(SliderLevel.ROW)

    fun handle(input: SliderInput, repeat: Boolean = false): Boolean {
        if (!focused) return false
        when (input) {
            SliderInput.ACTIVATE -> if (!repeat) {
                enter(if (level == SliderLevel.RAIL) SliderLevel.NUMBER else SliderLevel.RAIL)
            }
            SliderInput.BACK -> {
                if (!open) return false
                if (!repeat) enter(if (level == SliderLevel.NUMBER) SliderLevel.RAIL else SliderLevel.ROW)
            }
            else -> {
                if (!open) return false
                val vertical = input == SliderInput.UP || input == SliderInput.DOWN
                if (!vertical || level == SliderLevel.NUMBER) {
                    step(if (input == SliderInput.LEFT || input == SliderInput.DOWN) -1 else 1)
                }
            }
        }
        return true
    }
}

@Composable
internal fun rememberSliderNavigation(onEditingChange: ((Boolean) -> Unit)?, onStep: (Int) -> Unit): SliderNavigation {
    val back = LocalPmdSubBack.current
    val editing by rememberUpdatedState(onEditingChange)
    val step by rememberUpdatedState(onStep)
    return remember(back) { SliderNavigation(back, { editing?.invoke(it) }, { step(it) }) }
}

@Composable
internal fun Modifier.sliderControl(slider: SliderNavigation, enabled: Boolean): Modifier {
    if (!enabled) return this
    DisposableEffect(slider) { onDispose { slider.focus(false) } }
    return cardControl(true, slider) { slider.handle(SliderInput.ACTIVATE) }
        .onFocusChanged { slider.focus(it.isFocused) }
        .onPreviewKeyEvent { event ->
            // A touch-opened text editor is a descendant and owns its own keys.
            if (!slider.focused || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val input = when (event.key) {
                Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.ButtonA -> SliderInput.ACTIVATE
                Key.ButtonB, Key.Escape, Key.Back -> SliderInput.BACK
                Key.DirectionUp -> SliderInput.UP
                Key.DirectionDown -> SliderInput.DOWN
                Key.DirectionLeft -> SliderInput.LEFT
                Key.DirectionRight -> SliderInput.RIGHT
                else -> return@onPreviewKeyEvent false
            }
            slider.handle(input, repeat = event.nativeKeyEvent.repeatCount > 0)
        }
}

@Composable
internal fun SliderPrompts(slider: SliderNavigation, onBack: () -> Unit) {
    val action = when (slider.level) {
        SliderLevel.ROW -> "Open slider"
        SliderLevel.RAIL -> "Edit value"
        SliderLevel.NUMBER -> "Done"
    }
    val back = when (slider.level) {
        SliderLevel.ROW -> "Cards"
        SliderLevel.RAIL -> "Back to slider"
        SliderLevel.NUMBER -> "Back to rail"
    }
    PmdPromptChip(PromptGlyph.A, action, onClick = { slider.handle(SliderInput.ACTIVATE) })
    PmdPromptChip(PromptGlyph.B, back, onClick = onBack)
    if (slider.open) {
        PmdIconButton(painterResource(R.drawable.ic_tabler_minus), "Decrease value",
            onClick = { slider.handle(SliderInput.LEFT) }, focusable = false)
        PmdIconButton(painterResource(R.drawable.ic_tabler_plus), "Increase value",
            onClick = { slider.handle(SliderInput.RIGHT) }, focusable = false)
    }
}
