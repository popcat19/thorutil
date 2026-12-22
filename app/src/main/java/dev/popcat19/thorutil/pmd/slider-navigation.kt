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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import dev.popcat19.thorutil.R

// Purpose: Keep one controller focus stop per paired slider and route its nested actions.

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
        when (val effect = level.transitions.getValue(input)) {
            RailEffect.PARENT, RailEffect.BROWSE -> return false
            RailEffect.STAY -> Unit
            RailEffect.DECREASE -> step(-1)
            RailEffect.INCREASE -> step(1)
            RailEffect.ROW, RailEffect.RAIL, RailEffect.NUMBER -> if (!repeat) enter(SliderLevel.valueOf(effect.name))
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
            val code = event.nativeKeyEvent.keyCode
            val input = when (Stratified.intent(code)) {
                NavIntent.ACTIVATE -> SliderInput.ACTIVATE
                NavIntent.BACK -> SliderInput.BACK
                else -> Stratified.direction(code)?.let { SliderInput.valueOf(it.name) } ?: return@onPreviewKeyEvent false
            }
            slider.handle(input, repeat = event.nativeKeyEvent.repeatCount > 0)
        }
}

@Composable
internal fun SliderPrompts(slider: SliderNavigation, onActivate: () -> Unit, onBack: () -> Unit) {
    val scope = slider.level.scope
    PmdPromptChip(Stratified.glyph(NavIntent.ACTIVATE), scope.activate.label, style = PmdButtonStyle.CTA, onClick = onActivate)
    PmdPromptChip(Stratified.glyph(NavIntent.BACK), scope.back.label, onClick = onBack)
    if (slider.open) {
        PmdIconButton(painterResource(R.drawable.ic_tabler_minus), "Decrease value",
            onClick = { slider.handle(SliderInput.LEFT) }, focusable = false)
        PmdIconButton(painterResource(R.drawable.ic_tabler_plus), "Increase value",
            onClick = { slider.handle(SliderInput.RIGHT) }, focusable = false)
    }
}
