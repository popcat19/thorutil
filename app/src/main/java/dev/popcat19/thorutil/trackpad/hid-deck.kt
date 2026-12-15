package dev.popcat19.thorutil.trackpad

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import dev.popcat19.thorutil.pmd.PmdFonts
import dev.popcat19.thorutil.pmd.PmdPalette
import dev.popcat19.thorutil.pmd.PmdPrompts

// Purpose: Keep a relative trackpad and held controls above the lower-screen IME.
@SuppressLint("ViewConstructor")
internal class HidDeck(
    ctx: Context,
    private val palette: PmdPalette,
    pad: View,
    send: (String) -> Unit,
    private val mouse: (Boolean, Boolean) -> Unit,
    exit: () -> Unit,
) : LinearLayout(ctx) {
    private val keys = HidKeys(send)
    private val ime = ctx.getSystemService(InputMethodManager::class.java)
    private var connection: Connection? = null
    private var initialShow = true

    init {
        orientation = VERTICAL
        isFocusableInTouchMode = true
        val bar = LinearLayout(ctx)
        bar.isMotionEventSplittingEnabled = true
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, dp(54)))
        fun button(label: String, action: ((Boolean) -> Unit)? = null, click: (() -> Unit)? = null) {
            val view = TextView(ctx).apply {
                text = label
                typeface = PmdFonts.fredokaTypeface(ctx, 500)
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(palette.base05Argb)
                background = GradientDrawable().apply {
                    setColor(palette.base01Argb)
                    cornerRadius = dp(10).toFloat()
                }
                if (click != null) setOnClickListener { click() }
                if (action != null) setOnClickListener {
                    // Accessibility activates a tap. Physical holds already sent their down event.
                    if (!isPressed) action(true)
                    action(false)
                }
                if (action != null) setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            v.isPressed = true
                            v.alpha = 0.55f
                            action(true)
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            if (event.actionMasked == MotionEvent.ACTION_UP) v.performClick() else action(false)
                            v.isPressed = false
                            v.alpha = 1f
                        }
                    }
                    true
                }
            }
            bar.addView(view, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) })
        }
        button("Ctrl", { keys.toolbar(29, it) })
        button("Shift", { keys.toolbar(42, it) })
        button("Alt", { keys.toolbar(56, it) })
        button("Space", { keys.toolbar(57, it) })
        button("Left", { mouse(false, it) })
        button("Right", { mouse(true, it) })
        button("IME", click = {
            if (rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true) hideIme() else showIme()
        })
        button("Exit", click = exit)
        addView(pad, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        setOnApplyWindowInsetsListener { _, insets ->
            val space = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
            setPadding(space.left, space.top, space.right, space.bottom)
            insets
        }
    }

    private fun dp(value: Int) = PmdPrompts.dp(context, value)

    private fun showIme() {
        requestFocus()
        post {
            if (isAttachedToWindow && hasWindowFocus() && hasFocus()) {
                ime.restartInput(this)
                ime.showSoftInput(this, 0)
            }
        }
    }

    private fun hideIme() {
        if (ime.isActive(this)) ime.hideSoftInputFromWindow(windowToken, 0)
        keys.reset()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            keys.reset()
            mouse(false, false)
            mouse(true, false)
        } else if (initialShow) {
            initialShow = false
            showIme()
        }
    }

    override fun onDetachedFromWindow() {
        hideIme()
        connection?.closeConnection()
        super.onDetachedFromWindow()
    }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        outAttrs.imeOptions = EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_FULLSCREEN
        outAttrs.initialSelStart = 0
        outAttrs.initialSelEnd = 0
        connection?.closeConnection()
        return Connection().also { connection = it }
    }

    private inner class Connection : BaseInputConnection(this@HidDeck, true) {
        private var composing = ""
        private fun active() = connection === this && isAttachedToWindow && hasWindowFocus()

        override fun closeConnection() {
            if (connection !== this) return
            connection = null
            composing = ""
            keys.reset()
            super.closeConnection()
        }

        override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
            if (!active()) return false
            composing = text.toString()
            return true
        }

        override fun finishComposingText() = commitText(composing, 1)

        override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
            composing = ""
            return active() && keys.text(text)
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (!active() || event.action !in KeyEvent.ACTION_DOWN..KeyEvent.ACTION_UP) return false
            return keys.event(event.keyCode, event.action == KeyEvent.ACTION_DOWN, KeyEvent.normalizeMetaState(event.metaState))
        }

        override fun performEditorAction(actionCode: Int) = commitText("\n", 1)

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            if (!active() || beforeLength !in 0..4096 || afterLength !in 0..4096) return false
            repeat(beforeLength) { keys.tap(14) }
            repeat(afterLength) { keys.tap(111) }
            return true
        }

        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int) =
            deleteSurroundingText(beforeLength, afterLength)
    }
}
