package dev.popcat19.thorutil.recents

import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.pmd.NavAction
import dev.popcat19.thorutil.pmd.NavIntent
import dev.popcat19.thorutil.pmd.NavPolicy
import dev.popcat19.thorutil.pmd.NavScope
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.pmd.Stratified
import dev.popcat19.thorutil.pmd.action

enum class RecentsActionId {
    PRIMARY,
    CLOSE,
    LOCK,
    FAVORITE,
    MOVE_OR_LAUNCH_OTHER,
    APP_INFO,
    CLEAR_ALL,
}

enum class RecentsButtonTone {
    STANDARD,
    CTA,
    ACTIVE,
    DANGER,
    CONFIRM,
    DISABLED,
}

data class RecentsAction(
    val id: RecentsActionId,
    val glyph: PromptGlyph,
    val label: String,
    val compactLabel: String,
    val tone: RecentsButtonTone,
    val enabled: Boolean = true,
)

enum class RecentsFooterKind {
    NAVIGATE,
    CLEAR,
    TAB,
    SEARCH,
    BACK,
}

data class RecentsFooterItem(
    val kind: RecentsFooterKind,
    val glyph: PromptGlyph,
    val label: String,
    val muted: Boolean = false,
    val danger: Boolean = false,
)

enum class RecentsBackOutcome {
    CANCEL_CLEAR_CONFIRM,
    EXIT_IME,
    CLEAR_QUERY,
    DISMISS,
}

data class RecentsControlsModel(
    val primary: RecentsAction?,
    val secondary: List<RecentsAction>,
    val clearAll: RecentsAction,
    val footerFocused: List<RecentsFooterItem>,
    val footerGlobal: List<RecentsFooterItem>,
)

// Pure state and control resolver for RecentsOverlay (shared by dual-pane and single-pane layouts).
object RecentsState {
    fun launchTargetDisplay(tab: RecentsTab, overlayDisplay: Int): Int = when (tab) {
        RecentsTab.TOP -> AynActions.TOP
        RecentsTab.BOTTOM -> AynActions.BOTTOM
        RecentsTab.ALL -> overlayDisplay
    }

    fun otherDisplay(display: Int): Int =
        if (display == AynActions.BOTTOM) AynActions.TOP else AynActions.BOTTOM

    fun screenName(display: Int): String =
        if (display == AynActions.BOTTOM) "Bottom" else "Top"

    fun screenShort(display: Int): String =
        if (display == AynActions.BOTTOM) "Bot" else "Top"

    fun stepTab(current: RecentsTab, delta: Int): RecentsTab {
        val tabs = RecentsTab.entries
        return tabs[Stratified.linear(tabs.indexOf(current), tabs.size, delta, NavPolicy.freshWrap)]
    }

    fun stepIndex(current: Int, count: Int, delta: Int, wrap: Boolean): Int =
        Stratified.linear(current, count, delta, wrap)

    internal fun canActivate(enabled: Boolean) = NavScope.LIST.action(NavIntent.ACTIVATE, enabled) == NavAction.SELECT

    fun initialSelectionIndex(
        items: List<RecentsItem>,
        overlayDisplay: Int,
        hasQuery: Boolean,
    ): Int {
        if (hasQuery || items.size < 2) return 0
        val firstTask = (items[0] as? RecentsItem.TaskItem)?.task ?: return 0
        // PiP sits on top in z-order even when user opens Recents specifically to restore it,
        // so only skip the first item when it is a fullscreen visible app on this screen.
        return if (firstTask.visible && !firstTask.pinned && firstTask.display == overlayDisplay) 1 else 0
    }

    fun resolveSelectionIndex(
        prevItems: List<RecentsItem>,
        prevIndex: Int,
        nextItems: List<RecentsItem>,
        keepSelection: Boolean,
    ): Int {
        if (nextItems.isEmpty() || !keepSelection) return 0
        val prev = prevItems.getOrNull(prevIndex)
        if (prev != null) {
            val matched = when (prev) {
                is RecentsItem.TaskItem -> nextItems.indexOfFirst {
                    it is RecentsItem.TaskItem && it.task.rootId == prev.task.rootId
                }
                is RecentsItem.AppItem -> nextItems.indexOfFirst {
                    it is RecentsItem.AppItem && it.app.pkg == prev.app.pkg
                }
            }
            if (matched >= 0) return matched
        }
        return prevIndex.coerceIn(0, nextItems.lastIndex)
    }

    fun resolveBack(
        clearConfirmPending: Boolean,
        imeActive: Boolean,
        hasQuery: Boolean,
    ): RecentsBackOutcome = when {
        clearConfirmPending && NavScope.MODAL.back == NavAction.DISMISS -> RecentsBackOutcome.CANCEL_CLEAR_CONFIRM
        imeActive && NavScope.EDITOR.back == NavAction.FINISH -> RecentsBackOutcome.EXIT_IME
        hasQuery -> RecentsBackOutcome.CLEAR_QUERY
        NavScope.LIST.back == NavAction.PARENT -> RecentsBackOutcome.DISMISS
        else -> error("Unsupported Recents parent action")
    }

    fun resolveControls(
        selected: RecentsItem?,
        activeTab: RecentsTab,
        overlayDisplay: Int,
        lockedDisplay: Int?,
        lockedPkgs: Set<String>,
        favoritePkgs: Set<String>,
        clearableCount: Int,
        clearConfirmPending: Boolean,
        imeActive: Boolean,
        hasQuery: Boolean,
        dualPane: Boolean,
    ): RecentsControlsModel {
        val primary: RecentsAction?
        val secondary: List<RecentsAction>

        when (selected) {
            is RecentsItem.TaskItem -> {
                val task = selected.task
                val onLocked = lockedDisplay != null && task.display == lockedDisplay
                val appLocked = task.pkg in lockedPkgs
                val moveBlocked = lockedDisplay != null
                val closeBlocked = appLocked || onLocked
                val targetName = screenName(otherDisplay(task.display))
                primary = RecentsAction(
                    id = RecentsActionId.PRIMARY,
                    glyph = PromptGlyph.A,
                    label = if (task.pinned) "Restore PiP" else "Switch",
                    compactLabel = if (task.pinned) "Restore" else "Switch",
                    tone = if (onLocked) RecentsButtonTone.DISABLED else RecentsButtonTone.CTA,
                    enabled = canActivate(!onLocked),
                )
                secondary = listOf(
                    RecentsAction(
                        id = RecentsActionId.LOCK,
                        glyph = PromptGlyph.L2L3,
                        label = if (appLocked) "Unlock app" else "Lock app",
                        compactLabel = if (appLocked) "Unlock" else "Lock",
                        tone = if (appLocked) RecentsButtonTone.ACTIVE else RecentsButtonTone.STANDARD,
                        enabled = true,
                    ),
                    RecentsAction(
                        id = RecentsActionId.MOVE_OR_LAUNCH_OTHER,
                        glyph = PromptGlyph.START,
                        label = "Move to $targetName",
                        compactLabel = "→ $targetName",
                        tone = if (moveBlocked) RecentsButtonTone.DISABLED else RecentsButtonTone.STANDARD,
                        enabled = !moveBlocked,
                    ),
                    RecentsAction(
                        id = RecentsActionId.APP_INFO,
                        glyph = PromptGlyph.SELECT,
                        label = "App info",
                        compactLabel = "Info",
                        tone = RecentsButtonTone.STANDARD,
                        enabled = true,
                    ),
                    RecentsAction(
                        id = RecentsActionId.CLOSE,
                        glyph = PromptGlyph.X,
                        label = "Close app",
                        compactLabel = "Close",
                        tone = if (closeBlocked) RecentsButtonTone.DISABLED else RecentsButtonTone.DANGER,
                        enabled = !closeBlocked,
                    ),
                )
            }
            is RecentsItem.AppItem -> {
                val primaryDisp = launchTargetDisplay(activeTab, overlayDisplay)
                val otherDisp = otherDisplay(primaryDisp)
                val primaryName = screenName(primaryDisp)
                val otherName = screenName(otherDisp)
                val primaryShort = screenShort(primaryDisp)
                val primaryBlocked = lockedDisplay == primaryDisp
                val otherBlocked = lockedDisplay == otherDisp
                val isFav = selected.pkg in favoritePkgs
                primary = RecentsAction(
                    id = RecentsActionId.PRIMARY,
                    glyph = PromptGlyph.A,
                    label = "Launch on $primaryName",
                    compactLabel = "Open $primaryShort",
                    tone = if (primaryBlocked) RecentsButtonTone.DISABLED else RecentsButtonTone.CTA,
                    enabled = canActivate(!primaryBlocked),
                )
                secondary = listOf(
                    RecentsAction(
                        id = RecentsActionId.FAVORITE,
                        glyph = PromptGlyph.L2L3,
                        label = if (isFav) "Unfavorite" else "Favorite",
                        compactLabel = if (isFav) "Unfav" else "Fav",
                        tone = if (isFav) RecentsButtonTone.ACTIVE else RecentsButtonTone.STANDARD,
                        enabled = true,
                    ),
                    RecentsAction(
                        id = RecentsActionId.MOVE_OR_LAUNCH_OTHER,
                        glyph = PromptGlyph.START,
                        label = "Launch on $otherName",
                        compactLabel = "→ $otherName",
                        tone = if (otherBlocked) RecentsButtonTone.DISABLED else RecentsButtonTone.STANDARD,
                        enabled = !otherBlocked,
                    ),
                    RecentsAction(
                        id = RecentsActionId.APP_INFO,
                        glyph = PromptGlyph.SELECT,
                        label = "App info",
                        compactLabel = "Info",
                        tone = RecentsButtonTone.STANDARD,
                        enabled = true,
                    ),
                )
            }
            null -> {
                primary = null
                secondary = emptyList()
            }
        }

        val confirmActive = clearConfirmPending && clearableCount > 0
        val clearAll = when {
            confirmActive -> RecentsAction(
                id = RecentsActionId.CLEAR_ALL,
                glyph = PromptGlyph.R2R3,
                label = if (hasQuery) "Confirm $clearableCount matches" else "Confirm clear $clearableCount",
                compactLabel = "Confirm $clearableCount",
                tone = RecentsButtonTone.CONFIRM,
                enabled = true,
            )
            clearableCount > 0 -> RecentsAction(
                id = RecentsActionId.CLEAR_ALL,
                glyph = PromptGlyph.R2R3,
                label = if (hasQuery) "Clear $clearableCount matches" else "Clear $clearableCount",
                compactLabel = "Clear $clearableCount",
                tone = RecentsButtonTone.DANGER,
                enabled = true,
            )
            else -> RecentsAction(
                id = RecentsActionId.CLEAR_ALL,
                glyph = PromptGlyph.R2R3,
                label = "Clear all",
                compactLabel = "Clear",
                tone = RecentsButtonTone.DISABLED,
                enabled = false,
            )
        }

        val backLabel = when (resolveBack(confirmActive, imeActive, hasQuery)) {
            RecentsBackOutcome.CANCEL_CLEAR_CONFIRM -> "Cancel"
            RecentsBackOutcome.EXIT_IME -> "Hide KB"
            RecentsBackOutcome.CLEAR_QUERY -> "Clear"
            RecentsBackOutcome.DISMISS -> NavScope.LIST.back.label
        }

        val footerFocused = if (confirmActive) {
            listOf(
                RecentsFooterItem(
                    kind = RecentsFooterKind.CLEAR,
                    glyph = PromptGlyph.R2R3,
                    label = clearAll.label,
                    danger = true,
                ),
                RecentsFooterItem(
                    kind = RecentsFooterKind.BACK,
                    glyph = PromptGlyph.B,
                    label = backLabel,
                ),
            )
        } else {
            buildList {
                if (dualPane && selected != null) {
                    add(RecentsFooterItem(RecentsFooterKind.NAVIGATE, PromptGlyph.DPAD, "Move"))
                }
                add(RecentsFooterItem(RecentsFooterKind.BACK, PromptGlyph.B, backLabel))
            }
        }

        val searchLabel = when {
            !imeActive -> "Search"
            hasQuery -> "Clear"
            else -> "Hide KB"
        }

        val footerGlobal = if (confirmActive) {
            emptyList()
        } else {
            listOf(
                RecentsFooterItem(RecentsFooterKind.TAB, PromptGlyph.L1R1, "Tab"),
                RecentsFooterItem(
                    kind = RecentsFooterKind.SEARCH,
                    glyph = PromptGlyph.Y,
                    label = searchLabel,
                ),
            )
        }

        return RecentsControlsModel(
            primary = primary,
            secondary = secondary,
            clearAll = clearAll,
            footerFocused = footerFocused,
            footerGlobal = footerGlobal,
        )
    }
}
