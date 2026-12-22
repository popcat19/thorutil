package dev.popcat19.thorutil.pmd

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Purpose: Show interactive row bounds at rest without adding a second controller stop.
@Composable
internal fun Modifier.controlNest(inset: Dp = PmdSettingsMeasures.rowPadding.dp): Modifier =
    // Mixed rows let children handle taps first. Blank space must not collapse the disclosure.
    pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }.controlSurface(null, inset)

@Composable
internal fun Modifier.controlSurface(outline: Color?, inset: Dp = PmdSettingsMeasures.rowPadding.dp): Modifier {
    val shape = RoundedCornerShape(PmdSettingsMeasures.rowRadius.dp)
    return background(PmdSettingsMeasures.rowOnCard.color(LocalPmdPalette.current), shape)
        .then(if (outline == null) Modifier else Modifier.border(PmdDimen.stroke0xs, outline, shape))
        .padding(inset)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PmdActionRow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().controlNest(),
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
        verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
    ) { content() }
}
