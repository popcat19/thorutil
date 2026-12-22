package dev.popcat19.thorutil

import android.content.SharedPreferences
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import dev.popcat19.thorutil.features.SettingsHost
import dev.popcat19.thorutil.features.assembly
import dev.popcat19.thorutil.features.settingsRegistry
import dev.popcat19.thorutil.onboarding.ProfileAction
import dev.popcat19.thorutil.onboarding.ProfileDialog
import dev.popcat19.thorutil.onboarding.ProfileState
import dev.popcat19.thorutil.pmd.CardNavigation
import dev.popcat19.thorutil.pmd.NavIntent
import dev.popcat19.thorutil.pmd.NavScope
import dev.popcat19.thorutil.pmd.PmdBadge
import dev.popcat19.thorutil.pmd.PmdButton
import dev.popcat19.thorutil.pmd.PmdButtonStyle
import dev.popcat19.thorutil.pmd.PmdPromptChip
import dev.popcat19.thorutil.pmd.PmdQuickAction
import dev.popcat19.thorutil.pmd.PmdQuickActionRegistry
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.pmd.SettingsCardId
import dev.popcat19.thorutil.pmd.SettingsFrame
import dev.popcat19.thorutil.pmd.SettingsLayout
import dev.popcat19.thorutil.pmd.SettingsNavLevel
import dev.popcat19.thorutil.pmd.SettingsPane
import dev.popcat19.thorutil.pmd.SettingsScroll
import dev.popcat19.thorutil.pmd.SliderPrompts
import dev.popcat19.thorutil.pmd.Stratified
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

// Purpose: Bind feature summaries, actions and live content to the PMD settings frame.
@Composable
internal fun SettingsBentoScreen(
    openChangelogSignal: Int,
    uiActive: Boolean,
    navLevel: SettingsNavLevel,
    selectedCard: SettingsCardId,
    layout: SettingsLayout,
    selected: Boolean,
    experimentalShell: Boolean,
    enterCardSignal: Int,
    touchEntry: Boolean,
    onBindNavigation: (CardNavigation?) -> Unit,
    subBackActive: Boolean,
    inDialog: Boolean,
    quickActionRegistry: PmdQuickActionRegistry,
    inheritM3: Boolean,
    m3SeedHue: Int?,
    manualHue: Int,
    dark: Boolean,
    onOpen: (SettingsCardId) -> Unit,
    onSelectPane: (SettingsPane) -> Unit,
    onStepPane: (Int) -> Unit,
    onExperimentalShellChange: (Boolean) -> Unit,
    onSyncExperimentalShell: () -> Unit,
    onBackAction: () -> Unit,
    onExitToCards: () -> Unit,
    onBindQuickDispatch: (((PromptGlyph) -> Boolean), (() -> Boolean), ((Float, Float) -> Unit)) -> Unit,
    onInheritM3Change: (Boolean) -> Unit,
    onManualHueChange: (Int) -> Unit,
    onDarkChange: (Boolean) -> Unit,
    onReloadTheme: () -> Unit,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val scroll = remember { SettingsScroll() }

    var backend by remember { mutableStateOf(Priv.Backend.NONE) }
    var tick by remember { mutableIntStateOf(0) }
    var prefsEpoch by remember { mutableIntStateOf(0) }
    val profileState = remember(prefsEpoch) { Prefs.profileState(ctx) }
    var showProfile by remember { mutableStateOf(profileState == ProfileState.PENDING) }
    var showChangelog by remember { mutableStateOf(false) }
    var showAllChangelog by remember { mutableStateOf(false) }
    val exportPicked = remember { mutableStateListOf(*Export.Section.entries.toTypedArray()) }

    DisposableEffect(ctx) {
        val sp = Prefs.prefs(ctx)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            prefsEpoch++
            onSyncExperimentalShell()
        }
        sp.registerOnSharedPreferenceChangeListener(listener)
        onDispose { sp.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val pending = remember(prefsEpoch) { Changelog.pending(ctx) }
    val inside = navLevel == SettingsNavLevel.INSIDE
    val navigation = remember(selectedCard, navLevel, enterCardSignal) { CardNavigation(touchEntry) }
    val slider = navigation.focused?.slider?.takeIf { inside && !inDialog && (!subBackActive || it.open) }
    SideEffect { onBindNavigation(navigation.takeIf { inside && !inDialog }) }
    val host = remember(
        ctx, backend, pending.size, inheritM3, m3SeedHue, manualHue, dark,
        prefsEpoch, uiActive, experimentalShell,
    ) {
        SettingsHost(
            services = assembly.host,
            context = ctx,
            prefsEpoch = prefsEpoch,
            uiActive = uiActive,
            experimentalShell = experimentalShell,
            exportPicked = exportPicked,
            onReviewProfile = { showProfile = true },
            onExperimentalShellChange = onExperimentalShellChange,
            onImported = {
                prefsEpoch++
                onSyncExperimentalShell()
                onReloadTheme()
            },
            backend = backend,
            pendingCount = pending.size,
            inheritM3 = inheritM3,
            m3SeedHue = m3SeedHue,
            manualHue = manualHue,
            dark = dark,
            onBumpPrefs = { prefsEpoch++ },
            onRequestShizuku = {
                runCatching { if (Shizuku.pingBinder()) Shizuku.requestPermission(1) }
                scope.launch { delay(1500); tick++ }
            },
            onRecheckPriv = { Priv.recheck(); tick++ },
            onOpenChangelog = { all ->
                showAllChangelog = all
                showChangelog = true
            },
            onDismissPending = {
                Changelog.markSeen(ctx, pending)
                prefsEpoch++
            },
            onInheritM3Change = onInheritM3Change,
            onManualHueChange = onManualHueChange,
            onDarkChange = onDarkChange,
        )
    }

    val liveCardActions = if (navLevel == SettingsNavLevel.INSIDE) {
        quickActionRegistry.forCard(selectedCard)
    } else {
        emptyList()
    }
    val focusedQuickActions: List<PmdQuickAction> = remember(selectedCard, selected, navLevel, liveCardActions, host) {
        if (!selected && !inside) emptyList() else liveCardActions.ifEmpty { settingsRegistry[selectedCard].actions(host) }
    }

    SideEffect {
        onBindQuickDispatch(
            { glyph ->
                val action = focusedQuickActions.firstOrNull { it.glyph == glyph && it.enabled } ?: return@onBindQuickDispatch false
                action.onTrigger()
                true
            },
            {
                showAllChangelog = pending.isEmpty()
                showChangelog = true
                true
            },
            { rx, rz ->
                fun stickDeltaPx(axis: Float): Int {
                    val mag = ((abs(axis) - 0.25f) / 0.75f).coerceIn(0f, 1f)
                    if (mag <= 0f) return 0
                    val sign = if (axis < 0f) -1f else 1f
                    val raw = (sign * mag * mag * 20f * density.density).toInt()
                    return if (raw == 0) (if (axis < 0f) -1 else 1) else raw
                }
                if (abs(rx) > abs(rz)) {
                    val delta = stickDeltaPx(rx)
                    if (delta != 0) {
                        val target = (scroll.strip.value + delta).coerceIn(0, scroll.strip.maxValue)
                        if (target != scroll.strip.value) {
                            scope.launch { scroll.strip.scrollTo(target) }
                        }
                    }
                } else {
                    val paneScroll = scroll[selectedCard.pane]
                    val delta = stickDeltaPx(rz)
                    if (delta != 0) {
                        val target = (paneScroll.value + delta).coerceIn(0, paneScroll.maxValue)
                        if (target != paneScroll.value) {
                            scope.launch { paneScroll.scrollTo(target) }
                        }
                    }
                }
            },
        )
    }

    LaunchedEffect(openChangelogSignal) {
        if (openChangelogSignal > 0) {
            showAllChangelog = pending.isEmpty()
            showChangelog = true
        }
    }

    LaunchedEffect(tick) {
        backend = withContext(Dispatchers.IO) {
            Priv.backend(probeRoot = tick > 0 || Prefs.legacyDefaults(ctx))
        }
    }

    val allowMotion = remember(uiActive) {
        runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
    }
    val summaries = remember(layout, host) {
        layout.cards.associateWith { id ->
            androidx.compose.runtime.derivedStateOf { settingsRegistry[id].summary(host) }
        }
    }
    SettingsFrame(
        layout = layout,
        cursor = selectedCard,
        selected = selected,
        inside = inside,
        navigation = navigation,
        scroll = scroll,
        editing = subBackActive,
        inDialog = inDialog,
        allowMotion = allowMotion,
        onSelectPane = onSelectPane,
        onOpen = onOpen,
        onClose = onExitToCards,
        summary = { summaries.getValue(it).value },
        status = {
            PmdBadge(
                text = when (backend) {
                    Priv.Backend.SHIZUKU -> "SHIZUKU"
                    Priv.Backend.ROOT -> "ROOT"
                    Priv.Backend.NONE -> "NO PRIV"
                },
                critical = backend == Priv.Backend.NONE,
                surface = false,
            )
            if (pending.isNotEmpty()) {
                PmdButton(
                    text = "${pending.size} new",
                    style = PmdButtonStyle.CTA,
                    modifier = Modifier.focusProperties { canFocus = false },
                    onClick = {
                        showAllChangelog = false
                        showChangelog = true
                    },
                )
            }
        },
        dock = {
            when {
                !inside && !selected -> PmdPromptChip(PromptGlyph.DPAD, "Browse")
                !inside -> {
                    PmdPromptChip(Stratified.glyph(NavIntent.ACTIVATE), NavScope.CARDS.activate.label,
                        style = PmdButtonStyle.CTA, onClick = { onOpen(selectedCard) })
                    PmdPromptChip(Stratified.glyph(NavIntent.BACK), NavScope.CARDS.back.label, onClick = onBackAction)
                }
                slider != null -> SliderPrompts(slider, { navigation.select() }, onBackAction)
                else -> {
                    PmdPromptChip(
                        glyph = Stratified.glyph(NavIntent.ACTIVATE),
                        label = if (subBackActive) NavScope.EDITOR.activate.label else NavScope.INSIDE.activate.label,
                        enabled = !inDialog && (subBackActive || navigation.focused?.select != null),
                        style = PmdButtonStyle.CTA,
                        onClick = { if (subBackActive) onBackAction() else navigation.select() },
                    )
                    if (!subBackActive) {
                        PmdPromptChip(Stratified.glyph(NavIntent.BACK), NavScope.INSIDE.back.label, onClick = onBackAction)
                    }
                }
            }
            focusedQuickActions.forEach { action ->
                if (!subBackActive || (slider?.open == true && action.onHold != null)) {
                    PmdPromptChip(
                        Stratified.boundGlyph(action.glyph), action.label,
                        enabled = action.enabled, style = action.style, onHold = action.onHold, onClick = action.onTrigger,
                    )
                }
            }
            PmdPromptChip(PromptGlyph.L1R1, "Pane", onClick = { onStepPane(1) })
            PmdPromptChip(PromptGlyph.SELECT, if (pending.isEmpty()) "Changes" else "${pending.size} new", onClick = {
                showAllChangelog = pending.isEmpty()
                showChangelog = true
            })
        },
    ) { settingsRegistry[it].content(host) }

    if (showProfile) {
        ProfileDialog(
            state = profileState,
            onDismiss = {
                Prefs.updateProfile(ctx, ProfileAction.NOT_NOW)
                showProfile = false
            },
            onAction = { action ->
                Prefs.updateProfile(ctx, action)
                showProfile = false
            },
        )
    } else if (showChangelog) {
        val items = if (showAllChangelog || pending.isEmpty()) Changelog.changes else pending
        ChangelogDialog(
            ctx = ctx,
            items = items,
            title = if (showAllChangelog || pending.isEmpty()) "Preference changelog" else "New preference options",
            onDismiss = {
                showChangelog = false
                prefsEpoch++
            },
            onApplied = {
                showChangelog = false
                prefsEpoch++
            },
        )
    }
}
