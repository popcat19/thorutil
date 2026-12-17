package dev.popcat19.thorutil.trackpad

import android.view.KeyEvent

// Purpose: Combine D-pad, IME and toolbar holds into one evdev keyboard stream.
internal class HidKeys(private val send: (String) -> Unit) {
    private val held = mutableMapOf<Int, Int>()
    private val temporary = mutableMapOf<Int, List<Int>>()

    private fun change(key: Int, source: Int, down: Boolean) {
        val old = held[key] ?: 0
        val next = if (down) old or source else old and source.inv()
        if (next == 0) held.remove(key) else held[key] = next
        if ((next == 0) != (old == 0)) send("key $key ${if (down) 1 else 0}")
    }

    fun toolbar(key: Int, down: Boolean) = change(key, BAR, down)

    fun dpad(code: Int, down: Boolean): Boolean {
        if (code !in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) return false
        change(checkNotNull(evdev(code)), DPAD, down)
        return true
    }

    fun event(code: Int, down: Boolean, meta: Int): Boolean {
        val key = evdev(code) ?: return false
        if (down && modifiers.none { key == it.left || key == it.right } && key !in temporary) {
            val added = modifiers.filter { meta and it.mask != 0 && it.left !in held && it.right !in held }
                .map { it.left }
            added.forEach { change(it, META, true) }
            temporary[key] = added
        }
        change(key, IME, down)
        if (!down) temporary.remove(key)?.asReversed()?.forEach { change(it, META, false) }
        return true
    }

    fun tap(key: Int) {
        change(key, TEXT, true)
        change(key, TEXT, false)
    }

    fun text(value: CharSequence): Boolean {
        // Reject unsupported text before emitting any part of a commit.
        if (value.length > 4096 || value.any { it !in ' '..'~' && it !in "\t\r\n\b" }) return false
        for (ch in value.toString().replace("\r\n", "\n").replace('\r', '\n')) {
            val shifted = SHIFT.indexOf(ch)
            if (shifted >= 0) change(42, TEXT, true)
            tap(if (ch == ' ') 57 else 2 + if (shifted >= 0) shifted else PLAIN.indexOf(ch))
            if (shifted >= 0) change(42, TEXT, false)
        }
        return true
    }

    fun reset(keepDpad: Boolean = false) {
        val release = if (keepDpad) DPAD.inv() else -1
        held.keys.toList().asReversed().forEach { change(it, release, false) }
        temporary.clear()
    }

    private data class Modifier(val mask: Int, val left: Int, val right: Int)

    companion object {
        private const val BAR = 1
        private const val IME = 2
        private const val META = 4
        private const val TEXT = 8
        private const val DPAD = 16
        private const val PLAIN = "1234567890-=\b\tqwertyuiop[]\n\u0000asdfghjkl;'`\u0000\\zxcvbnm,./"
        private const val SHIFT = "!@#$%^&*()_+\u0000\u0000QWERTYUIOP{}\u0000\u0000ASDFGHJKL:\"~\u0000|ZXCVBNM<>?"
        private val modifiers = listOf(
            Modifier(KeyEvent.META_SHIFT_ON, 42, 54), Modifier(KeyEvent.META_CTRL_ON, 29, 97),
            Modifier(KeyEvent.META_ALT_ON, 56, 100), Modifier(KeyEvent.META_META_ON, 125, 126),
        )

        fun printableCode(ch: Char): Int? = PLAIN.indexOf(ch).takeIf { it >= 0 }?.plus(2)

        fun evdev(code: Int): Int? = when (code) {
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> PLAIN.indexOf('a' + (code - KeyEvent.KEYCODE_A)) + 2
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> code - KeyEvent.KEYCODE_1 + 2
            in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F10 -> code - KeyEvent.KEYCODE_F1 + 59
            KeyEvent.KEYCODE_F11 -> 87
            KeyEvent.KEYCODE_F12 -> 88
            KeyEvent.KEYCODE_0 -> 11
            KeyEvent.KEYCODE_ESCAPE -> 1
            KeyEvent.KEYCODE_MINUS -> 12
            KeyEvent.KEYCODE_EQUALS -> 13
            KeyEvent.KEYCODE_DEL -> 14
            KeyEvent.KEYCODE_TAB -> 15
            KeyEvent.KEYCODE_LEFT_BRACKET -> 26
            KeyEvent.KEYCODE_RIGHT_BRACKET -> 27
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> 28
            KeyEvent.KEYCODE_CTRL_LEFT -> 29
            KeyEvent.KEYCODE_SEMICOLON -> 39
            KeyEvent.KEYCODE_APOSTROPHE -> 40
            KeyEvent.KEYCODE_GRAVE -> 41
            KeyEvent.KEYCODE_SHIFT_LEFT -> 42
            KeyEvent.KEYCODE_BACKSLASH -> 43
            KeyEvent.KEYCODE_COMMA -> 51
            KeyEvent.KEYCODE_PERIOD -> 52
            KeyEvent.KEYCODE_SLASH -> 53
            KeyEvent.KEYCODE_SHIFT_RIGHT -> 54
            KeyEvent.KEYCODE_ALT_LEFT -> 56
            KeyEvent.KEYCODE_SPACE -> 57
            KeyEvent.KEYCODE_CAPS_LOCK -> 58
            KeyEvent.KEYCODE_CTRL_RIGHT -> 97
            KeyEvent.KEYCODE_ALT_RIGHT -> 100
            KeyEvent.KEYCODE_MOVE_HOME -> 102
            KeyEvent.KEYCODE_DPAD_UP -> 103
            KeyEvent.KEYCODE_PAGE_UP -> 104
            KeyEvent.KEYCODE_DPAD_LEFT -> 105
            KeyEvent.KEYCODE_DPAD_RIGHT -> 106
            KeyEvent.KEYCODE_MOVE_END -> 107
            KeyEvent.KEYCODE_DPAD_DOWN -> 108
            KeyEvent.KEYCODE_PAGE_DOWN -> 109
            KeyEvent.KEYCODE_INSERT -> 110
            KeyEvent.KEYCODE_FORWARD_DEL -> 111
            KeyEvent.KEYCODE_META_LEFT -> 125
            KeyEvent.KEYCODE_META_RIGHT -> 126
            else -> null
        }
    }
}
