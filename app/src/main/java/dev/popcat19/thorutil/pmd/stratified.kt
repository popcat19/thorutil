package dev.popcat19.thorutil.pmd

import android.view.KeyEvent
import kotlin.math.abs

// Purpose: Interpret the pinned Stratified policy for Compose, Home and native lists.

enum class CardLevel { CARDS, INSIDE }
internal enum class NavIntent { ACTIVATE, BACK, QUICK, EXPAND, PREVIOUS, NEXT }
internal enum class RailEffect { ROW, RAIL, NUMBER, BROWSE, PARENT, STAY, DECREASE, INCREASE }
internal data class CardPosition(val col: Int, val row: Int)

internal val CardLevel.scope: NavScope
    get() = if (this == CardLevel.CARDS) NavScope.CARDS else NavScope.INSIDE

internal fun NavScope.action(input: NavIntent?, enabled: Boolean = true): NavAction? = when (input) {
    NavIntent.ACTIVATE -> activate.takeIf { enabled }
    NavIntent.BACK -> back
    else -> null
}

internal object Stratified {
    fun intent(code: Int): NavIntent? = when (code) {
        KeyEvent.KEYCODE_BUTTON_A -> NavPolicy.south
        KeyEvent.KEYCODE_BUTTON_B -> NavPolicy.east
        KeyEvent.KEYCODE_BUTTON_X -> NavPolicy.west
        KeyEvent.KEYCODE_BUTTON_Y -> NavPolicy.north
        KeyEvent.KEYCODE_BUTTON_L1 -> NavPolicy.leftShoulder
        KeyEvent.KEYCODE_BUTTON_R1 -> NavPolicy.rightShoulder
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> NavIntent.ACTIVATE
        KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK -> NavIntent.BACK
        else -> null
    }

    fun glyph(input: NavIntent): PromptGlyph = when (input) {
        NavPolicy.south -> PromptGlyph.A
        NavPolicy.east -> PromptGlyph.B
        NavPolicy.west -> PromptGlyph.X
        NavPolicy.north -> PromptGlyph.Y
        NavPolicy.leftShoulder, NavPolicy.rightShoulder -> PromptGlyph.L1R1
        else -> error("Unbound PMD action: $input")
    }

    // Legacy Android action switches use Xbox key names as logical slots. Preserve IME and system keys.
    fun logicalCode(code: Int): Int = when (code) {
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X,
        KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> when (intent(code)) {
            NavIntent.ACTIVATE -> KeyEvent.KEYCODE_BUTTON_A
            NavIntent.BACK -> KeyEvent.KEYCODE_BUTTON_B
            NavIntent.QUICK -> KeyEvent.KEYCODE_BUTTON_X
            NavIntent.EXPAND -> KeyEvent.KEYCODE_BUTTON_Y
            NavIntent.PREVIOUS -> KeyEvent.KEYCODE_BUTTON_L1
            NavIntent.NEXT -> KeyEvent.KEYCODE_BUTTON_R1
            null -> code
        }
        else -> code
    }

    fun boundGlyph(slot: PromptGlyph): PromptGlyph = when (slot) {
        PromptGlyph.A -> glyph(NavIntent.ACTIVATE)
        PromptGlyph.B -> glyph(NavIntent.BACK)
        PromptGlyph.X -> glyph(NavIntent.QUICK)
        PromptGlyph.Y -> glyph(NavIntent.EXPAND)
        else -> slot
    }

    fun direction(code: Int): PmdDirection? = when (code) {
        KeyEvent.KEYCODE_DPAD_UP -> PmdDirection.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> PmdDirection.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> PmdDirection.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> PmdDirection.RIGHT
        else -> null
    }

    fun wrap(repeat: Boolean) = if (repeat) NavPolicy.repeatWrap else NavPolicy.freshWrap

    fun linear(index: Int, count: Int, delta: Int, wrap: Boolean): Int {
        if (count <= 1) return 0
        val next = index.coerceIn(0, count - 1) + delta
        return if (wrap) next.mod(count) else next.coerceIn(0, count - 1)
    }

    fun cardTarget(current: CardPosition, dir: PmdDirection, counts: List<Int>, wrap: Boolean): CardPosition {
        if (dir.vertical) {
            val count = counts.getOrNull(current.col) ?: return current
            if (count <= 1) return current
            return current.copy(row = linear(current.row, count, dir.delta, wrap))
        }
        for (distance in 1 until counts.size) {
            val candidate = current.col + distance * dir.delta
            if (!wrap && candidate !in counts.indices) break
            val col = candidate.mod(counts.size)
            if (NavPolicy.skipEmpty && counts[col] == 0) continue
            return CardPosition(col, if (NavPolicy.firstRow) 0 else current.row)
        }
        return current
    }

    fun <T> move(current: T, columns: List<List<T>>, dir: PmdDirection, wrap: Boolean): T {
        val col = columns.indexOfFirst { current in it }
        if (col < 0) return current
        val next = cardTarget(CardPosition(col, columns[col].indexOf(current)), dir, columns.map { it.size }, wrap)
        return columns[next.col][next.row]
    }

    fun <T> pane(current: T, columns: List<List<T>>, delta: Int): T {
        if (delta == 0 || columns.size <= 1) return current
        val direction = if (delta < 0) PmdDirection.LEFT else PmdDirection.RIGHT
        val count = columns.count { it.isNotEmpty() }
        if (count <= 1) return current
        val distance = abs(delta.toLong())
        val steps = if (NavPolicy.freshWrap) 1 + (distance - 1) % count else minOf(distance, count.toLong())
        var result = current
        repeat(steps.toInt()) { result = move(result, columns, direction, NavPolicy.freshWrap) }
        return result
    }

    // Android hat priority and stick exit hysteresis suppress diagonal jitter on Thor.
    fun stick(hx: Float, hy: Float, lx: Float, ly: Float, prev: PmdDirection?): PmdDirection? {
        val hat = maxOf(abs(hx), abs(hy)) >= 0.5f
        val x = if (hat) hx else lx
        val y = if (hat) hy else ly
        if (!hat) {
            if (prev != null) {
                val along = if (prev.vertical) y else x
                val across = if (prev.vertical) x else y
                if (along * prev.delta >= 0.30f && abs(along) >= abs(across) * 0.7f) return prev
            }
            if (maxOf(abs(x), abs(y)) < NavPolicy.threshold) return null
        }
        return if (abs(y) >= abs(x)) {
            if (y < 0) PmdDirection.UP else PmdDirection.DOWN
        } else {
            if (x < 0) PmdDirection.LEFT else PmdDirection.RIGHT
        }
    }
}
