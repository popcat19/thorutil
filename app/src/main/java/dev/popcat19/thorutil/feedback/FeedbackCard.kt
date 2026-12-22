package dev.popcat19.thorutil.feedback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdPillToggle
import dev.popcat19.thorutil.pmd.controlNest

@Composable
fun FeedbackCard(epoch: Int = 0) {
    val ctx = LocalContext.current
    var invert by remember(epoch) { mutableStateOf(Feedback.inverted(ctx)) }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        Row(Modifier.padding(horizontal = PmdDimen.space0md), verticalAlignment = Alignment.CenterVertically) {
            Text("", Modifier.weight(1f))
            Text("Toast", Modifier.width(56.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
            Text("Haptic", Modifier.width(56.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
        }
        FeedbackType.entries.forEach { t ->
            var toast by remember(epoch) { mutableStateOf(Feedback.toastOn(ctx, t)) }
            var haptic by remember(epoch) { mutableStateOf(Feedback.hapticOn(ctx, t)) }
            Row(Modifier.fillMaxWidth().controlNest(inset = PmdDimen.space0md), verticalAlignment = Alignment.CenterVertically) {
                Text(t.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) {
                    PmdPillToggle(checked = toast, label = "${t.label} toast", onCheckedChange = { toast = it; Feedback.setToast(ctx, t, it) })
                }
                Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) {
                    PmdPillToggle(checked = haptic, label = "${t.label} haptic feedback", onCheckedChange = { haptic = it; Feedback.setHaptic(ctx, t, it) })
                }
            }
        }
        PmdDivider()
        SwitchRow(
            title = "Invert bip and brt",
            subtitle = if (invert) "Brt: on, top, Auto. Bip: off, bottom, actions"
            else "Bip: on, top, Auto. Brt: off, bottom, actions",
            checked = invert,
        ) {
            invert = it
            Feedback.setInverted(ctx, it)
            Feedback.buzz(ctx, Feedback.hapticFor(ctx, true))
        }
    }
}
