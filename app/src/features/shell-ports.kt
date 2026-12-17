package dev.popcat19.thorutil.features

import android.content.Context
import android.view.KeyEvent
import dev.popcat19.thorutil.recents.RecentsTask

// Purpose: Share input ownership and shell operations without coupling UI implementations.
internal data class InputKey(val deviceId: Int, val keyCode: Int, val scanCode: Int)

internal data class BackSession(val seq: Long, val attached: Boolean) {
    fun isCurrent(shown: Long, pending: Long?): Boolean = shown == seq || !attached && pending == seq
}

internal interface RecentsPort {
    fun isOpen(): Boolean
    fun attachedSession(): Long?
    fun backSession(): BackSession?
    fun hasBackSession(session: BackSession): Boolean
    fun cancelBackSession(seq: Long)
    fun dismissOnDisplay(display: Int)
    fun toggle(ctx: Context, display: Int? = null)
    fun open(ctx: Context, display: Int? = null)
    fun dismiss(releaseInput: Boolean = true)
    fun onDisplayChanged()
    fun onBack(seq: Long)
    fun selectedVolumeStep(ctx: Context, seq: Long, delta: Int): (() -> Boolean)?
    fun setBackModifierHeld(held: Boolean)
    fun consumeBackModifierUsed(): Boolean
    fun stopReplacedKeyRepeat(key: InputKey, seq: Long)
    fun onKeyEvent(ctx: Context, e: KeyEvent, key: InputKey, seq: Long): Boolean
}

internal interface PointerPort {
    val active: Boolean
    val routesToTop: Boolean
    fun ignoresBottomTouch(timestamp: Long): Boolean
    fun toggleFromShortcut(context: Context, absolute: Boolean = false)
    fun gamepadKey(code: Int, pressed: Boolean, sharedKeys: Boolean = false): Boolean
}

internal interface HomePort {
    fun consumeBack(display: Int): Boolean
    fun refreshTasksIfLive(tasks: List<RecentsTask>)
    fun refreshThemeIfLive()
    fun sync(ctx: Context)
    fun set(ctx: Context, on: Boolean)
}
