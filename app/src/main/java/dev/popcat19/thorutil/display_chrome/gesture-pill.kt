package dev.popcat19.thorutil.display_chrome

import dev.popcat19.thorutil.Priv

// Purpose: Read the lower gesture bar window and ask SystemUI to hide it again.
internal class GesturePill(
    private val shell: (String) -> Priv.Result = Priv::sh,
    private val pause: (Long) -> Unit = Thread::sleep,
) {
    enum class Bar { HIDDEN, SHOWN, UNSUPPORTED }

    fun bar(): Bar? {
        val result = shell(PROBE)
        if (result.code != 0) return null
        val fields = result.out.trim().split(Regex("\\s+"))
        return when {
            fields.first() != "mode=2" -> if (fields.first().matches(Regex("mode=[01]"))) Bar.UNSUPPORTED else null
            fields.size != 2 -> null
            fields[1] == "mViewVisibility=0x0" -> Bar.SHOWN
            fields[1] == "mViewVisibility=0x4" || fields[1] == "mViewVisibility=0x8" -> Bar.HIDDEN
            else -> null
        }
    }

    // Returns the state after at most one nudge. A hidden or unreadable bar is never written to.
    fun hide(onNudge: () -> Unit = {}): Bar? {
        val before = bar()
        if (before != Bar.SHOWN) return before
        onNudge()
        if (shell(NUDGE).code != 0) return bar()
        repeat(4) {
            pause(300L)
            val now = bar()
            if (now != Bar.SHOWN) return now
        }
        return Bar.SHOWN
    }

    companion object {
        const val PROBE = "echo \"mode=\$(settings get secure navigation_mode)\"; dumpsys window windows | " +
            "sed -n '/Window #.*NavigationBar4}:/,/mViewVisibility=/p' | grep -o 'mViewVisibility=0x[0-9a-f]*'"

        // Firmware .377 SystemUI hides the lower bar in gesture mode whenever this key changes, whatever its value.
        // The key also blocks lower edge-back at 1, so put the original back and never introduce a 1.
        const val NUDGE = "k=second_disable_back_gesture; v=\$(settings get global \$k); case \"\$v\" in " +
            "null) settings put global \$k 0; sleep 0.2; settings delete global \$k;; " +
            "0|1) settings delete global \$k; sleep 0.2; settings put global \$k \$v;; " +
            "*) false;; esac"
    }
}
