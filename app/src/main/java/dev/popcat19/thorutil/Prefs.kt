package dev.popcat19.thorutil

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import dev.popcat19.thorutil.onboarding.ProfileAction
import dev.popcat19.thorutil.onboarding.ProfileOption
import dev.popcat19.thorutil.onboarding.ProfileStore
import dev.popcat19.thorutil.trackpad.AimGeometry
import dev.popcat19.thorutil.trackpad.AimTapMode
import dev.popcat19.thorutil.trackpad.HidSoftkeys

// Device-protected storage so the pin choice is readable before first unlock.
object Prefs {
    private const val PIN = "pin_mode"
    private const val MANAGED = "pin_managed"
    private const val DAEMON_BOOT = "daemon_on_boot"
    internal const val DEADZONE = "deadzone"
    internal const val POINTER = "pointer_speed"
    internal const val SCROLL = "scroll_speed"
    private const val DEFAULT_DEADZONE = 0.02f
    private const val DEFAULT_SCROLL = 12f
    internal const val SCROLL_MAX = 240f
    internal const val POINTER_GAIN = 3.2f
    private const val LOCK_SUSPEND = "lock_suspend"
    private const val ODIN_K1 = "odin_key_first"
    private const val ODIN_K2 = "odin_key_second"
    private const val ROTATION = "rotation_mode"
    private const val ROTATION_HINT = "rotation_hint"
    private const val ROTATION_BOTTOM = "rotation_bottom"
    private const val ROTATION_LOCKSCREEN_LANDSCAPE = "rotation_lockscreen_landscape"
    private const val DENSITY_PRESETS = "density_presets"
    private const val SAVED_FORCE_LANDSCAPE = "saved_force_landscape"
    private const val VOLUME_LINK = "volume_link"
    private const val VOLUME_OFFSET = "volume_offset"
    private const val APP_VOLUME_ENABLED = "app_volume_enabled"
    private const val APP_VOLUME_LEVELS = "app_volume_levels"
    private const val APP_VOLUME_BACK_VOL = "app_volume_back_vol"
    private const val MULTI_SOUND = "multi_sound"
    private const val GESTURE_PILL_HIDDEN = "gesture_pill_hidden"
    private const val FAN_MANAGED = "fan_managed"
    private const val FAN_CURVE = "fan_curve"
    private const val FAN_TAU = "fan_tau"
    private const val FAN_HYST = "fan_hyst"
    private const val FAN_SLEW_UP = "fan_slew_up"
    private const val FAN_SLEW_DOWN = "fan_slew_down"
    private const val FAN_GUARD_C = "fan_guard_c"
    private const val FAN_GUARD_S = "fan_guard_s"
    private const val SAVED_FAN_MODE = "saved_fan_mode"
    private const val SAVED_FAN_SPEED = "saved_fan_speed"
    private const val FAN_ZERO_BATTERY = "fan_zero_battery"
    private const val FAN_ZERO_OFF_C = "fan_zero_off_c"
    private const val FAN_ZERO_ON_C = "fan_zero_on_c"
    private const val PERF_ADAPTIVE = "perf_adaptive"
    private const val SAVED_PERF_MODE = "saved_perf_mode"
    private const val IME_REBIND_FIX = "ime_rebind_fix"
    private const val PIP_FIX_MODE = "pip_fix_mode"
    private const val MOUSE_IGNORE_TOUCH_FOCUS = "mouse_ignore_touch_focus"
    internal const val MOUSE_WITH_TRACKPAD = "mouse_with_trackpad"
    internal const val MOUSE_PASS_FACE_BUTTONS = "mouse_pass_face_buttons"
    internal const val MOUSE_DPAD_ARROWS = "mouse_dpad_arrows"
    private const val MOUSE_IDLE_HIDE_S = "mouse_idle_hide_s"
    internal const val TRACKPAD_ALT_OPACITY = "trackpad_alt_opacity"
    internal const val TRACKPAD_SENSITIVITY = "trackpad_sensitivity"
    private const val TRACKPAD_AIM_HEIGHT = "trackpad_aim_height"
    internal const val TRACKPAD_AIM_GEOMETRY = "trackpad_aim_geometry"
    internal const val TRACKPAD_AIM_UNDO = "trackpad_aim_undo"
    internal const val TRACKPAD_AIM_MIRROR = "trackpad_aim_mirror"
    internal const val TRACKPAD_MOUSE_BUTTONS = "trackpad_mouse_buttons"
    internal const val TRACKPAD_MOUSE_STICKS = "trackpad_mouse_sticks"
    internal const val TRACKPAD_HID = "trackpad_hid"
    internal const val TRACKPAD_SOFTKEYS = "trackpad_softkeys"
    internal const val TRACKPAD_TOP_PAD = "trackpad_top_pad"
    internal const val TRACKPAD_NATURAL_SCROLL = "trackpad_natural_scroll"
    internal const val TRACKPAD_START_TOP_TOUCH = "trackpad_start_top_touch"
    internal const val TRACKPAD_AIM_GYRO = "trackpad_aim_gyro"
    internal const val TRACKPAD_AIM_LEFT_HANDED = "trackpad_aim_left_handed"
    internal const val TRACKPAD_AIM_BUTTON_TAPS = "trackpad_aim_button_taps"
    internal const val TRACKPAD_AIM_DUAL = "trackpad_aim_dual"
    internal const val TRACKPAD_AIM_FULLSCREEN = "trackpad_aim_fullscreen"
    internal const val TRACKPAD_AIM_KEYS = "trackpad_aim_keys"
    internal const val TRACKPAD_AIM_TRIGGERS = "trackpad_aim_triggers"
    internal const val TRACKPAD_AIM_L1_ROLE = "trackpad_aim_l1_role"
    internal const val TRACKPAD_AIM_R1_ROLE = "trackpad_aim_r1_role"
    internal const val TRACKPAD_AIM_L2_ROLE = "trackpad_aim_l2_role"
    internal const val TRACKPAD_AIM_R2_ROLE = "trackpad_aim_r2_role"
    internal const val TRACKPAD_AIM_TAP_MODE = "trackpad_aim_tap_mode"
    private const val TRACKPAD_PLAYFIELD = "trackpad_aim_playfield"
    private const val TRACKPAD_TAP_TARGET = "trackpad_aim_tap_target"
    private const val AYN_FOCUS_COMBOS = "ayn_focus_combos"
    private const val AYN_FOCUS_MOVES_PAD = "ayn_focus_moves_pad"
    private const val AYN_HOME_DOUBLE_RECENTS = "ayn_home_double_recents"
    private const val AYN_BACK_GESTURES = "ayn_back_gestures"
    private const val AYN_HOME_SKIP_BDSA = "ayn_home_skip_bdsa"
    private const val AYN_SCREEN_LOCK = "ayn_screen_lock"
    private const val AYN_SCOPED_SHOULDERS = "ayn_scoped_shoulders"
    internal const val AYN_TRACKPAD_SHORTCUT = "ayn_trackpad_shortcut"
    private const val EXPERIMENTAL_SHELL = "experimental_shell"
    private const val RECENTS_OVERLAY = "recents_overlay"
    private const val LAUNCHER_HOME = "launcher_home"
    private const val LAUNCHER_FAVORITES = "launcher_favorites"
    private const val LAUNCHER_TAGS = "launcher_tags"
    private const val LAUNCHER_PREV_HOME = "launcher_prev_home"
    private const val LAUNCHER_IME_DISMISS = "launcher_ime_dismiss"
    private const val LAUNCHER_USAGE = "launcher_usage"
    private const val RECENTS_LOCKED_PKGS = "recents_locked_pkgs"
    private const val AUTOLAUNCH_APPS = "autolaunch_apps"
    private const val CHANGELOG_SEEN = "changelog_seen"
    private const val LAST_NATIVE_DIR = "last_native_dir"
    private const val PMD_HUE_MODE = "pmd_hue_mode" // "m3" or "manual"
    private const val PMD_HUE_DEG = "pmd_hue_deg"
    private const val PMD_DARK = "pmd_dark"
    private const val DIAG_TELEMETRY = "diag_telemetry"

    // Board soak (xo-therm) curve: flat quiet 20% through idle/light loads (<=48 °C),
    // progressive ramp through medium (54-60 °C) and heavy gaming (66-72 °C).
    const val FAN_CURVE_DEFAULT = "48:20,54:32,60:50,66:75,72:100"
    const val FAN_TAU_DEFAULT = 15f
    const val FAN_HYST_DEFAULT = 2.5f
    const val FAN_SLEW_UP_DEFAULT = 1.5f
    const val FAN_SLEW_DOWN_DEFAULT = 0.5f
    const val FAN_GUARD_C_DEFAULT = 98f
    const val FAN_GUARD_S_DEFAULT = 20
    const val FAN_ZERO_OFF_C_DEFAULT = 44f
    const val FAN_ZERO_ON_C_DEFAULT = 48f
    const val MOUSE_IDLE_HIDE_S_DEFAULT = 3

    @Volatile
    private var cachedSp: SharedPreferences? = null

    internal fun prefs(ctx: Context): SharedPreferences = cachedSp ?: synchronized(this) {
        val app = ctx.applicationContext
        cachedSp ?: app.createDeviceProtectedStorageContext()
            .getSharedPreferences("thorutil", Context.MODE_PRIVATE)
            .also { p ->
                if (!ProfileStore.initialized(p)) {
                    val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(0))
                    initialize(p, info.firstInstallTime, info.lastUpdateTime)
                }
                cachedSp = p
            }
    }

    private fun sp(ctx: Context): SharedPreferences = prefs(ctx)

    internal fun legacyDefaults(ctx: Context) = ProfileStore.legacyDefaults(sp(ctx))
    internal fun profileState(ctx: Context) = ProfileStore.state(sp(ctx))
    internal fun updateProfile(ctx: Context, action: ProfileAction) = ProfileStore.update(sp(ctx), action)
    internal fun explicitProfileOption(ctx: Context, option: ProfileOption) = ProfileStore.explicitOption(sp(ctx), option)

    fun pinManaged(ctx: Context) = sp(ctx).getBoolean(MANAGED, false)
    fun pinMode(ctx: Context) = PinMode.of(sp(ctx).getInt(PIN, PinMode.BOTTOM.id))
    fun setPin(ctx: Context, managed: Boolean, mode: PinMode) =
        sp(ctx).edit().putBoolean(MANAGED, managed).putInt(PIN, mode.id).apply()

    fun daemonOnBoot(ctx: Context) = sp(ctx).getBoolean(DAEMON_BOOT, false)
    fun setDaemonOnBoot(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(DAEMON_BOOT, v).apply()

    fun lockSuspend(ctx: Context) = ProfileStore.legacyToggle(sp(ctx), LOCK_SUSPEND)
    fun setLockSuspend(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(LOCK_SUSPEND, v).apply()

    fun odinKeys(ctx: Context): Pair<String, String>? {
        val p = sp(ctx)
        if (!p.contains(ODIN_K1)) return null
        return (p.getString(ODIN_K1, "") ?: "") to (p.getString(ODIN_K2, "") ?: "")
    }
    fun setOdinKeys(ctx: Context, a: String, b: String) =
        sp(ctx).edit().putString(ODIN_K1, a).putString(ODIN_K2, b).apply()

    fun rotation(ctx: Context) = RotationMode.of(sp(ctx).getInt(ROTATION, RotationMode.AUTO.id))
    fun setRotation(ctx: Context, m: RotationMode) = sp(ctx).edit().putInt(ROTATION, m.id).apply()

    fun rotationHint(ctx: Context) = sp(ctx).getBoolean(ROTATION_HINT, false)
    fun setRotationHint(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean(ROTATION_HINT, on).apply()

    fun rotationBottom(ctx: Context) = sp(ctx).getBoolean(ROTATION_BOTTOM, true)
    fun setRotationBottom(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean(ROTATION_BOTTOM, on).apply()

    fun rotationLockscreenLandscape(ctx: Context) = ProfileStore.legacyToggle(sp(ctx), ROTATION_LOCKSCREEN_LANDSCAPE)
    fun setRotationLockscreenLandscape(ctx: Context, on: Boolean) =
        sp(ctx).edit().putBoolean(ROTATION_LOCKSCREEN_LANDSCAPE, on).apply()

    fun savedForceLandscape(ctx: Context) = sp(ctx).getInt(SAVED_FORCE_LANDSCAPE, 0)
    fun setSavedForceLandscape(ctx: Context, v: Int) = sp(ctx).edit().putInt(SAVED_FORCE_LANDSCAPE, v).apply()

    fun volumeLink(ctx: Context) = sp(ctx).getBoolean(VOLUME_LINK, false)
    fun setVolumeLink(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean(VOLUME_LINK, on).apply()

    fun volumeOffset(ctx: Context) = sp(ctx).getInt(VOLUME_OFFSET, 0)
    fun setVolumeOffset(ctx: Context, v: Int) = sp(ctx).edit().putInt(VOLUME_OFFSET, v).apply()

    fun appVolumeEnabled(ctx: Context) = ProfileStore.legacyToggle(sp(ctx), APP_VOLUME_ENABLED)
    fun setAppVolumeEnabled(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean(APP_VOLUME_ENABLED, on).apply()

    fun appVolumeLevels(ctx: Context): String = sp(ctx).getString(APP_VOLUME_LEVELS, "{}") ?: "{}"
    fun setAppVolumeLevels(ctx: Context, json: String) = sp(ctx).edit().putString(APP_VOLUME_LEVELS, json).apply()

    fun appVolumeBackVol(ctx: Context) = sp(ctx).getBoolean(APP_VOLUME_BACK_VOL, true)
    fun setAppVolumeBackVol(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean(APP_VOLUME_BACK_VOL, on).apply()

    fun gesturePillHidden(ctx: Context) = sp(ctx).getBoolean(GESTURE_PILL_HIDDEN, false)
    fun setGesturePillHidden(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean(GESTURE_PILL_HIDDEN, on).apply()

    fun multiSound(ctx: Context) = sp(ctx).getBoolean(MULTI_SOUND, false)
    fun setMultiSound(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean(MULTI_SOUND, on).apply()

    fun densityPresets(ctx: Context) = sp(ctx).getString(DENSITY_PRESETS, "[]") ?: "[]"
    fun setDensityPresets(ctx: Context, json: String) = sp(ctx).edit().putString(DENSITY_PRESETS, json).apply()

    internal fun initialize(p: SharedPreferences, firstInstall: Long, lastUpdate: Long) {
        ProfileStore.initialize(p, firstInstall, lastUpdate) {
            putFloat(DEADZONE, DEFAULT_DEADZONE)
            putFloat(POINTER, 1200f / POINTER_GAIN)
            putFloat(SCROLL, DEFAULT_SCROLL)
        }
    }

    // Older config imports could persist an invalid type or a value outside the daemon's range.
    private fun tuning(ctx: Context, key: String, fallback: Float, max: Float): Float {
        val value = try {
            sp(ctx).getFloat(key, fallback)
        } catch (_: ClassCastException) {
            return fallback
        }
        return if (value.isFinite()) value.coerceIn(0f, max) else fallback
    }

    fun deadzone(ctx: Context) = tuning(ctx, DEADZONE, DEFAULT_DEADZONE, 0.9f)
    fun pointerSpeed(ctx: Context) = tuning(ctx, POINTER, 1000f, 4000f)
    fun scrollSpeed(ctx: Context) = tuning(ctx, SCROLL, DEFAULT_SCROLL, SCROLL_MAX).takeIf { it >= 1f } ?: 0f
    fun setTuning(ctx: Context, dz: Float, ptr: Float, scr: Float) =
        sp(ctx).edit().putFloat(DEADZONE, dz).putFloat(POINTER, ptr).putFloat(SCROLL, scr).apply()

    fun fanManaged(ctx: Context) = sp(ctx).getBoolean(FAN_MANAGED, false)
    fun setFanManaged(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(FAN_MANAGED, v).apply()

    fun fanCurve(ctx: Context): String = sp(ctx).getString(FAN_CURVE, FAN_CURVE_DEFAULT) ?: FAN_CURVE_DEFAULT
    fun setFanCurve(ctx: Context, v: String) = sp(ctx).edit().putString(FAN_CURVE, v).apply()

    fun fanTau(ctx: Context) = sp(ctx).getFloat(FAN_TAU, FAN_TAU_DEFAULT)
    fun setFanTau(ctx: Context, v: Float) = sp(ctx).edit().putFloat(FAN_TAU, v).apply()

    fun fanHyst(ctx: Context) = sp(ctx).getFloat(FAN_HYST, FAN_HYST_DEFAULT)
    fun setFanHyst(ctx: Context, v: Float) = sp(ctx).edit().putFloat(FAN_HYST, v).apply()

    fun fanSlewUp(ctx: Context) = sp(ctx).getFloat(FAN_SLEW_UP, FAN_SLEW_UP_DEFAULT)
    fun setFanSlewUp(ctx: Context, v: Float) = sp(ctx).edit().putFloat(FAN_SLEW_UP, v).apply()

    fun fanSlewDown(ctx: Context) = sp(ctx).getFloat(FAN_SLEW_DOWN, FAN_SLEW_DOWN_DEFAULT)
    fun setFanSlewDown(ctx: Context, v: Float) = sp(ctx).edit().putFloat(FAN_SLEW_DOWN, v).apply()

    fun fanGuardC(ctx: Context) = sp(ctx).getFloat(FAN_GUARD_C, FAN_GUARD_C_DEFAULT)
    fun setFanGuardC(ctx: Context, v: Float) = sp(ctx).edit().putFloat(FAN_GUARD_C, v).apply()

    fun fanGuardS(ctx: Context) = sp(ctx).getInt(FAN_GUARD_S, FAN_GUARD_S_DEFAULT)
    fun setFanGuardS(ctx: Context, v: Int) = sp(ctx).edit().putInt(FAN_GUARD_S, v).apply()

    // Odin fan_mode before ThorUtil switched to custom; 4 = Smart.
    fun savedFanMode(ctx: Context) = sp(ctx).getInt(SAVED_FAN_MODE, 4)
    fun setSavedFanMode(ctx: Context, v: Int) = sp(ctx).edit().putInt(SAVED_FAN_MODE, v).apply()

    // Odin fan_speed before ThorUtil set -1 to suppress Odin custom duty writes.
    fun savedFanSpeed(ctx: Context) = sp(ctx).getInt(SAVED_FAN_SPEED, 35)
    fun setSavedFanSpeed(ctx: Context, v: Int) = sp(ctx).edit().putInt(SAVED_FAN_SPEED, v).apply()

    // mkDefault prefs: legacy defaults preserved for downstream users until opted in via Changelog.
    fun fanZeroBattery(ctx: Context) = sp(ctx).getBoolean(FAN_ZERO_BATTERY, false)
    fun setFanZeroBattery(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(FAN_ZERO_BATTERY, v).apply()

    fun fanZeroOffC(ctx: Context) = sp(ctx).getFloat(FAN_ZERO_OFF_C, FAN_ZERO_OFF_C_DEFAULT)
    fun setFanZeroOffC(ctx: Context, v: Float) = sp(ctx).edit().putFloat(FAN_ZERO_OFF_C, v).apply()

    fun fanZeroOnC(ctx: Context) = sp(ctx).getFloat(FAN_ZERO_ON_C, FAN_ZERO_ON_C_DEFAULT)
    fun setFanZeroOnC(ctx: Context, v: Float) = sp(ctx).edit().putFloat(FAN_ZERO_ON_C, v).apply()

    fun perfAdaptive(ctx: Context) = sp(ctx).getBoolean(PERF_ADAPTIVE, false)
    fun setPerfAdaptive(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(PERF_ADAPTIVE, v).apply()

    fun savedPerfMode(ctx: Context) = sp(ctx).getInt(SAVED_PERF_MODE, 0)
    fun setSavedPerfMode(ctx: Context, v: Int) = sp(ctx).edit().putInt(SAVED_PERF_MODE, v).apply()

    fun imeRebindFix(ctx: Context) = sp(ctx).getBoolean(IME_REBIND_FIX, false)
    fun setImeRebindFix(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(IME_REBIND_FIX, v).apply()

    fun rotationReverseInCycle(ctx: Context) = ProfileStore.profileToggle(sp(ctx), ProfileOption.REVERSE_PORTRAIT)
    fun setRotationReverseInCycle(ctx: Context, v: Boolean) =
        sp(ctx).edit().putBoolean(ProfileOption.REVERSE_PORTRAIT.key, v).apply()

    fun pipFixMode(ctx: Context) = PipFixMode.of(sp(ctx).getInt(PIP_FIX_MODE, PipFixMode.OFF.id))
    fun setPipFixMode(ctx: Context, m: PipFixMode) = sp(ctx).edit().putInt(PIP_FIX_MODE, m.id).apply()

    fun mouseRotateDpad(ctx: Context) = ProfileStore.profileToggle(sp(ctx), ProfileOption.ROTATE_DPAD)
    fun setMouseRotateDpad(ctx: Context, v: Boolean) =
        sp(ctx).edit().putBoolean(ProfileOption.ROTATE_DPAD.key, v).apply()

    fun mouseIgnoreTouchFocus(ctx: Context) = sp(ctx).getBoolean(MOUSE_IGNORE_TOUCH_FOCUS, false)
    fun setMouseIgnoreTouchFocus(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(MOUSE_IGNORE_TOUCH_FOCUS, v).apply()

    fun mouseWithTrackpad(ctx: Context) = sp(ctx).getBoolean(MOUSE_WITH_TRACKPAD, false)
    fun setMouseWithTrackpad(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(MOUSE_WITH_TRACKPAD, value).apply()

    fun mousePassFaceButtons(ctx: Context) = sp(ctx).getBoolean(MOUSE_PASS_FACE_BUTTONS, false)
    fun setMousePassFaceButtons(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(MOUSE_PASS_FACE_BUTTONS, value).apply()
    fun mouseDpadArrows(ctx: Context) = sp(ctx).getBoolean(MOUSE_DPAD_ARROWS, false)
    fun setMouseDpadArrows(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(MOUSE_DPAD_ARROWS, value).apply()

    fun mouseIdleHide(ctx: Context) = ProfileStore.profileToggle(sp(ctx), ProfileOption.HIDE_CURSOR)
    fun setMouseIdleHide(ctx: Context, v: Boolean) =
        sp(ctx).edit().putBoolean(ProfileOption.HIDE_CURSOR.key, v).apply()

    fun mouseIdleHideSec(ctx: Context) = sp(ctx).getInt(MOUSE_IDLE_HIDE_S, MOUSE_IDLE_HIDE_S_DEFAULT).coerceIn(1, 15)

    internal fun trackpadMouseButtons(ctx: Context) = sp(ctx).getBoolean(TRACKPAD_MOUSE_BUTTONS, false)
    internal fun setTrackpadMouseButtons(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(TRACKPAD_MOUSE_BUTTONS, value).apply()
    internal fun trackpadMouseSticks(ctx: Context) = sp(ctx).getBoolean(TRACKPAD_MOUSE_STICKS, false)
    internal fun setTrackpadMouseSticks(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(TRACKPAD_MOUSE_STICKS, value).apply()
    internal fun trackpadHid(ctx: Context) = sp(ctx).getBoolean(TRACKPAD_HID, false)
    internal fun setTrackpadHid(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(TRACKPAD_HID, value).apply()
    internal fun trackpadSoftkeys(ctx: Context) = sp(ctx).getString(TRACKPAD_SOFTKEYS, null) ?: HidSoftkeys.DEFAULT
    internal fun setTrackpadSoftkeys(ctx: Context, layout: String) {
        HidSoftkeys.parse(layout)
        sp(ctx).edit().putString(TRACKPAD_SOFTKEYS, layout.trim()).apply()
    }
    internal fun trackpadTopPad(ctx: Context) = sp(ctx).getBoolean(TRACKPAD_TOP_PAD, false)
    internal fun setTrackpadTopPad(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(TRACKPAD_TOP_PAD, value).apply()
    internal fun trackpadNaturalScroll(ctx: Context) = sp(ctx).getBoolean(TRACKPAD_NATURAL_SCROLL, true)
    internal fun setTrackpadNaturalScroll(ctx: Context, value: Boolean) =
        sp(ctx).edit().putBoolean(TRACKPAD_NATURAL_SCROLL, value).apply()
    internal fun trackpadStartTopTouch(ctx: Context) = sp(ctx).getBoolean(TRACKPAD_START_TOP_TOUCH, false)
    internal fun setTrackpadStartTopTouch(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(TRACKPAD_START_TOP_TOUCH, value).apply()

    fun trackpadAltOpacity(ctx: Context) = sp(ctx).getInt(TRACKPAD_ALT_OPACITY, 80).coerceIn(0, 100)
    fun setTrackpadAltOpacity(ctx: Context, percent: Int) =
        sp(ctx).edit().putInt(TRACKPAD_ALT_OPACITY, percent.coerceIn(0, 100)).apply()

    fun trackpadSensitivity(ctx: Context) = sp(ctx).getInt(TRACKPAD_SENSITIVITY, 100).coerceIn(25, 300)
    fun setTrackpadSensitivity(ctx: Context, percent: Int) =
        sp(ctx).edit().putInt(TRACKPAD_SENSITIVITY, percent.coerceIn(25, 300)).apply()

    fun trackpadAimMirror(ctx: Context) = sp(ctx).getBoolean(TRACKPAD_AIM_MIRROR, false)
    fun setTrackpadAimMirror(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(TRACKPAD_AIM_MIRROR, value).apply()
    internal fun trackpadAimGyro(ctx: Context) = sp(ctx).getBoolean(TRACKPAD_AIM_GYRO, false)
    internal fun setTrackpadAimGyro(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(TRACKPAD_AIM_GYRO, value).apply()
    internal fun trackpadAimLeftHanded(ctx: Context) = sp(ctx).getBoolean(TRACKPAD_AIM_LEFT_HANDED, false)
    internal fun setTrackpadAimLeftHanded(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(TRACKPAD_AIM_LEFT_HANDED, value).apply()
    internal fun trackpadAimButtonTaps(ctx: Context) = sp(ctx).getBoolean(TRACKPAD_AIM_BUTTON_TAPS, false)
    internal fun setTrackpadAimButtonTaps(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(TRACKPAD_AIM_BUTTON_TAPS, value).apply()
    internal fun trackpadAimDual(ctx: Context) = sp(ctx).getBoolean(TRACKPAD_AIM_DUAL, false)
    internal fun trackpadAimFullscreen(ctx: Context) = sp(ctx).getBoolean(TRACKPAD_AIM_FULLSCREEN, false)
    internal fun setTrackpadAimFullscreen(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(TRACKPAD_AIM_FULLSCREEN, value).apply()
    internal fun setTrackpadAimDual(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean(TRACKPAD_AIM_DUAL, value).apply()
    internal fun trackpadAimKeys(ctx: Context) = dev.popcat19.thorutil.trackpad.AimKeys.entries.firstOrNull {
        it.name == sp(ctx).getString(TRACKPAD_AIM_KEYS, null)
    } ?: dev.popcat19.thorutil.trackpad.AimKeys.PASSTHROUGH
    internal fun setTrackpadAimKeys(ctx: Context, value: dev.popcat19.thorutil.trackpad.AimKeys) {
        val prefs = sp(ctx)
        prefs.edit().apply {
            if (!prefs.contains(TRACKPAD_AIM_TRIGGERS)) putString(TRACKPAD_AIM_TRIGGERS, trackpadAimKeys(ctx).name)
            putString(TRACKPAD_AIM_KEYS, value.name)
        }.apply()
    }

    internal fun trackpadAimTriggers(ctx: Context): dev.popcat19.thorutil.trackpad.AimKeys {
        val saved = sp(ctx).getString(TRACKPAD_AIM_TRIGGERS, null)
        return dev.popcat19.thorutil.trackpad.AimKeys.entries.firstOrNull { it.name == saved } ?: trackpadAimKeys(ctx)
    }

    internal fun setTrackpadAimTriggers(ctx: Context, value: dev.popcat19.thorutil.trackpad.AimKeys) =
        sp(ctx).edit().putString(TRACKPAD_AIM_TRIGGERS, value.name).apply()
    internal fun trackpadAimRole(ctx: Context, key: String, default: dev.popcat19.thorutil.trackpad.AimInputRole) =
        dev.popcat19.thorutil.trackpad.AimInputRole.entries.firstOrNull { it.name == sp(ctx).getString(key, null) } ?: default
    internal fun setTrackpadAimRole(ctx: Context, key: String, value: dev.popcat19.thorutil.trackpad.AimInputRole) =
        sp(ctx).edit().putString(key, value.name).apply()

    internal fun trackpadAimTapMode(ctx: Context): AimTapMode {
        val saved = sp(ctx).getString(TRACKPAD_AIM_TAP_MODE, null)
        return AimTapMode.entries.firstOrNull { it.name == saved } ?: AimTapMode.KEYBOARD
    }

    internal fun setTrackpadAimTapMode(ctx: Context, value: AimTapMode) =
        sp(ctx).edit().putString(TRACKPAD_AIM_TAP_MODE, value.name).apply()

    internal fun trackpadAimGeometry(ctx: Context): AimGeometry = trackpadAimGeometry(sp(ctx))

    internal fun trackpadAimGeometry(prefs: SharedPreferences): AimGeometry {
        AimGeometry.decode(prefs.getString(TRACKPAD_AIM_GEOMETRY, null))?.let { return it }
        val defaults = AimGeometry()
        val legacyHeight = prefs.getInt(TRACKPAD_AIM_HEIGHT, defaults.bottomSquare.width).coerceIn(25, 80)
        val playfield = AimGeometry.placement(prefs.getString(TRACKPAD_PLAYFIELD, null)) ?: defaults.playfield
        return defaults.copy(
            bottomSquare = defaults.bottomSquare.copy(width = legacyHeight, height = legacyHeight),
            playfield = playfield.copy(height = playfield.width),
            tapTarget = AimGeometry.placement(prefs.getString(TRACKPAD_TAP_TARGET, null)) ?: defaults.tapTarget,
        )
    }

    internal fun trackpadAimUndo(ctx: Context) = AimGeometry.decode(sp(ctx).getString(TRACKPAD_AIM_UNDO, null))

    internal fun setTrackpadAimGeometry(ctx: Context, value: AimGeometry, undo: AimGeometry?) {
        sp(ctx).edit()
            .putString(TRACKPAD_AIM_GEOMETRY, value.encode())
            .putString(TRACKPAD_AIM_UNDO, undo?.encode())
            .apply()
    }

    fun setMouseIdleHideSec(ctx: Context, v: Int) = sp(ctx).edit().putInt(MOUSE_IDLE_HIDE_S, v.coerceIn(1, 15)).apply()

    fun aynFocusCombos(ctx: Context) = sp(ctx).getBoolean(AYN_FOCUS_COMBOS, true)
    fun setAynFocusCombos(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(AYN_FOCUS_COMBOS, v).apply()

    fun aynFocusMovesPad(ctx: Context) = sp(ctx).getBoolean(AYN_FOCUS_MOVES_PAD, true)
    fun setAynFocusMovesPad(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(AYN_FOCUS_MOVES_PAD, v).apply()

    fun aynHomeDoubleRecents(ctx: Context) = sp(ctx).getBoolean(AYN_HOME_DOUBLE_RECENTS, false)
    fun setAynHomeDoubleRecents(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(AYN_HOME_DOUBLE_RECENTS, v).apply()

    fun aynBackGestures(ctx: Context) = sp(ctx).getBoolean(AYN_BACK_GESTURES, false)
    fun setAynBackGestures(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(AYN_BACK_GESTURES, v).apply()

    fun aynHomeSkipBdsa(ctx: Context) = sp(ctx).getBoolean(AYN_HOME_SKIP_BDSA, false)
    fun setAynHomeSkipBdsa(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(AYN_HOME_SKIP_BDSA, v).apply()

    fun aynScopedShoulders(ctx: Context) = sp(ctx).getBoolean(AYN_SCOPED_SHOULDERS, false)
    fun setAynScopedShoulders(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(AYN_SCOPED_SHOULDERS, v).apply()

    fun aynScreenLock(ctx: Context) = sp(ctx).getBoolean(AYN_SCREEN_LOCK, false)
    fun setAynScreenLock(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(AYN_SCREEN_LOCK, v).apply()

    fun aynTrackpadShortcut(ctx: Context) = sp(ctx).getBoolean(AYN_TRACKPAD_SHORTCUT, false)
    fun setAynTrackpadShortcut(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(AYN_TRACKPAD_SHORTCUT, v).apply()

    // Gates WIP shell cards (Custom Recents and Gamepad Home) behind opt-in.
    // Auto-unlocks on upgrade when either pref is already enabled so active configs stay visible.
    fun experimentalShell(ctx: Context): Boolean {
        val p = sp(ctx)
        return if (p.contains(EXPERIMENTAL_SHELL)) {
            p.getBoolean(EXPERIMENTAL_SHELL, false)
        } else {
            launcherHome(ctx) || recentsOverlay(ctx)
        }
    }
    fun setExperimentalShell(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(EXPERIMENTAL_SHELL, v).apply()

    fun recentsOverlay(ctx: Context) = sp(ctx).getBoolean(RECENTS_OVERLAY, false)
    fun setRecentsOverlay(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(RECENTS_OVERLAY, v).apply()

    fun launcherHome(ctx: Context) = sp(ctx).getBoolean(LAUNCHER_HOME, false)
    fun setLauncherHome(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(LAUNCHER_HOME, v).apply()

    fun launcherFavorites(ctx: Context): String = sp(ctx).getString(LAUNCHER_FAVORITES, "") ?: ""
    fun setLauncherFavorites(ctx: Context, v: String) = sp(ctx).edit().putString(LAUNCHER_FAVORITES, v).apply()

    fun launcherTags(ctx: Context): String = sp(ctx).getString(LAUNCHER_TAGS, "") ?: ""
    fun setLauncherTags(ctx: Context, v: String) = sp(ctx).edit().putString(LAUNCHER_TAGS, v).apply()

    fun launcherPrevHome(ctx: Context): String = sp(ctx).getString(LAUNCHER_PREV_HOME, "") ?: ""
    fun setLauncherPrevHome(ctx: Context, v: String) = sp(ctx).edit().putString(LAUNCHER_PREV_HOME, v).apply()

    fun launcherImeDismiss(ctx: Context) = sp(ctx).getBoolean(LAUNCHER_IME_DISMISS, false)
    fun setLauncherImeDismiss(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(LAUNCHER_IME_DISMISS, v).apply()

    fun launcherUsage(ctx: Context): String = sp(ctx).getString(LAUNCHER_USAGE, "{}") ?: "{}"
    fun setLauncherUsage(ctx: Context, v: String) = sp(ctx).edit().putString(LAUNCHER_USAGE, v).apply()

    fun recentsLockedPackages(ctx: Context): Set<String> {
        val raw = sp(ctx).getString(RECENTS_LOCKED_PKGS, "") ?: ""
        if (raw.isBlank()) return emptySet()
        return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun setRecentsLockedPackages(ctx: Context, pkgs: Set<String>) {
        val encoded = pkgs.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString("\n")
        sp(ctx).edit().putString(RECENTS_LOCKED_PKGS, encoded).apply()
    }

    fun toggleRecentsLockedPackage(ctx: Context, pkg: String): Boolean {
        val cur = recentsLockedPackages(ctx).toMutableSet()
        val locked = if (pkg in cur) {
            cur.remove(pkg)
            false
        } else {
            cur.add(pkg)
            true
        }
        setRecentsLockedPackages(ctx, cur)
        return locked
    }

    fun autoLaunchApps(ctx: Context): String = sp(ctx).getString(AUTOLAUNCH_APPS, "[]") ?: "[]"
    fun setAutoLaunchApps(ctx: Context, json: String) = sp(ctx).edit().putString(AUTOLAUNCH_APPS, json).apply()

    fun changelogSeen(ctx: Context): String = sp(ctx).getString(CHANGELOG_SEEN, "{}") ?: "{}"
    fun setChangelogSeen(ctx: Context, json: String) = sp(ctx).edit().putString(CHANGELOG_SEEN, json).apply()

    // Tracks nativeLibraryDir so daemons restart onto the new binary after an APK upgrade.
    fun lastNativeDir(ctx: Context): String = sp(ctx).getString(LAST_NATIVE_DIR, "") ?: ""
    fun setLastNativeDir(ctx: Context, v: String) = sp(ctx).edit().putString(LAST_NATIVE_DIR, v).apply()

    fun pmdInheritM3Hue(ctx: Context): Boolean = sp(ctx).getString(PMD_HUE_MODE, "m3") != "manual"
    fun setPmdInheritM3Hue(ctx: Context, inherit: Boolean) =
        sp(ctx).edit().putString(PMD_HUE_MODE, if (inherit) "m3" else "manual").apply()

    fun pmdHueDeg(ctx: Context): Int = sp(ctx).getInt(PMD_HUE_DEG, 20).coerceIn(0, 359)
    fun setPmdHueDeg(ctx: Context, deg: Int) =
        sp(ctx).edit().putInt(PMD_HUE_DEG, ((deg % 360) + 360) % 360).apply()

    fun pmdDark(ctx: Context): Boolean = sp(ctx).getBoolean(PMD_DARK, true)
    fun setPmdDark(ctx: Context, dark: Boolean) = sp(ctx).edit().putBoolean(PMD_DARK, dark).apply()

    fun diagTelemetry(ctx: Context): Boolean = sp(ctx).getBoolean(DIAG_TELEMETRY, false)
    fun setDiagTelemetry(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(DIAG_TELEMETRY, v).apply()
}
