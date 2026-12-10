package dev.popcat19.thorutil

import android.content.Context
import android.content.SharedPreferences
import dev.popcat19.thorutil.onboarding.ProfileOption
import org.json.JSONObject

object Export {
    enum class Section(val key: String, val label: String) {
        PIN("pin", "IME Pin"),
        MOUSE("mouse", "Mouse Tuning"),
        ROTATION("rotation", "Rotation"),
        PIP("pip", "Bottom PiP"),
        DENSITY("density", "Density Presets"),
        VOLUME("volume", "Volume Link"),
        FEEDBACK("feedback", "Feedback"),
        FAN("fan", "Fan Curve"),
        PERF("perf", "Adaptive Perf"),
        AYN("ayn", "AYN Combos"),
        RECENTS("recents", "Recents"),
        LAUNCHER("launcher", "Home Screen"),
        AUTOLAUNCH("autolaunch", "Boot & Background Apps"),
        THEME("theme", "PMD Theme"),
    }

    private val sections = mapOf(
        "pin_mode" to Section.PIN,
        "pin_managed" to Section.PIN,
        "ime_rebind_fix" to Section.PIN,
        "deadzone" to Section.MOUSE,
        "pointer_speed" to Section.MOUSE,
        "scroll_speed" to Section.MOUSE,
        "daemon_on_boot" to Section.MOUSE,
        "lock_suspend" to Section.MOUSE,
        ProfileOption.ROTATE_DPAD.key to Section.MOUSE,
        "mouse_ignore_touch_focus" to Section.MOUSE,
        ProfileOption.HIDE_CURSOR.key to Section.MOUSE,
        "mouse_idle_hide_s" to Section.MOUSE,
        "odin_key_first" to Section.MOUSE,
        "odin_key_second" to Section.MOUSE,
        "rotation_mode" to Section.ROTATION,
        "rotation_hint" to Section.ROTATION,
        "rotation_bottom" to Section.ROTATION,
        "rotation_lockscreen_landscape" to Section.ROTATION,
        ProfileOption.REVERSE_PORTRAIT.key to Section.ROTATION,
        "pip_fix_mode" to Section.PIP,
        "density_presets" to Section.DENSITY,
        "volume_link" to Section.VOLUME,
        "volume_offset" to Section.VOLUME,
        "app_volume_enabled" to Section.VOLUME,
        "app_volume_levels" to Section.VOLUME,
        "app_volume_back_vol" to Section.VOLUME,
        "multi_sound" to Section.VOLUME,
        "fan_managed" to Section.FAN,
        "fan_curve" to Section.FAN,
        "fan_tau" to Section.FAN,
        "fan_hyst" to Section.FAN,
        "fan_slew_up" to Section.FAN,
        "fan_slew_down" to Section.FAN,
        "fan_guard_c" to Section.FAN,
        "fan_guard_s" to Section.FAN,
        "fan_zero_battery" to Section.FAN,
        "fan_zero_off_c" to Section.FAN,
        "fan_zero_on_c" to Section.FAN,
        "perf_adaptive" to Section.PERF,
        "ayn_focus_combos" to Section.AYN,
        "ayn_focus_moves_pad" to Section.AYN,
        "ayn_home_double_recents" to Section.AYN,
        "ayn_back_gestures" to Section.AYN,
        "ayn_home_skip_bdsa" to Section.AYN,
        "ayn_screen_lock" to Section.AYN,
        "ayn_scoped_shoulders" to Section.AYN,
        Prefs.AYN_TRACKPAD_SHORTCUT to Section.AYN,
        "recents_overlay" to Section.RECENTS,
        "recents_locked_pkgs" to Section.RECENTS,
        "launcher_home" to Section.LAUNCHER,
        "launcher_favorites" to Section.LAUNCHER,
        "launcher_tags" to Section.LAUNCHER,
        "launcher_ime_dismiss" to Section.LAUNCHER,
        "autolaunch_apps" to Section.AUTOLAUNCH,
        "pmd_hue_mode" to Section.THEME,
        "pmd_hue_deg" to Section.THEME,
        "pmd_dark" to Section.THEME,
    )

    private val floats = setOf(
        "deadzone", "pointer_speed", "scroll_speed",
        "fan_tau", "fan_hyst", "fan_slew_up", "fan_slew_down", "fan_guard_c",
        "fan_zero_off_c", "fan_zero_on_c",
    )
    private const val FORMAT = 1

    fun export(ctx: Context, s: Set<Section>): String {
        val p = Prefs.prefs(ctx)
        val j = JSONObject()
        for ((k, v) in p.all) {
            val sec = section(k)
            if (sec != null && sec in s) j.put(k, v)
        }
        // Back up resolved defaults without transferring install origin or profile state.
        for ((key, value) in mapOf(
            "lock_suspend" to Prefs.lockSuspend(ctx),
            "rotation_lockscreen_landscape" to Prefs.rotationLockscreenLandscape(ctx),
            "app_volume_enabled" to Prefs.appVolumeEnabled(ctx),
            ProfileOption.ROTATE_DPAD.key to Prefs.mouseRotateDpad(ctx),
            ProfileOption.HIDE_CURSOR.key to Prefs.mouseIdleHide(ctx),
            ProfileOption.REVERSE_PORTRAIT.key to Prefs.rotationReverseInCycle(ctx),
        )) {
            if (sections[key] in s) j.put(key, value)
        }
        return JSONObject().put("app", "thorutil").put("format", FORMAT).put("prefs", j).toString(2)
    }

    internal class Import(private val values: Map<String, Any>) {
        val affectedSections = values.keys.mapNotNull(::section).toSet()

        fun apply(prefs: SharedPreferences): Int {
            if (values.isEmpty()) return 0
            val e = prefs.edit()
            for ((k, v) in values) {
                when (v) {
                    is Float -> e.putFloat(k, v)
                    is Boolean -> e.putBoolean(k, v)
                    is Int -> e.putInt(k, v)
                    is String -> e.putString(k, v)
                }
            }
            check(e.commit()) { "Could not save config" }
            return values.size
        }
    }

    internal fun stage(json: String, selected: Set<Section>): Import {
        val root = JSONObject(json)
        require(root.optString("app") == "thorutil") { "Not a ThorUtil config" }
        val j = root.getJSONObject("prefs")
        return stage(j.keys().asSequence().map { it to j.get(it) }, selected)
    }

    internal fun stage(entries: Sequence<Pair<String, Any>>, selected: Set<Section>): Import = Import(buildMap {
        for ((k, v) in entries) {
            if (section(k) !in selected) continue
            if (k == Prefs.AYN_TRACKPAD_SHORTCUT) require(v is Boolean) { "Trackpad shortcut must be a Boolean" }
            when {
                k in floats && v is Number -> put(k, v.toFloat())
                v is Boolean || v is Int || v is String -> put(k, v)
            }
        }
    })

    private fun section(key: String) = if (key.startsWith("fb_")) Section.FEEDBACK else sections[key]
}
