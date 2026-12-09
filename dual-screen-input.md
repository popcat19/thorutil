# Dual-screen input and display

Purpose: Define predictable Home and Swap behavior and desktop-oriented bottom-screen input.

## Home-safe Swap

`AynActions.swapWindows()` resolves the visible foreground apps before moving either. If only one screen has an app, move it to the other and explicitly leave the source on Home. Keep the app in recents. If neither screen has an app, do nothing. Preserve Previous App behavior.

Test App/App, App/Home, Home/App, Home/Home, and repeated swaps. Verify the move and Home routing on-device with the launchers users actually run.

## Trackpad and keyboard

Bottom-screen modes: Off, Trackpad, Analog. Start in Off. While Trackpad is active, reserve the bottom surface for relative pointer movement on the top screen.

The installed prototype supports relative motion, tap-to-click, and Exit. The header toggles the touch surface between 100% and a saved alternate opacity, default 80%. At 0%, the bottom app is visible but touches still route to the trackpad. The header and Exit remain visible. Pointer, tap, exit, and 0% input were verified on the Thor. The header, buttons, and touch surface use the active ThorUtil PMD palette at launch; the themed overlay was verified in `aec8670`.

Two-finger scrolling follows finger travel on both axes without moving the pointer or clicking on release. Stepped scrolling was verified on the Thor in `698a2e4`. Fractional flat scrolling and reopening Trackpad after Exit were verified in `bf5be0d`. The standard pointer keeps whole wheel steps.

### Flat pointer motion

Trackpad defaults to flat motion with ThorUtil accessibility enabled. Start standard pointer retains the relative `uinput` path for apps that need a physical-style mouse. Mouse Emu and external mice keep their existing settings. Android's acceleration control is per display and cannot isolate one mouse.

The flat backend sends absolute mouse events to the top display through the bundled root helper. An accessibility overlay draws the arrow because injected hover does not move Android's cursor sprite. Equal travel for slow and fast swipes, click alignment, and Exit were verified on the Thor with `5086975`. Pointer capture in Winlator and Moonlight still needs verification. A top-display rotation ends the session so the cursor does not keep stale bounds.

### Keyboard and modifiers

The `KB` button shrinks the non-focusable overlay to its header when IME pin is set to Bottom. The selected IME, Unexpected Keyboard in the target setup, is shown by the top app's text field. `Resume trackpad` restores the full touch surface. The prototype does not change the pin or force the keyboard to open. The keyboard handoff was confirmed on the Thor with `71ecd25`. A controller shortcut and automatic IME summon remain separate work.

Two-finger taps right-click and three-finger taps middle-click at the current pointer position. Motion beyond touch slop cancels the click; two moving fingers still scroll. Both buttons and continued scrolling were confirmed on the Thor with `722f4a3`. The standard pointer needs a separate check. The one-finger motion threshold is one quarter of the Android touch slop as of `af600f3`; multi-finger thresholds are unchanged.

The trackpad row can expose Ctrl, Shift, Alt, Super, Esc, Tab, and Space. Use physical-style key events so modifiers can combine with click, drag, scroll, or a keystroke. Start with Ctrl, Shift, and Space. Latch until the next action completes, and always release held input on exit, lock, or disconnect. Verify that adding the virtual keyboard does not suppress the software IME.

- Figma in a desktop-mode browser: Space + drag pans, Shift + click extends selection, Alt + drag duplicates, and the keyboard types into the selected text field.
- Local Winlator and X11/Wayland clients: verify mouse buttons and modifier forwarding independently.
- Hyprland via Moonlight: test Super + Enter and Super + drag. If the client or Android consumes Super or Alt+Tab, document a host-side remap instead of claiming passthrough.

### Absolute aim

`Start absolute aim` maps the bottom touch area to the full top display without changing its aspect ratio. A guide shows the mapped area. Touchdown positions the pointer immediately; only the first finger controls aim. Touch never clicks, and ThorUtil leaves shoulder mappings unchanged. Verify edge and center alignment, lift-and-land jumps, and simultaneous physical hits in the osu! client before adding a playfield crop or remaps.

## Analogue input

In Analog mode, map bottom touch to joystick axes and test whether apps combine the virtual device with the physical pad. Center axes on release and on mode exit, lock, or disconnect. Off must restore ordinary bottom touch immediately. Defer layouts and stick zones until the input path is proven.

## Display chrome

Hide only the gesture pill and keep swipe gestures and IME insets. Verify Home, Back, Recents, and keyboard behavior on both displays.

On Thor firmware `1.0.0.377`, SystemUI draws the pill with `NavigationHandle` and `QuickswitchOrientedNavHandle`. Both use `navigation_handle_radius` (2 dp) to size the drawn shape. A fabricated overlay named `com.android.shell:ThorUtilPillProbe` changes that resource to 0 dp. The user verified the pill disappeared and Back and swipe-up still worked. Gesture settings and the sampled bottom navigation inset stayed unchanged. IME, both-display coverage, and sleep/reboot behavior still need checks. Restore stock drawing with `su -c 'cmd overlay disable --user 0 com.android.shell:ThorUtilPillProbe'`.

The stock **Home bar settings at the bottom of gesture navigation** writes global `hide_nav_bar`. It was already `1` during diagnosis. Its live observer changes the visibility of the navigation bar root on SystemUI's context display. The separately observed `NavigationBar4` belongs to the bottom display. The stock **Disable the navigation bar on the secondary screen** option uses global `second_disable_back_gesture`; firmware `EdgeBackGestureHandler` uses it to reject bottom-display edge Back gestures, so it does not satisfy the visual-only requirement.

The intermittent green outline was not captured on this Thor. The [ES-DE Android FAQ](https://github.com/RetroDECK/ES-DE/blob/retrodeck-main/FAQ-ANDROID.md#can-i-use-the-android-soft-keyboard-to-enter-text-using-touch-and-swiping) documents a matching green border with a missing bottom portion when its built-in keyboard is disabled and the Android IME is combined with controller input. ES-DE attributes that issue to SDL. Confirm the app and trigger before attributing this device's outline to the same bug or changing any firmware setting.
