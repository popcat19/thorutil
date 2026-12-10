// Purpose: Resolve install defaults and profile selections without activating features.
package dev.popcat19.thorutil.onboarding

internal enum class Profile(val label: String) {
    STOCK("Stock-like"),
    THORUTIL("ThorUtil"),
}

internal enum class ProfileState(val id: String, val label: String, val selection: Profile? = null) {
    PENDING("pending", "Not set up"),
    UNSELECTED("unselected", "No profile selected"),
    STOCK("stock", Profile.STOCK.label, Profile.STOCK),
    THORUTIL("thorutil", Profile.THORUTIL.label, Profile.THORUTIL),
}

internal enum class ProfileAction { APPLY_STOCK, APPLY_THORUTIL, NOT_NOW, RESET }

internal enum class ProfileOption(val key: String, val label: String) {
    ROTATE_DPAD("mouse_rotate_dpad", "Rotate D-pad in portrait mouse mode"),
    HIDE_CURSOR("mouse_idle_hide", "Hide the idle mouse cursor"),
    REVERSE_PORTRAIT("rotation_reverse_in_cycle", "Include Reverse Portrait in the rotation tile and hint"),
    ;

    fun enabled(profile: Profile?, explicit: Boolean?) = explicit ?: (profile == Profile.THORUTIL)
}

internal object ProfilePolicy {
    fun state(stored: String?, legacy: Boolean) = ProfileState.entries.firstOrNull { it.id == stored }
        ?: if (legacy) ProfileState.UNSELECTED else ProfileState.PENDING

    fun transition(current: ProfileState, action: ProfileAction): ProfileState = when (action) {
        ProfileAction.APPLY_STOCK -> ProfileState.STOCK
        ProfileAction.APPLY_THORUTIL -> ProfileState.THORUTIL
        ProfileAction.NOT_NOW -> if (current == ProfileState.PENDING) ProfileState.UNSELECTED else current
        ProfileAction.RESET -> ProfileState.UNSELECTED
    }
}
