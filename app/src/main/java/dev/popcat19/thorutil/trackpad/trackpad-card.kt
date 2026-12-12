package dev.popcat19.thorutil.trackpad

import android.hardware.display.DisplayManager
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.NumberSetting
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.pmd.LocalPmdPalette
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdCardHeader
import dev.popcat19.thorutil.pmd.PmdDimen
import dev.popcat19.thorutil.pmd.PmdDivider
import dev.popcat19.thorutil.pmd.PmdSegmentedRow
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrackpadCard(epoch: Int, onShortcutChange: () -> Unit) {
    val ctx = LocalContext.current
    val palette = LocalPmdPalette.current
    val active = TrackpadSession.active
    val starting = TrackpadSession.starting
    val body = MaterialTheme.typography.bodySmall
    var shortcut by remember(ctx, epoch) { mutableStateOf(Prefs.aynTrackpadShortcut(ctx)) }
    var opacity by remember(ctx, epoch) { mutableIntStateOf(Prefs.trackpadAltOpacity(ctx)) }
    var sensitivity by remember(ctx, epoch) { mutableIntStateOf(Prefs.trackpadSensitivity(ctx)) }
    var mirror by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimMirror(ctx)) }
    var keys by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimKeys(ctx)) }
    var triggers by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimTriggers(ctx)) }
    var tapMode by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimTapMode(ctx)) }
    var geometry by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimGeometry(ctx)) }
    val defaults = remember { AimGeometry() }
    var previousGeometry by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimUndo(ctx)) }
    val canStart = !active && !starting
    val undo = remember(ctx, canStart, tapMode) { AimGeometryUndo() }

    fun saveGeometry(value: AimGeometry) {
        geometry = value
        Prefs.setTrackpadAimGeometry(ctx, value, previousGeometry)
    }

    fun editGeometry(value: AimGeometry) {
        if (geometry == value) return
        if (undo.recordChange()) previousGeometry = geometry
        saveGeometry(value)
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        PmdCardHeader("Trackpad")
        PmdButton(
            text = when {
                active -> "Return to passthrough"
                starting -> "Starting trackpad…"
                else -> "Start trackpad"
            },
            style = PmdButtonStyle.CTA,
            enabled = !starting,
            onClick = { if (active) TrackpadSession.stop() else TrackpadSession.start(ctx, palette) },
        )
        TrackpadSession.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = body) }
        Text("Swipe to move. Tap with one, two, or three fingers for left, right, or middle click. Tap, then touch and hold to drag. A bottom-right tap also right-clicks. Swipe with two fingers to scroll. Tap with four fingers for passthrough.", style = body)

        SwitchRow(
            title = "AYN + L3 shortcut",
            subtitle = "Hold AYN and press L3 once for Trackpad or twice for Absolute aim. Press L3 once while either mode is active to return to passthrough.",
            checked = shortcut,
        ) {
            Prefs.setAynTrackpadShortcut(ctx, it)
            shortcut = it
            onShortcutChange()
        }

        if (canStart) {
            PmdDivider()
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
            ) {
                PmdButton("Start standard pointer", onClick = { TrackpadSession.start(ctx, palette, flat = false) })
                PmdButton("Start absolute aim", onClick = { TrackpadSession.startAbsolute(ctx, palette) })
            }
            Text("Standard pointer uses Android’s system cursor. Absolute aim uses a square playfield with separate controls for tapping.", style = body)
        }

        PmdDivider()
        NumberSetting("Pointer sensitivity", sensitivity.toFloat(), 25f..300f, 5f, 0, "%", inlineRail = true) {
            sensitivity = it.roundToInt()
            Prefs.setTrackpadSensitivity(ctx, sensitivity)
        }
        NumberSetting("Starting opacity", opacity.toFloat(), 0f..100f, 1f, 0, "%", inlineRail = true) {
            val percent = it.roundToInt()
            if (percent != opacity) {
                opacity = percent
                Prefs.setTrackpadAltOpacity(ctx, percent)
            }
        }
        Text("At 0%, the invisible pad still receives touch. Passthrough hands the bottom screen back to apps and the pinned keyboard.", style = body)

        if (canStart) {
            PmdDivider()
            PmdCardHeader("Absolute aim")
            PmdSegmentedRow(AimTapMode.entries.map { it.label }, tapMode.ordinal, onSelect = {
                tapMode = AimTapMode.entries[it]
                Prefs.setTrackpadAimTapMode(ctx, tapMode)
            })
            Text(when (tapMode) {
                AimTapMode.KEYBOARD -> "Aim in the square. In the strip below it, the first finger holds Z and the second holds X."
                AimTapMode.TOUCHSCREEN -> "Aim in the square. The strip below it adds up to two stationary contacts in the touchscreen target."
                AimTapMode.BUTTONS -> "Use a controller or keyboard to hit notes."
            }, style = body)
            Text("Tap with four fingers on the aim surface to return to passthrough.", style = body)
            Text("Aim rotation", style = body)
            PmdSegmentedRow(AimRotation.entries.map { "${it.degrees}°" }, geometry.rotation.ordinal, onSelect = {
                undo.checkpoint()
                editGeometry(geometry.copy(rotation = AimRotation.entries[it]))
            })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
                PmdButton("Reset aim layout", enabled = geometry != defaults, onClick = {
                    previousGeometry = geometry
                    undo.checkpoint()
                    saveGeometry(defaults)
                })
                PmdButton("Undo", enabled = previousGeometry != null && previousGeometry != geometry, onClick = {
                    previousGeometry?.let { previous ->
                        previousGeometry = null
                        undo.checkpoint()
                        saveGeometry(previous)
                    }
                })
            }
            val buttonsOnly = tapMode == AimTapMode.BUTTONS
            Text("Bottom-screen aim area", style = body)
            AimRegionPreview(AynActions.BOTTOM) { width, height ->
                val layout = AbsoluteAimMap.bottomLayout(width, height, geometry.bottom(tapMode), buttonsOnly)
                layout.aim to layout.taps
            }
            AimRegionSettings(
                "Bottom aim", geometry.bottom(tapMode), square = !buttonsOnly,
                maxWidth = if (buttonsOnly) 100f else 80f, onEditing = undo::editingChanged,
            ) { update ->
                if (buttonsOnly) editGeometry(geometry.copy(bottomButtons = update(geometry.bottomButtons)))
                else editGeometry(geometry.copy(bottomSquare = update(geometry.bottomSquare)))
            }
            Text("Top-screen regions", style = body)
            AimRegionPreview(AynActions.TOP) { width, height ->
                val tap = geometry.tapTarget.rectangle(width, height).takeIf { tapMode == AimTapMode.TOUCHSCREEN }
                geometry.playfield.square(width, height) to tap
            }
            AimRegionSettings("Playfield", geometry.playfield, square = true, onEditing = undo::editingChanged) {
                editGeometry(geometry.copy(playfield = it(geometry.playfield)))
            }
            if (tapMode == AimTapMode.TOUCHSCREEN) {
                AimRegionSettings("Touchscreen target", geometry.tapTarget, square = false, onEditing = undo::editingChanged) {
                    editGeometry(geometry.copy(tapTarget = it(geometry.tapTarget)))
                }
            }
            SwitchRow("Mirror top-screen playfield", mirror, subtitle = "Shows a live preview after Android screen capture consent.") {
                mirror = it
                Prefs.setTrackpadAimMirror(ctx, it)
            }
            val buttonOptions = AimKeys.entries.filter { it.forMode(tapMode) == it }
            val buttonLabels = buttonOptions.map { it.label }
            Text("Shoulders (L1 / R1)", style = body)
            PmdSegmentedRow(buttonLabels, buttonOptions.indexOf(keys.forMode(tapMode)), onSelect = {
                keys = buttonOptions[it]
                Prefs.setTrackpadAimKeys(ctx, keys)
            })
            Text("Triggers (L2 / R2)", style = body)
            PmdSegmentedRow(buttonLabels, buttonOptions.indexOf(triggers.forMode(tapMode)), onSelect = {
                triggers = buttonOptions[it]
                Prefs.setTrackpadAimTriggers(ctx, triggers)
            })
        }
    }
}

@Composable
private fun AimRegionSettings(
    label: String,
    value: AbsoluteAimMap.Placement,
    square: Boolean,
    maxWidth: Float = 100f,
    onEditing: (String, Boolean) -> Unit,
    onChange: ((AbsoluteAimMap.Placement) -> AbsoluteAimMap.Placement) -> Unit,
) {
    @Composable
    fun field(name: String, current: Int, range: ClosedFloatingPointRange<Float>, update: AbsoluteAimMap.Placement.(Int) -> AbsoluteAimMap.Placement) {
        val title = "$label $name"
        NumberSetting(title, current.toFloat(), range, 1f, 0, "%", inlineRail = true,
            onEditingChange = { onEditing(title, it) }) { input ->
            onChange { it.update(input.roundToInt()) }
        }
    }
    field(if (square) "size" else "width", value.width, 5f..maxWidth) {
        copy(width = it, height = if (square) it else height)
    }
    if (!square) field("height", value.height, 5f..100f) { copy(height = it) }
    field("horizontal position", value.x, 0f..100f) { copy(x = it) }
    field("vertical position", value.y, 0f..100f) { copy(y = it) }
}

@Composable
private fun AimRegionPreview(displayId: Int, regions: (Int, Int) -> Pair<AbsoluteAimMap.Region, AbsoluteAimMap.Region?>) {
    val ctx = LocalContext.current
    val palette = LocalPmdPalette.current
    val display = ctx.getSystemService(DisplayManager::class.java).getDisplay(displayId) ?: return
    val bounds = ctx.createDisplayContext(display).getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
    val width = bounds.width()
    val height = bounds.height()
    if (width <= 0 || height <= 1) return
    val (aimRegion, tapRegion) = regions(width, height)
    val aimColor = Color(palette.base05Argb)
    val tapColor = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().aspectRatio(width.toFloat() / height)) {
        drawRect(Color(palette.base00Argb))
        fun region(rect: AbsoluteAimMap.Region, color: Color) {
            val origin = Offset(rect.left * size.width / width, rect.top * size.height / height)
            val extent = Size(rect.width * size.width / width, rect.height * size.height / height)
            drawRect(color.copy(alpha = 0.22f), origin, extent)
            drawRect(color, origin, extent, style = Stroke(width = 1.dp.toPx()))
        }
        region(aimRegion, aimColor)
        if (tapRegion != null) region(tapRegion, tapColor)
    }
}
