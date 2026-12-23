package dev.popcat19.thorutil

import android.content.Context
import android.content.SharedPreferences
import dev.popcat19.thorutil.onboarding.ProfileOption
import dev.popcat19.thorutil.trackpad.AimGeometry
import dev.popcat19.thorutil.trackpad.AimKeys
import dev.popcat19.thorutil.trackpad.AimTapMode
import dev.popcat19.thorutil.trackpad.HidSoftkeys
import org.json.JSONObject

object Export {
    enum class Section(val key: String, val label: String) {
        PIN("pin", "IME Pin"),
        MOUSE("mouse", "Mouse Tuning"),
        TRACKPAD("trackpad", "Trackpad"),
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
        Prefs.DEADZONE to Section.MOUSE,
        Prefs.POINTER to Section.MOUSE,
        Prefs.SCROLL to Section.MOUSE,
        "daemon_on_boot" to Section.MOUSE,
        "lock_suspend" to Section.MOUSE,
        ProfileOption.ROTATE_DPAD.key to Section.MOUSE,
        "mouse_ignore_touch_focus" to Section.MOUSE,
        Prefs.MOUSE_WITH_TRACKPAD to Section.MOUSE,
        Prefs.MOUSE_PASS_FACE_BUTTONS to Section.MOUSE,
        Prefs.MOUSE_DPAD_ARROWS to Section.MOUSE,
        Prefs.TRACKPAD_ALT_OPACITY to Section.TRACKPAD,
        Prefs.TRACKPAD_SENSITIVITY to Section.TRACKPAD,
        Prefs.TRACKPAD_MOUSE_BUTTONS to Section.TRACKPAD,
        Prefs.TRACKPAD_MOUSE_STICKS to Section.TRACKPAD,
        Prefs.TRACKPAD_START_TOP_TOUCH to Section.TRACKPAD,
        Prefs.TRACKPAD_HID to Section.TRACKPAD,
        Prefs.TRACKPAD_SOFTKEYS to Section.TRACKPAD,
        Prefs.TRACKPAD_TOP_PAD to Section.TRACKPAD,
        Prefs.TRACKPAD_NATURAL_SCROLL to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_GEOMETRY to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_MIRROR to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_GYRO to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_LEFT_HANDED to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_BUTTON_TAPS to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_DUAL to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_FULLSCREEN to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_KEYS to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_TRIGGERS to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_L1_ROLE to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_R1_ROLE to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_L2_ROLE to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_R2_ROLE to Section.TRACKPAD,
        Prefs.TRACKPAD_AIM_TAP_MODE to Section.TRACKPAD,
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
        Prefs.DEADZONE, Prefs.POINTER, Prefs.SCROLL,
        "fan_tau", "fan_hyst", "fan_slew_up", "fan_slew_down", "fan_guard_c",
        "fan_zero_off_c", "fan_zero_on_c",
    )
    private const val FORMAT = 1

    fun export(ctx: Context, s: Set<Section>): String {
        val p = Prefs.prefs(ctx)
        val j = JSONObject()
        // Resolve before serializing: malformed legacy floats can fail JSON encoding even if overwritten later.
        for ((key, value) in mapOf(
            Prefs.DEADZONE to Prefs.deadzone(ctx),
            Prefs.POINTER to Prefs.pointerSpeed(ctx),
            Prefs.SCROLL to Prefs.scrollSpeed(ctx),
            "lock_suspend" to Prefs.lockSuspend(ctx),
            "rotation_lockscreen_landscape" to Prefs.rotationLockscreenLandscape(ctx),
            "app_volume_enabled" to Prefs.appVolumeEnabled(ctx),
            ProfileOption.ROTATE_DPAD.key to Prefs.mouseRotateDpad(ctx),
            ProfileOption.HIDE_CURSOR.key to Prefs.mouseIdleHide(ctx),
            ProfileOption.REVERSE_PORTRAIT.key to Prefs.rotationReverseInCycle(ctx),
            Prefs.MOUSE_WITH_TRACKPAD to Prefs.mouseWithTrackpad(ctx),
            Prefs.MOUSE_PASS_FACE_BUTTONS to Prefs.mousePassFaceButtons(ctx),
            Prefs.MOUSE_DPAD_ARROWS to Prefs.mouseDpadArrows(ctx),
            Prefs.TRACKPAD_ALT_OPACITY to Prefs.trackpadAltOpacity(ctx),
            Prefs.TRACKPAD_SENSITIVITY to Prefs.trackpadSensitivity(ctx),
            Prefs.TRACKPAD_MOUSE_BUTTONS to Prefs.trackpadMouseButtons(ctx),
            Prefs.TRACKPAD_MOUSE_STICKS to Prefs.trackpadMouseSticks(ctx),
            Prefs.TRACKPAD_START_TOP_TOUCH to Prefs.trackpadStartTopTouch(ctx),
            Prefs.TRACKPAD_HID to Prefs.trackpadHid(ctx),
            Prefs.TRACKPAD_SOFTKEYS to Prefs.trackpadSoftkeys(ctx),
            Prefs.TRACKPAD_TOP_PAD to Prefs.trackpadTopPad(ctx),
            Prefs.TRACKPAD_NATURAL_SCROLL to Prefs.trackpadNaturalScroll(ctx),
            Prefs.TRACKPAD_AIM_GEOMETRY to Prefs.trackpadAimGeometry(ctx).encode(),
            Prefs.TRACKPAD_AIM_MIRROR to Prefs.trackpadAimMirror(ctx),
            Prefs.TRACKPAD_AIM_GYRO to Prefs.trackpadAimGyro(ctx),
            Prefs.TRACKPAD_AIM_LEFT_HANDED to Prefs.trackpadAimLeftHanded(ctx),
            Prefs.TRACKPAD_AIM_BUTTON_TAPS to Prefs.trackpadAimButtonTaps(ctx),
            Prefs.TRACKPAD_AIM_DUAL to Prefs.trackpadAimDual(ctx),
            Prefs.TRACKPAD_AIM_FULLSCREEN to Prefs.trackpadAimFullscreen(ctx),
            Prefs.TRACKPAD_AIM_KEYS to Prefs.trackpadAimKeys(ctx).name,
            Prefs.TRACKPAD_AIM_TRIGGERS to Prefs.trackpadAimTriggers(ctx).name,
            Prefs.TRACKPAD_AIM_L1_ROLE to Prefs.trackpadAimRole(ctx, Prefs.TRACKPAD_AIM_L1_ROLE, dev.popcat19.thorutil.trackpad.AimInputRole.AIM).name,
            Prefs.TRACKPAD_AIM_R1_ROLE to Prefs.trackpadAimRole(ctx, Prefs.TRACKPAD_AIM_R1_ROLE, dev.popcat19.thorutil.trackpad.AimInputRole.DISABLED).name,
            Prefs.TRACKPAD_AIM_L2_ROLE to Prefs.trackpadAimRole(ctx, Prefs.TRACKPAD_AIM_L2_ROLE, dev.popcat19.thorutil.trackpad.AimInputRole.TAP).name,
            Prefs.TRACKPAD_AIM_R2_ROLE to Prefs.trackpadAimRole(ctx, Prefs.TRACKPAD_AIM_R2_ROLE, dev.popcat19.thorutil.trackpad.AimInputRole.DISABLED).name,
            Prefs.TRACKPAD_AIM_TAP_MODE to Prefs.trackpadAimTapMode(ctx).name,
        )) {
            if (sections[key] in s) j.put(key, value)
        }
        for ((key, value) in p.all) {
            if (!j.has(key) && section(key) in s) j.put(key, value)
        }
        return JSONObject().put("app", "thorutil").put("format", FORMAT).put("prefs", j).toString(2)
    }

    internal class Import(private val values: Map<String, Any>) {
        val affectedSections = values.keys.mapNotNull(::section).toSet()

        fun apply(prefs: SharedPreferences): Int {
            if (values.isEmpty()) return 0
            val e = prefs.edit()
            val importedGeometry = AimGeometry.decode(values[Prefs.TRACKPAD_AIM_GEOMETRY] as? String)
            if (importedGeometry != null) {
                val previous = Prefs.trackpadAimGeometry(prefs)
                if (importedGeometry != previous) e.putString(Prefs.TRACKPAD_AIM_UNDO, previous.encode())
            }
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
            when (k) {
                Prefs.AYN_TRACKPAD_SHORTCUT, Prefs.MOUSE_WITH_TRACKPAD, Prefs.MOUSE_PASS_FACE_BUTTONS, Prefs.MOUSE_DPAD_ARROWS,
                Prefs.TRACKPAD_MOUSE_BUTTONS, Prefs.TRACKPAD_MOUSE_STICKS, Prefs.TRACKPAD_START_TOP_TOUCH,
                Prefs.TRACKPAD_HID, Prefs.TRACKPAD_TOP_PAD, Prefs.TRACKPAD_NATURAL_SCROLL,
                Prefs.TRACKPAD_AIM_MIRROR, Prefs.TRACKPAD_AIM_GYRO,
                Prefs.TRACKPAD_AIM_LEFT_HANDED, Prefs.TRACKPAD_AIM_BUTTON_TAPS, Prefs.TRACKPAD_AIM_DUAL,
                Prefs.TRACKPAD_AIM_FULLSCREEN ->
                    require(v is Boolean) { "Invalid toggle: $k" }
                Prefs.TRACKPAD_SOFTKEYS -> HidSoftkeys.parse(requireNotNull(v as? String) { "Invalid softkeys" })
                Prefs.DEADZONE -> require(v is Number && v.toFloat() in 0f..0.9f) { "Invalid deadzone" }
                Prefs.POINTER -> require(v is Number && v.toFloat() in 0f..4000f) { "Invalid pointer speed" }
                Prefs.SCROLL -> require(v is Number && (v.toFloat() == 0f || v.toFloat() in 1f..Prefs.SCROLL_MAX)) {
                    "Invalid scroll limit"
                }
                Prefs.TRACKPAD_ALT_OPACITY -> require(v is Int && v in 0..100) { "Invalid trackpad opacity" }
                Prefs.TRACKPAD_SENSITIVITY -> require(v is Int && v in 25..300) { "Invalid trackpad sensitivity" }
                Prefs.TRACKPAD_AIM_KEYS, Prefs.TRACKPAD_AIM_TRIGGERS ->
                    require(AimKeys.entries.any { it.name == v }) { "Invalid aim buttons" }
                Prefs.TRACKPAD_AIM_L1_ROLE, Prefs.TRACKPAD_AIM_R1_ROLE, Prefs.TRACKPAD_AIM_L2_ROLE, Prefs.TRACKPAD_AIM_R2_ROLE ->
                    require(dev.popcat19.thorutil.trackpad.AimInputRole.entries.any { it.name == v }) { "Invalid aim input role" }
                Prefs.TRACKPAD_AIM_TAP_MODE -> require(AimTapMode.entries.any { it.name == v }) { "Invalid aim tap mode" }
                Prefs.TRACKPAD_AIM_GEOMETRY -> {
                    val geometry = requireNotNull(AimGeometry.decode(v as? String)) { "Invalid aim geometry" }
                    put(k, geometry.encode())
                    continue
                }
            }
            when {
                k in floats && v is Number -> put(k, v.toFloat())
                v is Boolean || v is Int || v is String -> put(k, v)
            }
        }
    })

    private fun section(key: String) = if (key.startsWith("fb_")) Section.FEEDBACK else sections[key]
}
