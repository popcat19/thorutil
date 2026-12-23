package dev.popcat19.thorutil.pmd

import android.os.SystemClock
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// Purpose: Provide the PMD theme, control sizing, bento surfaces and configurable dialog shell.

// Canonical PMD numeric tokens: stroke, spacing, radius, font.
object PmdDimen {
    val stroke0xs: Dp = PmdAtomTokens.stroke.dp
    val space0sm: Dp = PmdAtomTokens.spacingCompact.dp
    val space0md: Dp = PmdAtomTokens.spacingPair.dp
    val space0lg: Dp = 12.dp
    val space0xl: Dp = 16.dp
    val controlMinH: Dp = PmdAtomTokens.actionHeight.dp
    val radius0md: Dp = PmdAtomTokens.fieldRadius.dp
    val radius0lg: Dp = 12.dp
    val radius0xl: Dp = PmdAtomTokens.joinedLeft.topLeft.dp
    val radiusPill: Dp = 40.dp
}

val LocalPmdPalette = compositionLocalOf { PmdColor.generate(PmdColor.DEFAULT_HUE, dark = true) }

// Gates descendant control focusability and focus rings so exiting a bento card never leaves stale focus visuals.
val LocalPmdAllowFocus = compositionLocalOf { true }

// Signals the active bento card to re-acquire focus on its first available child after a focused
// control disables, unmounts, or loads asynchronously.
val LocalPmdCardRefocus = compositionLocalOf<(() -> Unit)?> { null }

// LIFO back-consumer registry so backing out of a focused text field or numstep exits editing without leaving the card.
class PmdSubBackRegistry {
    private val handlers = mutableListOf<() -> Boolean>()
    private val activeCount = mutableIntStateOf(0)
    private val dialogDepth = mutableIntStateOf(0)
    private var lastBackConsumedAtMs: Long = 0L

    val hasActive: Boolean
        get() = activeCount.intValue > 0

    val inDialog: Boolean
        get() = dialogDepth.intValue > 0

    fun enterDialog() {
        dialogDepth.intValue++
    }

    fun exitDialog() {
        dialogDepth.intValue = (dialogDepth.intValue - 1).coerceAtLeast(0)
    }

    fun markBackConsumed() {
        lastBackConsumedAtMs = SystemClock.uptimeMillis()
    }

    fun wasBackRecentlyConsumed(windowMs: Long = 250L): Boolean =
        SystemClock.uptimeMillis() - lastBackConsumedAtMs < windowMs

    fun push(handler: () -> Boolean) {
        handlers.remove(handler)
        handlers.add(handler)
        activeCount.intValue = handlers.size
    }

    fun remove(handler: () -> Boolean) {
        handlers.remove(handler)
        activeCount.intValue = handlers.size
    }

    fun consume(): Boolean {
        for (i in handlers.lastIndex downTo 0) {
            if (handlers[i]()) {
                markBackConsumed()
                return true
            }
        }
        return false
    }
}

val LocalPmdSubBack = compositionLocalOf<PmdSubBackRegistry?> { null }

private fun pmdTypography(p: PmdPalette): Typography = Typography(
    headlineMedium = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 27.sp,
        color = p.base06,
    ),
    titleMedium = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        color = p.base06,
    ),
    titleSmall = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base06,
    ),
    bodyLarge = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = p.base05,
    ),
    bodyMedium = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base05,
    ),
    bodySmall = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base04,
    ),
    labelLarge = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base06,
    ),
    labelMedium = TextStyle(
        fontFamily = PmdFonts.fredoka,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = p.base05,
    ),
    labelSmall = TextStyle(
        fontFamily = PmdFonts.firaCode,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        color = p.base04,
    ),
)

private val PmdShapes = Shapes(
    extraSmall = RoundedCornerShape(PmdDimen.radius0md),
    small = RoundedCornerShape(PmdDimen.radius0md),
    medium = RoundedCornerShape(PmdDimen.radius0xl),
    large = RoundedCornerShape(PmdDimen.radius0xl),
    extraLarge = RoundedCornerShape(PmdDimen.radius0xl),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PmdTheme(palette: PmdPalette, content: @Composable () -> Unit) {
    // Material reserves layout space and Compose expands touch bounds independently.
    val platform = LocalViewConfiguration.current
    val controls = remember(platform) {
        object : ViewConfiguration by platform {
            override val minimumTouchTargetSize = DpSize(PmdDimen.controlMinH, PmdDimen.controlMinH)
        }
    }
    CompositionLocalProvider(
        LocalViewConfiguration provides controls,
        LocalMinimumInteractiveComponentSize provides PmdDimen.controlMinH,
        LocalPmdPalette provides palette,
        LocalContentColor provides palette.base05,
    ) {
        MaterialTheme(
            colorScheme = PmdColor.toMaterialScheme(palette),
            typography = pmdTypography(palette),
            shapes = PmdShapes,
            content = content,
        )
    }
}

@Composable
fun PmdCardHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke(this)
    }
}

enum class PmdTileSpan {
    FULL,
    HALF,
}

class PmdBentoGridScope {
    internal val items = mutableListOf<Pair<PmdTileSpan, @Composable () -> Unit>>()

    fun tile(span: PmdTileSpan = PmdTileSpan.FULL, content: @Composable () -> Unit) {
        items.add(span to content)
    }
}

// Inner 2-column bento grid supporting full-width (1 / -1) and paired 2-up (span 1) tiles sized to content.
@Composable
fun PmdBentoGrid(
    modifier: Modifier = Modifier,
    gap: Dp = PmdDimen.space0md,
    content: PmdBentoGridScope.() -> Unit,
) {
    val scope = PmdBentoGridScope().apply(content)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        var i = 0
        while (i < scope.items.size) {
            val (span, first) = scope.items[i]
            if (span == PmdTileSpan.HALF && i + 1 < scope.items.size && scope.items[i + 1].first == PmdTileSpan.HALF) {
                val second = scope.items[i + 1].second
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    Box(Modifier.weight(1f)) { first() }
                    Box(Modifier.weight(1f)) { second() }
                }
                i += 2
            } else {
                Box(Modifier.fillMaxWidth()) { first() }
                i += 1
            }
        }
    }
}

enum class PmdCardFocus {
    NONE,
    CARD_SELECTED,
    CARD_ACTIVE,
}

// PMD bento container: interactive cards use flat base01 fill, 16dp outer radius, resting borderless;
// uninteractable/passive cards use base00 floor fill (no surface fill) with a 2dp base01 border.
@Composable
fun PmdBentoCard(
    modifier: Modifier = Modifier,
    focusState: PmdCardFocus = PmdCardFocus.NONE,
    passive: Boolean = false,
    shape: Shape = RoundedCornerShape(PmdDimen.radius0xl),
    onSelectCard: (() -> Unit)? = null,
    header: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPmdPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val fill = if (passive) p.base00 else p.base01
    val border = if (passive) {
        BorderStroke(PmdDimen.stroke0xs, p.base01)
    } else {
        when {
            pressed -> null
            focusState == PmdCardFocus.CARD_SELECTED -> BorderStroke(PmdDimen.stroke0xs, p.base06)
            focusState == PmdCardFocus.CARD_ACTIVE -> BorderStroke(PmdDimen.stroke0xs, p.base05)
            hovered && onSelectCard != null -> BorderStroke(PmdDimen.stroke0xs, p.base05)
            else -> null
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill, shape)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .then(
                if (!passive && onSelectCard != null) {
                    Modifier
                        .focusProperties { canFocus = false }
                        .hoverable(interactionSource = interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = onSelectCard,
                        )
                } else {
                    Modifier
                }
            )
            .padding(PmdDimen.space0md),
        verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PmdDimen.space0md),
            verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            if (header != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                    content = header,
                )
            }
            content()
        }
    }
}

@Composable
fun PmdPillToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    externalInteraction: MutableInteractionSource? = null,
    label: String? = null,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = externalInteraction ?: remember { MutableInteractionSource() }
    val rawFocused by interaction.collectIsFocusedAsState()
    val focused = rawFocused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val input = PmdControlInput(enabled, hovered, focused, pressed)
    val paint = input.toggle(checked)
    val fill = paint.fill.color(p)
    val ring = paint.outline?.color(p)
    val shape = RoundedCornerShape(PmdAtomTokens.toggleRadius.dp)
    val interactive = if (externalInteraction == null) {
        val outline = input.stencil()?.color(p)
        Modifier
            .cardControl(allowFocus && enabled) { onCheckedChange(!checked) }
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = null,
                onValueChange = onCheckedChange,
            )
            .then(if (outline != null) Modifier.border(PmdDimen.stroke0xs, outline, RoundedCornerShape(PmdDimen.radius0md)) else Modifier)
            .minimumInteractiveComponentSize()
            .padding(horizontal = PmdSettingsMeasures.rowPadding.dp)
    } else {
        Modifier
    }

    val description = if (label != null) Modifier.semantics { contentDescription = label } else Modifier
    Box(modifier.then(description).then(interactive), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(PmdAtomTokens.toggleWidth.dp, PmdAtomTokens.toggleHeight.dp)
                .background(fill, shape)
                .then(if (ring != null) Modifier.border(PmdAtomTokens.stroke.dp, ring, shape) else Modifier),
        )
    }
}

// PMD status/count indicator. Non-interactive navbar labels pass surface=false so they never mimic interactive base02 buttons.
@Composable
fun PmdBadge(
    text: String,
    modifier: Modifier = Modifier,
    critical: Boolean = false,
    surface: Boolean = true,
    accent: Color? = null,
) {
    val p = LocalPmdPalette.current
    val shape = RoundedCornerShape(PmdDimen.radiusPill)
    val bg: Color? = when {
        critical -> p.base00
        surface -> p.base02
        else -> null
    }
    val fg = when {
        critical -> p.base07
        accent != null -> accent
        surface -> p.base05
        else -> p.base04
    }
    val hPad = if (critical || surface) PmdDimen.space0md else PmdDimen.space0sm
    val style = MaterialTheme.typography.labelMedium
    Box(
        modifier = modifier
            .clip(shape)
            .then(if (bg != null) Modifier.background(bg, shape) else Modifier)
            .then(if (critical) Modifier.border(PmdDimen.stroke0xs, p.base07, shape) else Modifier)
            .padding(horizontal = hPad, vertical = PmdDimen.stroke0xs),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            style = style.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
    }
}

@Composable
fun PmdInlineChoice(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    spaceBetween: Boolean = false,
) {
    PmdChoiceRow(label, checked, null, enabled, spaceBetween, modifier, onCheckedChange)
}

@Composable
internal fun PmdChoiceRow(
    label: String,
    checked: Boolean,
    subtitle: String?,
    enabled: Boolean,
    spaceBetween: Boolean,
    modifier: Modifier,
    onCheckedChange: (Boolean) -> Unit,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val ring = PmdControlInput(enabled, hovered, focused && allowFocus, pressed).stencil()?.color(p)
    val gap = PmdAtomTokens.spacingCompact.dp
    Box(
        modifier = modifier
            .cardControl(allowFocus && enabled) { onCheckedChange(!checked) }
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = null,
                onValueChange = onCheckedChange,
            )
            .minimumInteractiveComponentSize(),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .then(if (spaceBetween) Modifier.fillMaxWidth() else Modifier)
                .defaultMinSize(minHeight = PmdAtomTokens.stencilHeight.dp)
                .controlSurface(ring, PmdDimen.space0md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            Column(if (spaceBetween) Modifier.weight(1f) else Modifier) {
                Text(label, color = if (enabled) p.base05 else p.base03, style = MaterialTheme.typography.bodySmall)
                if (subtitle != null) {
                    Text(subtitle, color = if (enabled) p.base04 else p.base03, style = MaterialTheme.typography.bodySmall)
                }
            }
            PmdPillToggle(checked, onCheckedChange, enabled = enabled, externalInteraction = interaction)
        }
    }
}

// PMD atomic selectable list row (base02 on base01, +2dp base05 hover / +2dp base06 focus).
@Composable
fun PmdListRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    first: Boolean = true,
    last: Boolean = true,
) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val rawFocused by interaction.collectIsFocusedAsState()
    val focused = rawFocused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val top = if (first) PmdDimen.radius0xl else PmdDimen.radius0md
    val bottom = if (last) PmdDimen.radius0xl else PmdDimen.radius0md
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    val (bg, _, ring) = resolvePmdButtonColors(
        p = p,
        style = PmdButtonStyle.STANDARD,
        enabled = enabled,
        selected = false,
        hovered = hovered,
        focused = focused,
        pressed = pressed,
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(shape)
            .background(bg, shape)
            .then(if (ring != null) Modifier.border(PmdDimen.stroke0xs, ring, shape) else Modifier)
            .cardControl(allowFocus && enabled, onClick)
            .focusProperties { canFocus = allowFocus && enabled }
            .hoverable(interactionSource = interaction, enabled = enabled)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(PmdDimen.space0md),
        verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm, Alignment.CenterVertically),
    ) {
        Text(title, color = if (enabled) p.base06 else p.base03, style = MaterialTheme.typography.bodyLarge)
        if (subtitle != null) {
            Text(subtitle, color = if (enabled) p.base05 else p.base03, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun PmdDivider(modifier: Modifier = Modifier) {
    val p = LocalPmdPalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(PmdDimen.stroke0xs)
            .clip(CircleShape)
            .background(p.base02, CircleShape),
    )
}

@Composable
fun PmdHueSwatch(color: Color, selected: Boolean, onClick: () -> Unit, label: String) {
    val p = LocalPmdPalette.current
    val allowFocus = LocalPmdAllowFocus.current
    val interaction = remember { MutableInteractionSource() }
    val rawFocused by interaction.collectIsFocusedAsState()
    val focused = rawFocused && allowFocus
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = CircleShape
    val ring = when {
        pressed -> null
        focused -> p.base07
        hovered -> p.base05
        selected -> p.base06
        else -> null
    }
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(shape)
            .background(color, shape)
            .then(if (ring != null) Modifier.border(PmdDimen.stroke0xs, ring, shape) else Modifier)
            .cardControl(allowFocus, onClick)
            .focusProperties { canFocus = allowFocus }
            .hoverable(interactionSource = interaction)
            .clickable(enabled = allowFocus, interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(p.base00),
            )
        }
    }
}

// PMD modal dialog shell: flat base01 container, 16dp corners, 2dp base06 focus boundary, focus enabled inside.
// Renders a unified glyph action bar (B dismiss + optional tonal X/Y/START actions) and binds gamepad
// X/Y/START/B shortcuts directly so modal actions never require scrolling to reach.
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PmdDialog(
    title: String,
    onDismissRequest: () -> Unit,
    confirmButton: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
    quickActions: List<PmdQuickAction> = emptyList(),
    dismissLabel: String = NavScope.MODAL.back.label,
    onDismissAction: (() -> Unit)? = null,
    compact: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPmdPalette.current
    val parentSubBack = LocalPmdSubBack.current
    val focusManager = LocalFocusManager.current
    val shape = RoundedCornerShape(PmdDimen.radius0xl)
    val dialogSubBack = remember { PmdSubBackRegistry() }
    val promptPress = remember { PromptPress() }
    val handleDismiss = onDismissAction ?: onDismissRequest
    fun back(dismiss: () -> Unit) {
        val scope = if (dialogSubBack.hasActive) NavScope.EDITOR else NavScope.MODAL
        when (scope.back) {
            NavAction.FINISH -> dialogSubBack.consume()
            NavAction.DISMISS -> if (!dialogSubBack.wasBackRecentlyConsumed()) dismiss()
            else -> Unit
        }
    }
    val contentFocusRequester = remember { FocusRequester() }
    var swallowedKey by remember { mutableIntStateOf(0) }

    DisposableEffect(parentSubBack) {
        parentSubBack?.enterDialog()
        onDispose { parentSubBack?.exitDialog() }
    }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        runCatching {
            contentFocusRequester.requestFocus()
            focusManager.moveFocus(FocusDirection.Enter)
        }
    }
    CompositionLocalProvider(
        LocalPmdAllowFocus provides true,
        LocalCardNavigation provides null,
        LocalPmdSubBack provides dialogSubBack,
        LocalPromptPress provides promptPress,
    ) {
        Dialog(
            onDismissRequest = { back(onDismissRequest) },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            WatchPromptWindow(promptPress)
            Column(
                modifier = (if (compact) {
                    Modifier.padding(horizontal = PmdDimen.space0xl).widthIn(max = PmdSettingsMeasures.wide.dp).fillMaxWidth()
                } else Modifier.fillMaxWidth(0.92f).widthIn(max = 580.dp))
                    .clip(shape)
                    .background(p.base01, shape)
                    .border(PmdDimen.stroke0xs, p.base06, shape)
                    .onPreviewKeyEvent { ev ->
                        promptPress.observe(ev.nativeKeyEvent)
                        val code = Stratified.logicalCode(ev.nativeKeyEvent.keyCode)
                        val isDown = ev.type == KeyEventType.KeyDown
                        val isUp = ev.type == KeyEventType.KeyUp
                        if (isUp && code == swallowedKey && swallowedKey != 0) {
                            swallowedKey = 0
                            return@onPreviewKeyEvent true
                        }
                        val finishEditor = code == AndroidKeyEvent.KEYCODE_BUTTON_A && dialogSubBack.hasActive &&
                            NavScope.EDITOR.activate == NavAction.FINISH
                        if (finishEditor || code == AndroidKeyEvent.KEYCODE_BUTTON_B || code == AndroidKeyEvent.KEYCODE_ESCAPE) {
                            if (isDown && ev.nativeKeyEvent.repeatCount == 0) {
                                swallowedKey = code
                                back(handleDismiss)
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (!dialogSubBack.hasActive && quickActions.isNotEmpty()) {
                            val glyph = when (code) {
                                AndroidKeyEvent.KEYCODE_BUTTON_X -> PromptGlyph.X
                                AndroidKeyEvent.KEYCODE_BUTTON_Y -> PromptGlyph.Y
                                AndroidKeyEvent.KEYCODE_BUTTON_START -> PromptGlyph.START
                                else -> null
                            }
                            if (glyph != null) {
                                if (isDown && ev.nativeKeyEvent.repeatCount == 0) {
                                    quickActions.firstOrNull { it.glyph == glyph && it.enabled }?.let { action ->
                                        swallowedKey = code
                                        action.onTrigger()
                                    }
                                }
                                return@onPreviewKeyEvent true
                            }
                        }
                        false
                    }
                    .padding(PmdDimen.space0xl),
                verticalArrangement = Arrangement.spacedBy(PmdDimen.space0lg),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = p.base06)

                CompositionLocalProvider(LocalContentColor provides p.base05) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .focusRequester(contentFocusRequester)
                            .focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
                        content = content,
                    )
                }

                if (quickActions.isNotEmpty() || (confirmButton == null && dismissButton == null)) {
                    PmdDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
                    ) {
                        PmdPromptChip(
                            glyph = Stratified.glyph(NavIntent.BACK),
                            label = if (dialogSubBack.hasActive) NavScope.EDITOR.back.label else dismissLabel,
                            onClick = { back(handleDismiss) },
                        )
                        if (quickActions.isNotEmpty()) {
                            Spacer(Modifier.width(PmdDimen.space0sm))
                            quickActions.forEach { act ->
                                PmdPromptChip(
                                    glyph = Stratified.boundGlyph(act.glyph),
                                    label = act.label,
                                    enabled = act.enabled,
                                    style = act.style,
                                    onHold = act.onHold,
                                    onClick = act.onTrigger,
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        dismissButton?.invoke()
                        confirmButton?.invoke()
                    }
                }
            }
        }
    }
}
