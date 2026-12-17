// Purpose: Keep named upper-panel profiles separate from the explicitly enabled selection.
package dev.popcat19.thorutil.amoled

import android.content.Context
import android.os.Build
import dev.popcat19.thorutil.KeeperService

internal const val FIRMWARE = "Thor_V1.0.0.377_20260206_165408_user"

internal object ProfileStore {
    private const val ACTIVE = "active"
    private const val PREFIX = "profile:"
    fun prefs(ctx: Context) = ctx.createDeviceProtectedStorageContext()
        .getSharedPreferences("upper_gamma", Context.MODE_PRIVATE)

    fun active(ctx: Context) = prefs(ctx).getString(ACTIVE, null)
    fun requested(ctx: Context) = Build.DISPLAY == FIRMWARE && active(ctx) != null

    fun read(ctx: Context, name: String): GammaProfile? = prefs(ctx).getString(PREFIX + name, null)?.let {
        runCatching { GammaProfile.parse(it) }.getOrNull()?.takeIf { profile -> profile.name == name }
    }

    fun list(ctx: Context) = prefs(ctx).all.keys.filter { it.startsWith(PREFIX) }
        .sorted().mapNotNull { read(ctx, it.removePrefix(PREFIX)) }

    fun save(ctx: Context, profile: GammaProfile) {
        prefs(ctx).edit().putString(PREFIX + profile.name, profile.json()).apply()
        if (profile.name == active(ctx)) KeeperService.sync(ctx)
    }

    fun select(ctx: Context, name: String?) {
        require(name == null || read(ctx, name) != null)
        prefs(ctx).edit().putString(ACTIVE, name).apply()
        KeeperService.sync(ctx)
    }

    fun delete(ctx: Context, name: String) {
        val enabled = name == active(ctx)
        val edit = prefs(ctx).edit().remove(PREFIX + name)
        if (enabled) edit.remove(ACTIVE)
        edit.apply()
        if (enabled) KeeperService.sync(ctx)
    }
}
