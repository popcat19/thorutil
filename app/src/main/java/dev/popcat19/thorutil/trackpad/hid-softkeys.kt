package dev.popcat19.thorutil.trackpad

import android.view.KeyEvent

// Purpose: Validate editable HID softkey rows and resolve each token to one desktop key or mouse button.
internal object HidSoftkeys {
    const val DEFAULT = "CTRL SHIFT ALT SPACE M1 M2"
    const val THINKPAD = "ESC TAB HOME END UP DEL\nCTRL SHIFT ALT LEFT DOWN RIGHT PGUP PGDN"
    const val MAX_LENGTH = 256
    const val ROW_LIMIT = 2
    const val KEY_LIMIT = 8

    sealed interface Key {
        val label: String
        data class Hold(override val label: String, val code: Int) : Key
        data class Symbol(override val label: String) : Key
        data class Mouse(override val label: String, val right: Boolean) : Key
    }

    private val named = buildMap<String, Key> {
        fun key(token: String, label: String, code: Int) {
            put(token, Key.Hold(label, checkNotNull(HidKeys.evdev(code))))
        }
        key("CTRL", "Ctrl", KeyEvent.KEYCODE_CTRL_LEFT)
        key("ALT", "Alt", KeyEvent.KEYCODE_ALT_LEFT)
        key("SHIFT", "Shift", KeyEvent.KEYCODE_SHIFT_LEFT)
        key("META", "Meta", KeyEvent.KEYCODE_META_LEFT)
        key("SPACE", "Space", KeyEvent.KEYCODE_SPACE)
        key("TAB", "Tab", KeyEvent.KEYCODE_TAB)
        key("ESC", "Esc", KeyEvent.KEYCODE_ESCAPE)
        key("ENTER", "Enter", KeyEvent.KEYCODE_ENTER)
        key("BS", "Bksp", KeyEvent.KEYCODE_DEL)
        key("DEL", "Del", KeyEvent.KEYCODE_FORWARD_DEL)
        key("INS", "Ins", KeyEvent.KEYCODE_INSERT)
        key("HOME", "Home", KeyEvent.KEYCODE_MOVE_HOME)
        key("END", "End", KeyEvent.KEYCODE_MOVE_END)
        key("PGUP", "PgUp", KeyEvent.KEYCODE_PAGE_UP)
        key("PGDN", "PgDn", KeyEvent.KEYCODE_PAGE_DOWN)
        key("LEFT", "←", KeyEvent.KEYCODE_DPAD_LEFT)
        key("RIGHT", "→", KeyEvent.KEYCODE_DPAD_RIGHT)
        key("UP", "↑", KeyEvent.KEYCODE_DPAD_UP)
        key("DOWN", "↓", KeyEvent.KEYCODE_DPAD_DOWN)
        for (n in 1..12) key("F$n", "F$n", KeyEvent.KEYCODE_F1 + n - 1)
        put("M1", Key.Mouse("Left", false))
        put("M2", Key.Mouse("Right", true))
    }

    private fun resolve(token: String): Key {
        named[token.uppercase()]?.let { return it }
        val ch = token.singleOrNull()
        require(ch != null && ch in '!'..'~') { "Unknown key: $token" }
        val code = HidKeys.printableCode(ch.lowercaseChar())
        return if (code != null) Key.Hold(token.uppercase(), code) else Key.Symbol(token)
    }

    fun parse(text: String): List<List<Key>> {
        require(text.length <= MAX_LENGTH) { "Layout too long" }
        val lines = text.trim().lines()
        require(lines.size <= ROW_LIMIT) { "Use at most two rows" }
        val used = mutableSetOf<Key>()
        return lines.mapIndexed { index, line ->
            require(line.isNotBlank()) { "Enter at least one key per row" }
            val tokens = line.trim().split(Regex("\\s+"))
            val limit = if (index == 0) KEY_LIMIT - 2 else KEY_LIMIT
            require(tokens.size <= limit) { "Row ${index + 1} fits $limit keys" }
            tokens.map { token ->
                val key = resolve(token)
                require(used.add(key)) { "Duplicate key: $token" }
                key
            }
        }
    }
}
