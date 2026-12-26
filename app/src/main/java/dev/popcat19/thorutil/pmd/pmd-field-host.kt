package dev.popcat19.thorutil.pmd

import android.content.Context

// Purpose: Let the app observe text fields and fix keyboard placement without PMD knowing how.
interface PmdFieldHost {
    fun log(event: String, fields: Map<String, Any?>) = Unit
    fun keyboardTarget(ctx: Context): String = "none"

    // Calls back, from any thread, only when the keyboard was asked to move.
    fun retargetKeyboard(ctx: Context, done: (Boolean) -> Unit) = Unit

    companion object {
        @Volatile
        var current: PmdFieldHost = object : PmdFieldHost {}
    }
}
