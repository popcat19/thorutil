// Purpose: Persist install origin and profile selection in device-protected preferences.
package dev.popcat19.thorutil.onboarding

import android.content.SharedPreferences

internal object ProfileStore {
    private const val LEGACY_DEFAULTS = "onboarding_legacy_defaults"
    private const val PROFILE_STATE = "onboarding_profile"

    fun initialized(prefs: SharedPreferences) = prefs.contains(LEGACY_DEFAULTS)

    fun initialize(
        prefs: SharedPreferences,
        firstInstall: Long,
        lastUpdate: Long,
        onFresh: SharedPreferences.Editor.() -> Unit = {},
    ) {
        if (initialized(prefs)) return
        // Install times also distinguish upgrades that never wrote a preference.
        val legacy = prefs.all.isNotEmpty() || (firstInstall > 0 && lastUpdate > firstInstall)
        // Persist fresh defaults with the marker so an interrupted start cannot skip them.
        val editor = prefs.edit().putBoolean(LEGACY_DEFAULTS, legacy)
        if (!legacy) editor.onFresh()
        editor.apply()
    }

    fun legacyDefaults(prefs: SharedPreferences) = prefs.getBoolean(LEGACY_DEFAULTS, false)

    fun state(prefs: SharedPreferences) =
        ProfilePolicy.state(prefs.getString(PROFILE_STATE, null), legacyDefaults(prefs))

    fun update(prefs: SharedPreferences, action: ProfileAction) {
        val current = state(prefs)
        val next = ProfilePolicy.transition(current, action)
        if (next != current) prefs.edit().putString(PROFILE_STATE, next.id).apply()
    }

    fun legacyToggle(prefs: SharedPreferences, key: String) =
        prefs.getBoolean(key, legacyDefaults(prefs))

    fun profileToggle(prefs: SharedPreferences, option: ProfileOption) =
        option.enabled(state(prefs).selection, explicitOption(prefs, option))

    fun explicitOption(prefs: SharedPreferences, option: ProfileOption) =
        if (prefs.contains(option.key)) prefs.getBoolean(option.key, false) else null
}
