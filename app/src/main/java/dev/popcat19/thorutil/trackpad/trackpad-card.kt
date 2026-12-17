package dev.popcat19.thorutil.trackpad

import android.hardware.Sensor
import android.hardware.SensorManager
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
import androidx.compose.ui.graphics.drawscope.rotate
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
import dev.popcat19.thorutil.pmd.PmdTextField
import kotlin.math.roundToInt

// Purpose: Configure and start relative Trackpad or Absolute aim from Controls.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrackpadCard(epoch: Int) {
    val ctx = LocalContext.current
    val palette = LocalPmdPalette.current
    val active = TrackpadSession.active
    val starting = TrackpadSession.starting
    val body = MaterialTheme.typography.bodySmall
    var mouseButtons by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadMouseButtons(ctx)) }
    var mouseSticks by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadMouseSticks(ctx)) }
    var hid by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadHid(ctx)) }
    var topPad by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadTopPad(ctx)) }
    var naturalScroll by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadNaturalScroll(ctx)) }
    var startTopTouch by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadStartTopTouch(ctx)) }
    var opacity by remember(ctx, epoch) { mutableIntStateOf(Prefs.trackpadAltOpacity(ctx)) }
    var sensitivity by remember(ctx, epoch) { mutableIntStateOf(Prefs.trackpadSensitivity(ctx)) }
    var mirror by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimMirror(ctx)) }
    var gyro by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimGyro(ctx)) }
    var leftHanded by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimLeftHanded(ctx)) }
    var buttonTaps by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimButtonTaps(ctx)) }
    var dualAim by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimDual(ctx)) }
    var fullScreenAim by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimFullscreen(ctx)) }
    val hasGyro = remember(ctx) {
        ctx.getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null
    }
    var keys by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimKeys(ctx)) }
    var triggers by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimTriggers(ctx)) }
    var tapMode by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimTapMode(ctx)) }
    var geometry by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimGeometry(ctx)) }
    val defaults = remember { AimGeometry() }
    val layout = geometry.forHand(leftHanded)
    var previousGeometry by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadAimUndo(ctx)) }
    var roleOverrides by remember(ctx, epoch) { mutableStateOf(emptyMap<String, AimInputRole>()) }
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
        PmdCardHeader("Trackpad controls")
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
            title = "HID keyboard",
            subtitle = "Open the current keyboard on the lower screen. Tap IME to hide or reopen it. Hold Ctrl, Shift, Alt or Space while dragging. Pin the IME to the bottom screen.",
            checked = hid,
            enabled = canStart,
        ) {
            hid = it
            Prefs.setTrackpadHid(ctx, it)
        }
        if (hid && canStart) SoftkeyEditor(epoch)
        SwitchRow(
            title = "Top trackpad",
            subtitle = "Use the whole upper touchscreen for relative gestures while typing below. Direct touch returns on exit. Applies to relative Trackpad only.",
            checked = topPad,
            enabled = canStart,
        ) {
            topPad = it
            Prefs.setTrackpadTopPad(ctx, it)
        }
        SwitchRow(
            title = "Natural scroll",
            subtitle = "Reverse vertical two-finger scrolling on both trackpads. Horizontal panning and right-stick scrolling stay unchanged.",
            checked = naturalScroll,
        ) {
            naturalScroll = it
            Prefs.setTrackpadNaturalScroll(ctx, it)
        }
        SwitchRow(
            title = "Start toggles top touch",
            subtitle = "During Trackpad, press Start to block or restore physical touch on the top screen. Requires accessibility.",
            checked = startTopTouch && !topPad,
            enabled = canStart && !topPad,
        ) {
            startTopTouch = it
            Prefs.setTrackpadStartTopTouch(ctx, it)
        }

        SwitchRow(
            title = "Inherit Mouse Emu buttons",
            subtitle = "A/X/R3 click, B goes Back, and Y goes Forward. Requires accessibility. Applies when starting a mouse-based Trackpad session.",
            checked = mouseButtons || mouseSticks,
            enabled = canStart && !mouseSticks,
        ) {
            mouseButtons = it
            Prefs.setTrackpadMouseButtons(ctx, it)
        }
        SwitchRow(
            title = "Full Mouse Emu controls",
            subtitle = "Use the left stick to move, the right stick to scroll, and the inherited mouse buttons. For mouse-based Trackpad modes with accessibility enabled and Mouse Emu off.",
            checked = mouseSticks,
            enabled = canStart,
        ) {
            mouseSticks = it
            Prefs.setTrackpadMouseSticks(ctx, it)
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
            Text("Start trackpad uses flat movement on both screens with accessibility enabled. Standard pointer uses Android’s system cursor. Absolute aim maps the foreground area to the top-screen playfield.", style = body)
        }

        PmdDivider()
        NumberSetting("Pointer sensitivity", sensitivity.toFloat(), 25f..300f, 5f, 0, "%", enabled = canStart, inlineRail = true) {
            sensitivity = it.roundToInt()
            Prefs.setTrackpadSensitivity(ctx, sensitivity)
        }
        NumberSetting("Starting opacity", opacity.toFloat(), 0f..100f, 1f, 0, "%", enabled = canStart, inlineRail = true) {
            val percent = it.roundToInt()
            if (percent != opacity) {
                opacity = percent
                Prefs.setTrackpadAltOpacity(ctx, percent)
            }
        }
        Text("At 0%, the invisible pad still receives touch. Passthrough hands the bottom screen back to apps and the pinned keyboard.", style = body)

        run {
            PmdDivider()
            PmdCardHeader("Absolute aim")
            PmdSegmentedRow(AimTapMode.entries.map { it.label }, tapMode.ordinal, enabled = canStart, onSelect = {
                tapMode = AimTapMode.entries[it]
                Prefs.setTrackpadAimTapMode(ctx, tapMode)
            })
            Text(when (tapMode) {
                AimTapMode.KEYBOARD -> "Tap outside the aim area to alternate Z and X. The first finger holds Z and the second holds X."
                AimTapMode.TOUCHSCREEN -> "Tap outside the aim area to place up to two contacts in the touchscreen target."
                AimTapMode.BUTTONS -> "Use a controller or keyboard to hit notes."
            }, style = body)
            Text("Tap the lower screen with four fingers to return to passthrough.", style = body)
            SwitchRow("Left-handed mode", leftHanded, subtitle = "Swap shoulder and trigger sides and mirror the aim layout.") {
                leftHanded = it
                Prefs.setTrackpadAimLeftHanded(ctx, it)
                TrackpadSession.refreshAimConfig(ctx)
            }
            SwitchRow(
                "Full-screen aim", fullScreenAim,
                subtitle = if (active) "Restart Trackpad to change aim topology." else "Use the whole bottom screen for aim and disable tap-margin output.",
                enabled = canStart && !dualAim,
            ) {
                fullScreenAim = it
                Prefs.setTrackpadAimFullscreen(ctx, it)
                TrackpadSession.refreshAimConfig(ctx)
            }
            SwitchRow(
                "Dual aim", dualAim,
                subtitle = if (active) "Restart Trackpad to change aim topology." else "Use a separate area for each thumb and blend their movement when both are down.",
                enabled = canStart,
            ) {
                dualAim = it
                Prefs.setTrackpadAimDual(ctx, it)
                TrackpadSession.refreshAimConfig(ctx)
            }
            val rotationLabel = if (dualAim) "Primary aim rotation" else "Aim area rotation"
            NumberSetting(rotationLabel, layout.rotation.clockwiseDegrees.toFloat(), 0f..359f, 1f, 0, "°", inlineRail = true,
                onEditingChange = { undo.editingChanged(rotationLabel, it) },
            ) {
                editGeometry(layout.copy(rotation = AimRotation((360 - it.roundToInt()) % 360)).forHand(leftHanded))
            }
            SwitchRow(
                "Gyro aim (experimental)", gyro,
                subtitle = when {
                    !hasGyro -> "This device has no gyroscope."
                    active -> "Restart Trackpad to change gyro aim."
                    tapMode == AimTapMode.TOUCHSCREEN -> "Tilt to refine aim during touch. After lifting, tilt moves only the cursor preview."
                    else -> "Tilt to adjust the cursor during or after aiming. A new aim touch resets the offset."
                },
                enabled = hasGyro && canStart,
            ) {
                gyro = it
                Prefs.setTrackpadAimGyro(ctx, it)
            }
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
            Text(if (dualAim) "Bottom-screen aim areas" else "Bottom-screen aim area", style = body)
            val topDisplay = ctx.getSystemService(DisplayManager::class.java).getDisplay(AynActions.TOP)
            val topBounds = topDisplay?.let {
                ctx.createDisplayContext(it).getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            }
            val playfieldAspect = topBounds?.let {
                layout.playfield.width.toFloat() * it.width() /
                    (layout.playfield.height * it.height()).coerceAtLeast(1)
            } ?: 1f
            val bottomDisplay = ctx.getSystemService(DisplayManager::class.java).getDisplay(AynActions.BOTTOM)
            val bottomBounds = bottomDisplay?.let {
                ctx.createDisplayContext(it).getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            }
            val bottomWidth = bottomBounds?.width()?.coerceAtLeast(1) ?: 1
            val bottomHeight = bottomBounds?.height()?.coerceAtLeast(1) ?: 1
            AimRegionPreview(AynActions.BOTTOM, tapsBehind = true) { width, height ->
                (if (fullScreenAim && !dualAim) {
                    listOf(AbsoluteAimMap.AimArea(AbsoluteAimMap.Region(0, 0, width, height), AimRotation()))
                } else layout.bottomAreas(width, height, tapMode, dualAim, leftHanded, playfieldAspect)) to
                    AbsoluteAimMap.Region(0, 0, width, height).takeUnless { buttonsOnly || fullScreenAim && !dualAim }
            }
            AimRegionSettings(
                if (dualAim) "Primary aim" else "Bottom aim", layout.bottom(tapMode),
                square = false, aspectRatioLocked = !buttonsOnly, baseWidth = bottomWidth, baseHeight = bottomHeight, sizeUsesShortSide = !buttonsOnly, aspectRatio = playfieldAspect, onEditing = undo::editingChanged,
            ) { update ->
                val updated = if (buttonsOnly) layout.copy(bottomButtons = update(layout.bottomButtons))
                else layout.copy(bottomSquare = update(layout.bottomSquare))
                editGeometry(updated.forHand(leftHanded))
            }
            if (dualAim) {
                SwitchRow(
                    "Invert second area rotation", layout.invertSecondRotation,
                    subtitle = "Use the opposite of the primary angle for the second area.",
                ) { editGeometry(layout.copy(invertSecondRotation = it).forHand(leftHanded)) }
                if (!layout.invertSecondRotation) {
                    NumberSetting(
                        "Second aim rotation", layout.secondRotation.clockwiseDegrees.toFloat(),
                        0f..359f, 1f, 0, "°", inlineRail = true,
                        onEditingChange = { undo.editingChanged("Second aim rotation", it) },
                    ) {
                        editGeometry(layout.copy(secondRotation = AimRotation((360 - it.roundToInt()) % 360)).forHand(leftHanded))
                    }
                }
                AimRegionSettings(
                    "Second aim", layout.secondBottom(tapMode), square = false,
                    aspectRatioLocked = !buttonsOnly, baseWidth = bottomWidth, baseHeight = bottomHeight,
                    sizeUsesShortSide = !buttonsOnly, aspectRatio = playfieldAspect, onEditing = undo::editingChanged,
                ) { update ->
                    val updated = if (buttonsOnly) layout.copy(secondButtons = update(layout.secondButtons))
                    else layout.copy(secondSquare = update(layout.secondSquare))
                    editGeometry(updated.forHand(leftHanded))
                }
            }
            Text("Top-screen regions", style = body)
            AimRegionPreview(AynActions.TOP) { width, height ->
                val tap = layout.tapTarget.rectangle(width, height).takeIf { tapMode == AimTapMode.TOUCHSCREEN }
                listOf(AbsoluteAimMap.AimArea(layout.playfield.rectangle(width, height), AimRotation())) to tap
            }
            Text(if (fullScreenAim && !dualAim) "Full-screen aim uses the whole bottom display." else "Aim-pad shape follows the Playfield width-to-height ratio.", style = body)
            AimRegionSettings("Playfield", layout.playfield, square = false, baseWidth = topBounds?.width() ?: 1, baseHeight = topBounds?.height() ?: 1, onEditing = undo::editingChanged) {
                editGeometry(layout.copy(playfield = it(layout.playfield)).forHand(leftHanded))
            }
            if (tapMode == AimTapMode.TOUCHSCREEN) {
                AimRegionSettings("Touchscreen target", layout.tapTarget, square = false, baseWidth = topBounds?.width() ?: 1, baseHeight = topBounds?.height() ?: 1, onEditing = undo::editingChanged) {
                    editGeometry(layout.copy(tapTarget = it(layout.tapTarget)).forHand(leftHanded))
                }
            }
            SwitchRow(
                "Mirror top-screen playfield", mirror,
                subtitle = if (active) "Restart Trackpad to change screen capture." else "Shows a live preview after Android screen capture consent.",
                enabled = canStart,
            ) {
                mirror = it
                Prefs.setTrackpadAimMirror(ctx, it)
            }
            Text("Controller inputs", style = body)
            val roleControls = listOf(
                Triple("L1", Prefs.TRACKPAD_AIM_L1_ROLE, if (leftHanded) AimInputRole.DISABLED else AimInputRole.AIM),
                Triple("R1", Prefs.TRACKPAD_AIM_R1_ROLE, if (leftHanded) AimInputRole.AIM else AimInputRole.DISABLED),
                Triple("L2", Prefs.TRACKPAD_AIM_L2_ROLE, if (leftHanded) AimInputRole.DISABLED else AimInputRole.TAP),
                Triple("R2", Prefs.TRACKPAD_AIM_R2_ROLE, if (leftHanded) AimInputRole.TAP else AimInputRole.DISABLED),
            )
            roleControls.forEach { (label, key, default) ->
                Text(label, style = body)
                val role = roleOverrides[key] ?: Prefs.trackpadAimRole(ctx, key, default)
                PmdSegmentedRow(AimInputRole.entries.map { it.label }, AimInputRole.entries.indexOf(role), enabled = canStart, onSelect = {
                    roleOverrides = roleOverrides + (key to AimInputRole.entries[it])
                    Prefs.setTrackpadAimRole(ctx, key, AimInputRole.entries[it])
                })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoftkeyEditor(epoch: Int) {
    val ctx = LocalContext.current
    var saved by remember(ctx, epoch) { mutableStateOf(Prefs.trackpadSoftkeys(ctx)) }
    var draft by remember(saved) { mutableStateOf(saved) }
    var editing by remember(ctx, epoch) { mutableStateOf(false) }
    if (!editing) {
        PmdButton("Edit softkeys", onClick = { editing = true })
        return
    }
    val error = remember(draft) {
        try {
            HidSoftkeys.parse(draft)
            null
        } catch (e: IllegalArgumentException) {
            e.message
        }
    }
    val body = MaterialTheme.typography.bodySmall
    Text("Separate keys with spaces. Use up to 6 keys on the first line and 8 on a second line. IME and Exit stay on the first row.", style = body)
    PmdTextField(draft, { draft = it }, maxLines = 4, monospace = true, isError = error != null)
    if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = body)
    Text("M1/M2: mouse buttons. CTRL SHIFT ALT META SPACE ESC TAB ENTER BS DEL INS HOME END PGUP PGDN LEFT RIGHT UP DOWN. Also F1 to F12, single letters, digits and US symbols.", style = body)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm)) {
        PmdButton("Save", enabled = error == null, onClick = {
            Prefs.setTrackpadSoftkeys(ctx, draft)
            saved = draft.trim()
            editing = false
        })
        PmdButton("ThinkPad", onClick = { draft = HidSoftkeys.THINKPAD })
        PmdButton("Reset", onClick = { draft = HidSoftkeys.DEFAULT })
        PmdButton("Cancel", onClick = {
            draft = saved
            editing = false
        })
    }
}

@Composable
private fun AimRegionSettings(
    label: String,
    value: AbsoluteAimMap.Placement,
    square: Boolean,
    aspectRatioLocked: Boolean = false,
    baseWidth: Int = 1,
    baseHeight: Int = 1,
    sizeUsesShortSide: Boolean = false,
    aspectRatio: Float = 1f,
    onEditing: (String, Boolean) -> Unit,
    onChange: ((AbsoluteAimMap.Placement) -> AbsoluteAimMap.Placement) -> Unit,
) {
    val shortSide = minOf(baseWidth, baseHeight).coerceAtLeast(1)
    @Composable
    fun field(name: String, current: Int, range: ClosedFloatingPointRange<Float>, unit: String, update: AbsoluteAimMap.Placement.(Int) -> AbsoluteAimMap.Placement) {
        val title = "$label $name"
        NumberSetting(title, current.toFloat(), range, 1f, 0, unit, inlineRail = true,
            onEditingChange = { onEditing(title, it) }) { input -> onChange { it.update(input.roundToInt()) } }
    }
    val sizeBase = if (sizeUsesShortSide) shortSide else baseWidth.coerceAtLeast(1)
    val widthPx = value.width * sizeBase / 100
    field(if (square || aspectRatioLocked) "width" else "width", widthPx, 1f..sizeBase.toFloat(), "px") {
        val percent = (it * 100f / sizeBase).roundToInt().coerceIn(5, 100)
        copy(width = percent, height = if (square) percent else height)
    }
    if (!square && !aspectRatioLocked) {
        val heightPx = value.height * baseHeight.coerceAtLeast(1) / 100
        field("height", heightPx, 1f..baseHeight.coerceAtLeast(1).toFloat(), "px") {
            copy(height = (it * 100f / baseHeight.coerceAtLeast(1)).roundToInt().coerceIn(5, 100))
        }
    }
    val ratio = aspectRatio.coerceIn(0.05f, 20f)
    val regionWidth = if (sizeUsesShortSide) widthPx else value.width * baseWidth.coerceAtLeast(1) / 100
    val regionHeight = if (aspectRatioLocked) (regionWidth / ratio).roundToInt().coerceAtLeast(1) else value.height * baseHeight.coerceAtLeast(1) / 100
    val positionWidth = if (aspectRatioLocked) (regionHeight * ratio).roundToInt().coerceAtLeast(1) else regionWidth
    field("left", value.x * (baseWidth - positionWidth).coerceAtLeast(0) / 100, 0f..(baseWidth - positionWidth).coerceAtLeast(0).toFloat(), "px") {
        val available = (baseWidth - positionWidth).coerceAtLeast(0)
        copy(x = if (available == 0) 0 else (it * 100f / available).roundToInt().coerceIn(0, 100))
    }
    field("top", value.y * (baseHeight - regionHeight).coerceAtLeast(0) / 100, 0f..(baseHeight - regionHeight).coerceAtLeast(0).toFloat(), "px") {
        val available = (baseHeight - regionHeight).coerceAtLeast(0)
        copy(y = if (available == 0) 0 else (it * 100f / available).roundToInt().coerceIn(0, 100))
    }
}

@Composable
private fun AimRegionPreview(
    displayId: Int,
    tapsBehind: Boolean = false,
    regions: (Int, Int) -> Pair<List<AbsoluteAimMap.AimArea>, AbsoluteAimMap.Region?>,
) {
    val ctx = LocalContext.current
    val palette = LocalPmdPalette.current
    val display = ctx.getSystemService(DisplayManager::class.java).getDisplay(displayId) ?: return
    val bounds = ctx.createDisplayContext(display).getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
    val width = bounds.width()
    val height = bounds.height()
    if (width <= 0 || height <= 1) return
    val (aimAreas, tapRegion) = regions(width, height)
    val aimColor = Color(palette.base05Argb)
    val tapColor = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().aspectRatio(width.toFloat() / height)) {
        drawRect(Color(palette.base00Argb))
        fun region(rect: AbsoluteAimMap.Region, color: Color, angle: Float = 0f, fill: Color = Color.Transparent) {
            val origin = Offset(rect.left * size.width / width, rect.top * size.height / height)
            val extent = Size(rect.width * size.width / width, rect.height * size.height / height)
            rotate(angle, origin + Offset(extent.width / 2, extent.height / 2)) {
                drawRect(fill, origin, extent)
                drawRect(color.copy(alpha = 0.22f), origin, extent)
                drawRect(color, origin, extent, style = Stroke(width = 1.dp.toPx()))
            }
        }
        if (tapsBehind && tapRegion != null) region(tapRegion, tapColor)
        for (area in aimAreas) region(area.region, aimColor, area.rotation.foregroundDegrees, Color(palette.base00Argb))
        if (!tapsBehind && tapRegion != null) region(tapRegion, tapColor)
    }
}
