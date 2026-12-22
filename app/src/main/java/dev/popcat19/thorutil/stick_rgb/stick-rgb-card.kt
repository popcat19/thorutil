package dev.popcat19.thorutil.stick_rgb

import android.database.ContentObserver
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.NumberSetting
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.PmdActionRow
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdDialog
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PmdTextField
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.pmd.controlNest
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun StickRgbCard(canWrite: Boolean, uiActive: Boolean) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var state by remember(ctx) { mutableStateOf(StickRgbSettings.read(ctx)) }
    var pending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var colorSide by remember { mutableStateOf<StickSide?>(null) }

    DisposableEffect(ctx, uiActive) {
        val resolver = ctx.contentResolver
        fun refresh() {
            state = StickRgbSettings.read(ctx)
            state?.let { StickRgbSettings.rememberActive(ctx, it.mask) }
        }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = refresh()
        }
        if (uiActive) {
            StickRgbSettings.keys.forEach { key ->
                resolver.registerContentObserver(Settings.System.getUriFor(key), false, observer)
            }
            refresh()
        }
        onDispose { if (uiActive) resolver.unregisterContentObserver(observer) }
    }

    fun update(write: () -> Boolean) {
        if (pending || !canWrite) return
        pending = true
        error = false
        scope.launch {
            try {
                val (ok, actual) = withContext(Dispatchers.IO) {
                    val ok = runCatching(write).getOrDefault(false)
                    ok to StickRgbSettings.read(ctx)
                }
                error = !ok
                state = actual
            } finally {
                pending = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        val current = state
        if (current == null) {
            Text("Odin stick LED settings are unavailable.", style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        if (!canWrite) Text("Connect Shizuku or root to edit.", style = MaterialTheme.typography.bodySmall)
        if (error) Text("Could not update Odin's LED settings.", color = LocalPmdPalette.current.base07)
        val editable = canWrite && !pending
        SwitchRow(
            title = "Stick lighting",
            subtitle = "Restores the last active sticks when turned on.",
            checked = current.mask.any,
            enabled = editable,
        ) { enabled -> update { StickRgbSettings.setMaster(ctx, enabled) } }
        StickSide.entries.forEach { side ->
            SwitchRow("${side.label} stick", current.mask.enabled(side), enabled = editable) { enabled ->
                update { StickRgbSettings.setStick(ctx, side, enabled) }
            }
            val color = current.colors.color(side)
            Row(
                modifier = Modifier.fillMaxWidth().controlNest(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
            ) {
                ColorSwatch(color)
                PmdButton("${side.label} color: $color", { colorSide = side }, enabled = editable)
            }
        }
        PmdDivider()
        val savedBrightness = (current.brightness * 100).roundToInt()
        var brightness by remember(current.brightness) { mutableStateOf(savedBrightness) }
        NumberSetting("Brightness for both sticks", brightness.toFloat(), 0f..100f, 1f, 0, "%", enabled = editable) {
            brightness = it.roundToInt()
        }
        PmdActionRow {
            PmdButton("Apply brightness", enabled = editable && brightness != savedBrightness, style = PmdButtonStyle.CTA, onClick = {
                val percent = brightness
                update { StickRgbSettings.setBrightness(ctx, percent) }
            })
        }
    }

    val side = colorSide
    val color = side?.let { state?.colors?.color(it) }
    if (side != null && color != null) {
        StickColorDialog(side, color, onDismiss = { colorSide = null }) { chosen ->
            colorSide = null
            update { StickRgbSettings.setColor(ctx, side, chosen) }
        }
    }
}

private val presets = listOf(
    "Red" to "#FF0000", "Green" to "#00FF00", "Blue" to "#0000FF",
    "Purple" to "#BF00FF", "Teal" to "#2BE0D8", "White" to "#FFFFFF",
)

@Composable
private fun StickColorDialog(side: StickSide, current: String, onDismiss: () -> Unit, onApply: (String) -> Unit) {
    var draft by remember(side) { mutableStateOf(current) }
    val color = StickColors.parse(draft)
    PmdDialog(
        title = "${side.label} stick color",
        onDismissRequest = onDismiss,
        quickActions = listOf(PmdQuickAction(PromptGlyph.START, "Apply", enabled = color != null, style = PmdButtonStyle.CTA) {
            color?.let(onApply)
        }),
        dismissLabel = "Cancel",
    ) {
        presets.chunked(3).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
                line.forEach { (name, hex) ->
                    PmdButton(name, { draft = hex }, Modifier.weight(1f), selected = color?.takeLast(6) == hex.drop(1))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
            ColorSwatch(color)
            PmdTextField(
                draft, { draft = it.take(16) }, Modifier.weight(1f),
                placeholder = "#RRGGBB", isError = color == null, monospace = true,
            )
        }
        if (color == null) Text("Enter 6 or 8 hex digits.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ColorSwatch(hex: String?) {
    val palette = LocalPmdPalette.current
    val rgb = hex?.takeLast(6)?.let { Color(AndroidColor.parseColor("#$it")) } ?: palette.base01
    Box(Modifier.size(22.dp).background(rgb, CircleShape).border(1.dp, palette.base04, CircleShape))
}
