package dev.popcat19.thorutil

import android.view.KeyEvent
import dev.popcat19.thorutil.pmd.SettingsNavDir
import org.junit.Assert.assertEquals
import org.junit.Test

// Purpose: Guard balanced synthetic D-pad pairs when the stick moves or repeats.
class SettingsKeysTest {
    @Test
    fun eachStickStepSendsOneDownAndUpEvenOnRepeat() {
        val codes = mapOf(
            SettingsNavDir.LEFT to KeyEvent.KEYCODE_DPAD_LEFT,
            SettingsNavDir.RIGHT to KeyEvent.KEYCODE_DPAD_RIGHT,
            SettingsNavDir.UP to KeyEvent.KEYCODE_DPAD_UP,
            SettingsNavDir.DOWN to KeyEvent.KEYCODE_DPAD_DOWN,
        )
        for (dir in SettingsNavDir.entries) {
            val code = codes.getValue(dir)
            val pair = listOf(KeyEvent.ACTION_DOWN to code, KeyEvent.ACTION_UP to code)
            val events = mutableListOf<Pair<Int, Int>>()
            repeat(2) { sendStickDpad(dir) { action, key -> events.add(action to key) } }
            assertEquals(pair + pair, events)
        }
    }
}
