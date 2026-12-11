package dev.popcat19.thorutil.display_chrome

import dev.popcat19.thorutil.Priv

internal class GesturePill(
    private val shell: (String) -> Priv.Result = Priv::shRoot,
    private val pause: (Long) -> Unit = Thread::sleep,
) {
    enum class State { ABSENT, DISABLED, ENABLED }

    fun state(): State? = currentUser()?.let(::stateFor)

    fun setHidden(hidden: Boolean): Boolean {
        val user = currentUser() ?: return false
        val before = stateFor(user) ?: return false
        val after = if (hidden) State.ENABLED else State.DISABLED
        if (!hidden && before == State.ABSENT) return true
        if (before != after) {
            if (before == State.ABSENT) {
                val result = shell("cmd overlay fabricate --user $user --target $TARGET --name $NAME $RADIUS 0x05 0x01")
                if (result.code != 0) return false
            }
            val action = if (hidden) "enable" else "disable"
            if (shell("cmd overlay $action --user $user $ID").code != 0) return false
        }
        if (awaitOverlay(user, after)) return true
        if (hidden && before != State.ENABLED) shell("cmd overlay disable --user $user $ID")
        return false
    }

    private fun awaitOverlay(user: Int, target: State): Boolean {
        repeat(4) { attempt ->
            if (attempt > 0) pause(150L)
            if (stateFor(user) != target) return@repeat
            val radius = shell("cmd overlay lookup --user $user $TARGET $RADIUS")
            val dip = radius.out.trim().takeIf { it.endsWith("dip") }?.removeSuffix("dip")?.toDoubleOrNull()
            if (radius.code == 0 && dip != null && dip.isFinite()) {
                if (target == State.ENABLED && dip == 0.0 || target == State.DISABLED && dip > 0.0) return true
            }
        }
        return false
    }

    private fun currentUser(): Int? = shell("am get-current-user").let {
        if (it.code == 0) it.out.trim().toIntOrNull()?.takeIf { user -> user >= 0 } else null
    }

    private fun stateFor(user: Int): State? = shell("cmd overlay list --user $user $TARGET").let {
        if (it.code != 0) return null
        val lines = it.out.lineSequence().map(String::trim).toSet()
        when {
            "[x] $ID" in lines -> State.ENABLED
            "[ ] $ID" in lines -> State.DISABLED
            lines.any { it.endsWith(" $ID") } -> null
            TARGET in lines -> State.ABSENT
            else -> null
        }
    }

    private companion object {
        const val TARGET = "com.android.systemui"
        const val NAME = "ThorUtilPillProbe"
        const val ID = "com.android.shell:$NAME"
        const val RADIUS = "$TARGET:dimen/navigation_handle_radius"
    }
}
