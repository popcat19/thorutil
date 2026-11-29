package dev.popcat19.thorutil.launcher

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdDimen

@Composable
fun LauncherCard(epoch: Int) {
    val ctx = LocalContext.current
    var enabled by remember(epoch) { mutableStateOf(Prefs.launcherHome(ctx)) }
    var imeDismiss by remember(epoch) { mutableStateOf(Prefs.launcherImeDismiss(ctx)) }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            Text("Gamepad home screen", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            PmdBadge("WIP")
            PmdBadge(if (enabled) "ON" else "OFF")
        }
        SwitchRow(
            title = "ThorUtil home",
            subtitle = "Bento horizontal strip with clock, media, running tasks, favorites, frequent apps, and inline fuzzy search on both displays.",
            checked = enabled,
        ) { on ->
            enabled = on
            LauncherSwitch.set(ctx, on)
        }
        if (enabled) {
            SwitchRow(
                title = "Close top keyboard from bottom home",
                subtitle = "Tapping or launching on the bottom home sends Back to the top screen when its keyboard is showing.",
                checked = imeDismiss,
            ) {
                imeDismiss = it
                Prefs.setLauncherImeDismiss(ctx, it)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
                PmdButton("Choose home app", onClick = {
                    runCatching {
                        ctx.startActivity(
                            Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                })
                PmdButton("Media access", onClick = { LauncherMedia.openListenerSettings(ctx) })
            }
            Text(
                "D-pad / stick pick cards, A enters card, B pops out to cards, L1/R1 step panes, Y searches, X opens options.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
