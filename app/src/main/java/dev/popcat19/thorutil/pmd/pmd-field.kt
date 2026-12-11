package dev.popcat19.thorutil.pmd

import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.PinMode
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog

// Purpose: Paints the PMD field shell and manages ThorUtil’s native editing session.

// PMD text field: base00 fill, 2dp base02 rest, base05 hover, base06 focus, base07 editing/invalid/caret.
// Uses two-stage editing so D-pad can traverse past inputs without trapping arrows, and pressing B/Escape/Back
// exits editing back to the field shell rather than exiting the parent bento card.
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun PmdTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    isError: Boolean = false,
    enabled: Boolean = true,
    monospace: Boolean = false,
    compact: Boolean = false,
    centered: Boolean = false,
    focusableShell: Boolean = true,
    editSignal: Int = 0,
    onEditingChange: ((editing: Boolean, restoreParentFocus: Boolean) -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    maxLines: Int = 1,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val subBack = LocalPmdSubBack.current
    val ctx = LocalContext.current
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var editing by remember { mutableStateOf(false) }
    var inputHadFocus by remember { mutableStateOf(false) }
    var imeWasVisible by remember { mutableStateOf(false) }
    var imeOpenedAtMs by remember { mutableStateOf(0L) }
    var restoreShellSignal by remember { mutableIntStateOf(0) }
    val shellRequester = remember { FocusRequester() }
    val inputRequester = remember { FocusRequester() }
    val shellInteraction = remember { MutableInteractionSource() }
    val inputInteraction = remember { MutableInteractionSource() }
    val shellFocused = shellInteraction.collectIsFocusedAsState().value && allowFocus && focusableShell && !editing
    val hovered = shellInteraction.collectIsHoveredAsState().value || inputInteraction.collectIsHoveredAsState().value
    val pressed = shellInteraction.collectIsPressedAsState().value
    val imeVisible = WindowInsets.isImeVisible

    fun hideIme() {
        keyboardController?.hide()
        val imm = ctx.getSystemService(InputMethodManager::class.java)
        val ok = imm?.hideSoftInputFromWindow(view.windowToken, 0)
        DiagLog.log(
            "settings",
            DiagDomain.IME,
            "textfield_hide_ime",
            mapOf("placeholder" to placeholder, "immOk" to ok, "imeVis" to imeVisible),
        )
    }

    fun startEditing() {
        if (!allowFocus || !enabled || editing) return
        imeWasVisible = false
        imeOpenedAtMs = SystemClock.uptimeMillis()
        editing = true
        DiagLog.log(
            "settings",
            DiagDomain.IME,
            "textfield_start_edit",
            mapOf("placeholder" to placeholder, "pin" to PinMode.current(ctx.applicationContext).label),
        )
        onEditingChange?.invoke(true, false)
    }

    fun finishEditing(restoreShell: Boolean) {
        if (!editing) return
        editing = false
        inputHadFocus = false
        imeWasVisible = false
        DiagLog.log(
            "settings",
            DiagDomain.IME,
            "textfield_finish_edit",
            mapOf("placeholder" to placeholder, "restoreShell" to restoreShell),
        )
        hideIme()
        onEditingChange?.invoke(false, restoreShell)
        if (restoreShell && focusableShell && allowFocus && enabled) {
            restoreShellSignal++
        }
    }

    LaunchedEffect(editSignal) {
        if (editSignal > 0) startEditing()
    }

    LaunchedEffect(imeVisible, editing) {
        if (editing) {
            DiagLog.log(
                "settings",
                DiagDomain.IME,
                "textfield_insets",
                mapOf(
                    "placeholder" to placeholder,
                    "imeVis" to imeVisible,
                    "wasVis" to imeWasVisible,
                    "ageMs" to (SystemClock.uptimeMillis() - imeOpenedAtMs),
                ),
            )
        }
        if (!editing) {
            imeWasVisible = false
        } else if (imeVisible) {
            imeWasVisible = true
        } else if (imeWasVisible && SystemClock.uptimeMillis() - imeOpenedAtMs >= 350L) {
            finishEditing(restoreShell = true)
        }
    }

    LaunchedEffect(allowFocus, enabled) {
        if (!allowFocus || !enabled) {
            if (editing) {
                editing = false
                inputHadFocus = false
                imeWasVisible = false
                hideIme()
                onEditingChange?.invoke(false, false)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (editing) hideIme()
        }
    }

    DisposableEffect(subBack, editing) {
        val handler: () -> Boolean = {
            if (editing) {
                finishEditing(restoreShell = true)
                true
            } else {
                false
            }
        }
        if (editing) subBack?.push(handler)
        onDispose { subBack?.remove(handler) }
    }

    LaunchedEffect(editing) {
        if (editing && allowFocus && enabled) {
            inputHadFocus = false
            // Wait one frame so BasicTextField's canFocus=true and readOnly=false commit before requesting focus.
            withFrameNanos {}
            if (!editing || !allowFocus || !enabled) return@LaunchedEffect
            runCatching { inputRequester.requestFocus() }
            val imm = ctx.getSystemService(InputMethodManager::class.java)
            view.post {
                if (editing) {
                    keyboardController?.show()
                    imm?.restartInput(view)
                    val shown = imm?.showSoftInput(view, 0)
                    view.windowInsetsController?.show(android.view.WindowInsets.Type.ime())
                    DiagLog.log(
                        "settings",
                        DiagDomain.IME,
                        "textfield_show_ime",
                        mapOf("pass" to "initial", "immOk" to shown, "hasFocus" to view.hasFocus()),
                    )
                }
            }
            val app = ctx.applicationContext
            if (PinMode.current(app) != PinMode.OFF) {
                Bg.post {
                    val rebound = PinMode.rebindIme(app)
                    view.postDelayed({
                        if (editing) {
                            keyboardController?.show()
                            imm?.restartInput(view)
                            val shown = imm?.showSoftInput(view, 0)
                            view.windowInsetsController?.show(android.view.WindowInsets.Type.ime())
                            DiagLog.log(
                                "settings",
                                DiagDomain.IME,
                                "textfield_show_ime",
                                mapOf("pass" to "rebind", "rebound" to rebound, "immOk" to shown),
                            )
                        }
                    }, 90L)
                }
            }
        }
    }

    LaunchedEffect(restoreShellSignal) {
        if (restoreShellSignal > 0 && allowFocus && enabled && !editing) {
            withFrameNanos {}
            if (!editing && allowFocus && enabled) {
                runCatching { shellRequester.requestFocus() }
            }
        }
    }

    val shape = RoundedCornerShape(PmdAtomTokens.fieldRadius.dp)
    val paint = PmdControlInput(enabled, hovered, shellFocused, pressed).field(isError, editing)
    val borderColor = paint.outline?.color(p)
    val textStyle = LocalTextStyle.current.copy(
        color = checkNotNull(paint.text).color(p),
        fontSize = PmdAtomTokens.fieldFontSize.sp,
        fontWeight = FontWeight(if (monospace) 400 else paint.weight),
        fontFamily = if (monospace) PmdFonts.firaCode else PmdFonts.fredoka,
        lineHeight = (PmdAtomTokens.fieldFontSize * PmdAtomTokens.fieldLineHeight).sp,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
    )
    val inlinePad = (PmdAtomTokens.fieldShell + PmdAtomTokens.fieldLabel).dp
    val blockPad = PmdAtomTokens.fieldBlock.dp
    val shellHeight = PmdAtomTokens.fieldHeight.dp
    val shellFill = paint.fill.color(p)
    val stroke = PmdAtomTokens.stroke.dp
    val contentWidth = if (compact && maxLines == 1) Modifier else Modifier.fillMaxWidth()
    val shellAlign = if (centered) Alignment.Center else if (maxLines > 1) Alignment.TopStart else Alignment.CenterStart
    val effectiveKeyboardOptions = if (maxLines == 1 && keyboardOptions.imeAction == ImeAction.Default) {
        keyboardOptions.copy(imeAction = ImeAction.Done)
    } else {
        keyboardOptions
    }

    val activation = if (editing) Modifier else {
        Modifier
            .then(
                if (focusableShell) {
                    Modifier
                        .focusRequester(shellRequester)
                        .focusProperties { canFocus = allowFocus && enabled }
                        .onPreviewKeyEvent { ev ->
                            if (!allowFocus || !enabled || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.ButtonA -> {
                                    startEditing()
                                    true
                                }
                                else -> false
                            }
                        }
                } else {
                    Modifier.focusProperties { canFocus = false }
                },
            )
            .hoverable(interactionSource = shellInteraction, enabled = enabled)
            .clickable(
                enabled = allowFocus && enabled,
                interactionSource = shellInteraction,
                indication = null,
            ) { startEditing() }
    }

    Box(
        modifier = modifier.then(activation).minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = if (centered) PmdAtomTokens.fieldMinWidth.dp else 0.dp, minHeight = shellHeight)
                .background(shellFill, shape)
                .then(if (borderColor != null) Modifier.border(stroke, borderColor, shape) else Modifier)
                .clip(shape)
                .padding(horizontal = inlinePad, vertical = blockPad),
            contentAlignment = shellAlign,
        ) {
            if (editing) {
                // Reset BringIntoViewSpec inside BasicTextField so its internal text scroll
                // does not inherit the parent column's 1/3 vertical lookahead spec.
                val defaultBringIntoViewSpec = remember { object : BringIntoViewSpec {} }
                CompositionLocalProvider(LocalBringIntoViewSpec provides defaultBringIntoViewSpec) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        enabled = enabled,
                        singleLine = maxLines == 1,
                        maxLines = maxLines,
                        textStyle = textStyle,
                        cursorBrush = SolidColor(p.base07),
                        keyboardOptions = effectiveKeyboardOptions,
                        keyboardActions = KeyboardActions(
                            onDone = { finishEditing(restoreShell = true) },
                            onGo = { finishEditing(restoreShell = true) },
                            onSearch = { finishEditing(restoreShell = true) },
                            onSend = { finishEditing(restoreShell = true) },
                        ),
                        interactionSource = inputInteraction,
                        modifier = contentWidth
                            .focusRequester(inputRequester)
                            .focusProperties { canFocus = allowFocus && enabled }
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.key) {
                                    Key.Escape, Key.Back, Key.ButtonB -> {
                                        subBack?.markBackConsumed()
                                        finishEditing(restoreShell = true)
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .onFocusChanged { state ->
                                if (state.isFocused) {
                                    inputHadFocus = true
                                } else if (inputHadFocus) {
                                    finishEditing(restoreShell = false)
                                }
                            },
                        decorationBox = { inner ->
                            Box(contentAlignment = shellAlign) {
                                if (value.isEmpty() && placeholder.isNotEmpty()) {
                                    Text(placeholder, color = p.base04, fontFamily = PmdFonts.fredoka, fontSize = PmdAtomTokens.fieldFontSize.sp, maxLines = 1)
                                }
                                inner()
                            }
                        },
                    )
                }
            } else {
                Text(
                    text = value.ifEmpty { placeholder },
                    style = textStyle.copy(
                        color = when {
                            !enabled -> p.base03
                            value.isEmpty() -> p.base04
                            else -> textStyle.color
                        },
                        fontFamily = if (value.isEmpty() && placeholder.isNotEmpty()) PmdFonts.fredoka else textStyle.fontFamily,
                    ),
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = contentWidth,
                )
            }
        }
    }
}
