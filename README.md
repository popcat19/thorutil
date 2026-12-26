# ThorUtil

IME pin persistence, native mouse emulation and top display rotation control for the AYN Thor.

## Features

- **IME Pin Persist**: saves your chosen keyboard spawn screen (top/bottom) and restores it after sleep, reboot, or OdinSettings/BetterDualScreenAssistant resets
- **Native Mouse Mode**: OS-level pointer driven by left stick, right stick vertical and horizontal wheel scroll, with proper dead zone and no fake touch events
- Quick Settings tiles for mouse mode, IME pin and top display rotation
- **Top display rotation**: Auto, Portrait or Landscape via tile or app, plus an optional rotate button when the device is held the other way. Portrait works by holding a 1×1 overlay; it turns off Odin's Force Landscape while active and restores it on Auto
- **Gesture pill**: Display → Gesture pill keeps the lower screen's pill hidden on AYN Thor Android 13 with gesture navigation. Needs Shizuku or root. ThorUtil checks the bar on start, wake and unlock, and every 30 seconds while a screen is on, and only acts if it is showing. Apps on the lower screen also get the bar's space. Turning it off stops the checks; the pill returns the next time Android shows it. Tested on firmware .377.
- **Odin shortcut clear**: one button empties Odin's gamepad-to-mouse shortcut so it can't fight the daemon, with restore
- Toggle mouse via QS tile or double-press Select
- A = left click, X = right, R3 = middle, B = back, Y = forward; L3 moves the pointer between screens
- Canvas workflow: hold R3 and move the left stick to middle-drag pan, right stick scrolls to zoom
- D-pad, shoulders, and Start pass through to apps
- **AYN combos** (accessibility service): AYN+L1/R1 focus top/bottom, AYN+Select swap focus, AYN+Start swap windows, AYN+B toggle recents (top), AYN+X mouse mode. Lone AYN tap still opens the AYN menu
- **Pad combos**: Home+L1/R1 home on top/bottom, Back+L1/R1 previous app on top/bottom. Lone Back goes to the touched or focused screen, lone Home to the focused screen
- Mouse mode starts on the last touched or focused screen
- Toast and haptic feedback per action type: bip = on/top/auto, brt = off/bottom/fixed
- **Bottom volume link**: optional, syncs the bottom speaker volume (`secondary_screen_volume_level`) to media volume; replaces the thorvolume app
- **DSP (experimental)**: Sound → DSP requires root, the JamesDSP 4.01 backend and no competing controller. Lower volume before tuning. Continue once per app process to accept the first slider change or Apply. Sliders save live, even with a preset pending. Switches and preset imports wait for Apply. Discard drops staged edits; Undo restores the previous adjustment.
  - Output boost works with or without EQ. Speakers, wired, USB, Bluetooth and HDMI each have a 100–200% slider shared by all devices of that type. 100% adds no gain; 200% adds 6.02 dB before the limiter at every media volume. Android volume steps stay unchanged.
  - Personal EQ uses zero-preamp APO bell filters on all five output types, including HDMI, USB accessories and Bluetooth LE speakers. Set Personal makeup to 7 dB to offset EQ headroom. Speaker EQ uses its own makeup instead and only runs on built-in speakers without external outputs connected.
  - Imported EQ layers start disabled. Speaker bundles support GraphicEQ, dynamic bass, quiet lift, fixed width-2 LiveProg stereo, JSON import/export and data-only JamesDSP Manager tar import. No arbitrary scripts.
- **Smoothed fan curve**: optional native daemon (`libthorfan.so`) driving the fan from board soak (`xo-therm`) with averaging, hysteresis, slew limits and a sustained junction guard; replaces Odin Smart and yields when you pick Quiet, Sport or Off
- Privilege via Shizuku, or root as a fallback; the daemons start whenever Shizuku comes up

## Requirements

- AYN Thor (Android 13+, arm64)
- Shizuku 13.6+ running, or root
- Odin mapping's own gamepad-to-mouse mode turned off while the daemon runs (use Clear Odin shortcut), Pathfinder uninstalled or its AYN and Select-double binds cleared
- Display over other apps permission for rotation (the app grants it via Shizuku or root)

## Install

1. Install the APK from [Releases](https://github.com/popcat19/thorutil/releases) (Obtainium works with this repo URL)
2. Start Shizuku, open ThorUtil, tap Request Shizuku
3. Add the IME Pin, Mouse Emu and Rotation quick settings tiles
4. For boot start, turn on Shizuku "Start on boot" (works without root on a trusted Wi-Fi) and ThorUtil "Start daemon with Shizuku"

From 0.4.0 releases use a release key. Updating from 0.3.x needs one uninstall and reinstall. Later updates install in place; use config export to keep settings across reinstalls.

Release cert SHA-256: `31bbf3ecf29910736b3e7c65cc16cb8b47f24c6d92044a358dff439a56cd93f2`

The daemon runs as the shell user and keeps its state in `/data/local/tmp/thorutil-mouse.state` (`<active> <pid>`). `kill -USR1 <pid>` toggles mouse mode. While `/data/local/tmp/thorutil-mouse.suspend` exists the pad is released and the hotkey is ignored; `kill -USR2 <pid>` makes the daemon re-read it. The app creates the file while the lockscreen is up ("Off on lockscreen", on by default).

## Stick tuning

In **Mouse Emu**, set **Pointer limit** and **Scroll limit**, then press **Start** for **Apply tuning**. Restart an active Trackpad session to pick up changes. Both sticks use a TrackPoint response with a radial deadzone (2% by default). Small movements up to 25% tilt stay steady. Above that, each stick accelerates independently. At 50% tilt or more, speed starts at 80% of the rate for that tilt, then rises smoothly from 128 to 768 ms. Return to 25% tilt or less, reverse, or turn 90° to restart the ramp. The speed limit applies at 90% tilt and beyond, including diagonals.

Fresh installs start at 2% deadzone, 1200 px/s and 12 wheel notches/s. Updates keep your existing tuning. Set **Scroll limit** to 240 to match desktop scrolling, or 0 to disable stick scrolling. Android receives whole wheel notches, with fractions carried between updates. Two-finger scrolling is independent.

The pointer control shows the full-tilt speed, 3.2 times the stored reference speed. Configs and the daemon’s `-p` option use the reference value: 375 on fresh installs, or 1000 on upgrades with no saved pointer speed. The `-s` option uses the wheel limit directly.

## Display saturation

On AYN Thor Android 13, open **Display → Display saturation** with both screens on. Requires root Shizuku or su. The presets and 1% slider adjust both screens together. **Stock** sets 100%. Starting from stock, turning on **Apply automatically** applies 80% unless you already chose a level. Opening the card leaves both screens unchanged. This is a saturation adjustment, not a measured sRGB profile.

Hold **Y** or the **Hold to compare** prompt to see the original level. Release to return to your adjustment. **Restore original** returns to the level detected before the first change and turns off auto-apply. ThorUtil checks both screen transforms and reports levels to the nearest percent. It leaves the system's saved saturation property alone. With auto-apply on, ThorUtil reapplies the chosen level at boot or when Shizuku connects. Avoid running a second saturation utility.

## AMOLED calibration

On rooted Thor firmware `Thor_V1.0.0.377_20260206_165408_user`, open **Display → AMOLED calibration → Start calibration** with both screens on. The gray pattern opens above the controls. Use **Hide pattern**, Prev or Recents to switch back to Termux without interrupting calibration.

**Pattern brightness** and **Gray** affect only the upper test window. **OS brightness** saves the upper display's Android brightness on release. Hide the pattern to see the result. Reset and Exit keep that setting. The OS slider requires manual brightness.

Start with **A · Original**. **B · Corrected** previews a 6% green cut in shadows. Adjusting a color or cutoff also selects B. Each cut tapers back to zero at the cutoff. Check each panel at its usual brightness before copying a preset. A global curve cannot correct individual patches of grain.

**Save profile** stores the RGB cuts, cutoff and two OS brightness points. **Load** opens a saved profile for editing. **Enable** selects one for everyday use. **Disable** restores stock. **Export** and **Import JSON** transfer one upper-panel profile at a time. Imports get a unique name and stay inactive.

B previews full strength for up to five minutes. Exiting or hiding the lower controls resumes the enabled profile. By default, correction is full through 2% OS brightness, half at 6%, and off at 10%. The fade is linear between the two points. Keeper resumes the selection on wake and boot when both screens are on. The helper needs root through Shizuku or `su`. Loss of the helper heartbeat triggers restoration.

## Android keyboard and trackpad

In **Controls → Mouse & trackpad**, enable **HID keyboard** and start Trackpad. Both screens must be on. This mode requires root and overlay permission. Turn Mouse Emu off when using Full Mouse Emu controls. For a browser on the upper screen, pin the keyboard to the lower screen and enable Android’s on-screen keyboard with hardware keyboards. ThorUtil leaves those settings and the current IME unchanged.

- **IME** brings the lower keyboard task to the foreground or hides its keyboard. No text field is required in the upper app. Use the space above the keyboard as a trackpad.
- Hold **Ctrl**, **Shift**, **Alt** or **Space** while clicking or dragging. Hold **Left** or **Right** while moving a second finger. Try Shift+click to extend a selection and Space+drag to pan a Penpot canvas.
- Enable **Top trackpad** before starting to use the entire upper touchscreen for relative gestures. This replaces direct touch during the session. It also works without HID keyboard.
- **Natural scroll** is on by default for both Android trackpads. Turn it off to restore the previous vertical two-finger direction. Horizontal panning and right-stick scrolling stay unchanged.
- Tap **Exit** or tap a trackpad with four fingers to restore direct touch. Turning off the screen ends the session.

With ThorUtil accessibility enabled, **Start trackpad** uses a flat cursor on both trackpads. Touching either pad shows the cursor immediately. Its idle timeout starts after the last finger and mouse button lift. Trackpad sensitivity sets the movement scale. Mouse Emu controls the idle timeout, face button passthrough and stick tuning. **Start standard pointer** uses Android’s system pointer.

A short, slow swipe can leave the pointer still for about 0.4 seconds on the upper pad or 0.32 seconds on the lower pad. Sensitivity scales movement once the panel reports it. See [first-motion measurements and firmware findings](docs/trackpad-first-motion.md).

The session creates a local Android virtual keyboard routed to the upper display. Text commits support US printable ASCII, Tab, Enter and Backspace. Commits containing unsupported characters are skipped in full. Browser handling of shortcuts and mouse gestures varies. HID keyboard and Top trackpad default to off and leave Absolute aim unchanged.

### HID softkeys

With Trackpad stopped and **HID keyboard** enabled, open **Controls → Mouse & trackpad → Edit softkeys**. Separate keys with spaces and start a new line for an optional second row. **Save** applies the layout on the next start. **Reset** restores the default in the editor. IME and Exit always follow the first row.

The default is `CTRL SHIFT ALT SPACE M1 M2`. Choose **ThinkPad** and **Save** for an inverted-T arrow cluster, editing keys and page navigation. IME and Exit fill the two remaining slots on the first row.

```text
ESC  TAB   HOME END  UP   DEL
CTRL SHIFT ALT  LEFT DOWN RIGHT PGUP PGDN
```

For canvas shortcuts, start Trackpad with accessibility enabled and **HID keyboard** on. The flat pointer requests that Android keep the keyboard connected to the lower screen when clicking the upper app. **Start standard pointer** uses Android’s own focus behavior.

Use up to six keys on the first line and eight on the second. `M1` and `M2` hold left and right mouse buttons. Other choices include `META`, `ENTER`, `BS` (Backspace), `DEL`, `INS`, `PGUP`, `PGDN`, `F1` through `F12`, individual letters, digits and US punctuation. Letter names are case-insensitive. Hold Shift for uppercase. Shifted symbols such as `!` send a single tap.

## Thor Hyprland

Use the [Thor Nix chroot](https://dawn.wine/popcat19/popcat19-nixos-hm/src/branch/dev/configuration/termux/setup.md) with its `--wayland` launcher. The standalone ARM64 companion `dev.popcat19.thorwayland` needs no Android permissions. Termux uses Magisk for the chroot mounts and display lifecycle. Hyprland runs as the Termux UID.

Build from native Termux with JDK 17+, Android platform 35 under `$ANDROID_HOME` or `~/android-sdk`, `aapt`, `d8`, `zipalign`, `apksigner`, `zip`, `unzip`, `curl`, `python`, `coreutils` and `util-linux`.

```bash
cd ~/thorutil
bash wayland_host/build.sh
apk=wayland_host/build/thor-wayland.apk
su -c "pm install -r -S $(stat -c %s "$apk")" < "$apk"
mkdir -p ~/.local/bin
ln -s "$PWD/tools/hyprland-session.sh" ~/.local/bin/thor-hyprland
thor-hyprland --check
thor-hyprland
```

Keep Thor open and unlocked. The check verifies the 1280×720 surface, FD740 renderer, Noctalia bar, IPC and Foot client. It samples only the companion surface and saves no images. Closing the first Foot window ends the session.

- Fuzzel opens with Alt+Space, Super+A or the pad Launcher button.
- The Noctalia launcher opens with Alt+Shift+Space.
- Foot opens with Alt+Return or the pad Terminal button. Kitty opens with Super+T.
- Alt+Q closes the focused window. Alt+Shift+M exits Hyprland.

Use `thor-hyprland --pad` for ThorUtil’s relative Trackpad on Screen-2. Enable the screen before starting. The companion builds `TrackpadTouchView` with the repo’s Gradle wrapper and uses 100% sensitivity. The palette comes from `~/.termux/colors.properties`. The companion runs independently of the installed ThorUtil service and its preferences.

- Slide one finger to move. Tap once to click. Tap twice and hold the second tap to drag.
- Tap with two fingers or in the bottom-right corner for right click. Tap with three fingers for middle click. Slide two fingers to scroll.
- Four-finger taps leave the pad and buttons visible. The standalone ThorUtil overlay keeps its passthrough gesture.
- Tap Keyboard to show or hide the current Android IME, including Unexpected Keyboard. Android controls its placement. The companion leaves the IME choice and pin settings unchanged.
- In Unexpected Keyboard, enable Meta under **Add keys to the keyboard**. On the standard layout, swipe up and right from Ctrl for Super. Tap A next to open Fuzzel.
- Type into the focused Wayland app. The host uses a US keymap and accepts printable ASCII, Tab, Enter, Backspace, Delete and key events with Shift, Ctrl, Alt or Super. Text commits containing unsupported characters are skipped in full.
- The remaining buttons provide left and right click, Esc, Enter and Close. Omit `--pad` to leave the lower screen free.

`thor-hyprland --pad --check` opens a temporary Fuzzel menu. The companion shows the keyboard, sends `thorx` and Backspace through its input connection, then simulates a two-finger swipe. The guest checks the selected row without executing it. The check also verifies all five clicks and releases, cursor motion, pad persistence and Meta+A. Use the updated Thor Home Manager generation and companion 0.7 or newer.

The build extracts the Wayland host, Turnip and supporting libraries from the hash-pinned [Trierarch 0.6.1 release](https://github.com/Beauty114514/trierarch-app/releases/tag/v0.6.1). See the [native sources and licenses](https://github.com/Beauty114514/trierarch-packages). The APK and local signing material are for device use. Keep `~/.local/share/thor-wayland` private and retain it for upgrades. The regular ThorUtil APK is unchanged.

## Thor Wayland session

Set up the [Thor chroot](https://dawn.wine/popcat19/popcat19-nixos-hm/src/branch/dev/configuration/termux/setup.md) including the `--x11` launcher, Termux:X11 app and CLI packages. Run these in native Termux:

```bash
bash ~/thorutil/tools/wayland-session.sh --check
bash ~/thorutil/tools/wayland-session.sh
```

The check runs a short Wayland protocol test inside Foot and exits. The interactive command opens Termux:X11 with Weston, Foot and Fish. Keep the Termux tab running. Exit the original Foot shell to end the session. Display `:19` uses a fresh Xauthority file and no TCP listener. No boot service is installed.

## Thor firmware upgrade

Run the host-side guide from the repo with Python 3.10+ and `adb` from Android platform-tools. Connect the Thor, unlock it, and authorize USB debugging. For `.377` → `.492`:

```bash
python3 tools/firmware-upgrade.py --from 1.0.0.377 --to 1.0.0.492 --check
python3 tools/firmware-upgrade.py --from 1.0.0.377 --to 1.0.0.492 --mode magisk
```

Use `--mode stock` for a stock Thor with a locked bootloader, and `--serial SERIAL` when ADB lists multiple devices. Change `--from` and `--to` for another version pair. Preflight checks the connected Thor, source version and running A/B slot. It cannot establish OTA eligibility. Proceed only if the built-in updater offers the exact target and can defer restart. No direct `.377` → `.492` OTA or Magisk root retention on the Thor has been verified here.

Each `yes` confirms a step already completed in the updater or Magisk. The helper never installs, flashes, switches slots or reboots. If interrupted after starting the OTA or touching Magisk, check the device's current state before taking another step; restarting the guide does not resume the procedure. After the manual restart, the helper checks the target version and opposite slot. If ADB is not ready, it offers up to two verification retries on the same serial without replaying the OTA steps. Confirm Magisk status in its app. See the [Magisk OTA guide](https://topjohnwu.github.io/Magisk/ota.html) for the upstream workflow.

## Thor memory session

Before upgrading from a build with RAM Mode, close the watched app, turn RAM Mode off in the old build, and wait for the card to report that RAM is restored. If restoration is pending or incomplete, reboot with RAM Mode off and let the old build finish cleanup before updating. The new build no longer moves RAM blocks or restores the old layout.

Run `su -c '/system/bin/sh -s -- watch' < ~/thorutil/tools/memory-session.sh` in a Termux tab on a rooted Thor. Use `status` instead of `watch` to inspect the scores.

The foreground command checks the main processes of Termux, Droid Deck, Honkai Star Rail and Arknights Endfield every five seconds. It requests `oom_score_adj=-100` for active apps and skips cached apps. Ctrl+C restores the previous scores for matching processes that still have the session value. Android can revise priorities independently. LMKD can still kill an app. Global thresholds, boot services and the kernel memory layout stay unchanged.

## Build

The input, fan and performance daemons use `zig cc` with musl. The gamma helper uses Android NDK `29.0.14206865` for the vendor display client. The flake includes the NDK, SDK 35, JDK 17, Gradle and Zig.

```bash
nix develop
./gradlew assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`.

Release signing reads `~/key/thorutil-release.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`); without it the debug key is used.

## Roadmap

Planned work and commit goals: [ROADMAP.md](ROADMAP.md).

## License

Apache-2.0
