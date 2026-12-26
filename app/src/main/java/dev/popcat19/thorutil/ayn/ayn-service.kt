package dev.popcat19.thorutil.ayn

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import dev.popcat19.thorutil.Priv

// Purpose: Read and change whether the AYN key accessibility service is enabled.
object AynService {
    private const val KEY = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES

    private fun id(ctx: Context) = ComponentName(ctx, AynKeyService::class.java).flattenToString()

    private fun list(ctx: Context): List<String> =
        (Settings.Secure.getString(ctx.contentResolver, KEY) ?: "").split(':').filter { it.isNotBlank() }

    fun enabled(ctx: Context) = id(ctx) in list(ctx)

    // Shell holds WRITE_SECURE_SETTINGS, so no trip through the accessibility settings page.
    fun set(ctx: Context, on: Boolean): Boolean {
        val me = id(ctx)
        val next = list(ctx).filter { it != me } + if (on) listOf(me) else emptyList()
        val v = next.joinToString(":").filter { it.isLetterOrDigit() || it in "._/:$" }
        val cmd = if (v.isEmpty()) "settings delete secure $KEY" else "settings put secure $KEY '$v'"
        return Priv.sh("$cmd && settings put secure accessibility_enabled 1").code == 0
    }
}
