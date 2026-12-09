# Dual-screen input and display

Purpose: Define predictable Home and Swap behavior and desktop-oriented bottom-screen input.

## Home-safe Swap

`AynActions.swapWindows()` resolves the visible foreground apps before moving either. If only one screen has an app, move it to the other and explicitly leave the source on Home. Keep the app in recents. If neither screen has an app, do nothing. Preserve Previous App behavior.

Test App/App, App/Home, Home/App, Home/Home, and repeated swaps. Verify the move and Home routing on-device with the launchers users actually run.

## Trackpad and keyboard

Bottom-screen modes: Off, Trackpad, Analog. Start in Off. While Trackpad is active, reserve the bottom surface for relative pointer movement on the top screen.

The installed prototype supports relative motion, tap-to-click, and Exit. The header toggles the touch surface between 100% and a saved alternate opacity, default 80%. At 0%, the bottom app is visible but touches still route to the trackpad. The header and Exit remain visible. Pointer, tap, exit, and 0% input were verified on the Thor. The header, buttons, and touch surface use the active ThorUtil PMD palette at launch; the themed overlay was verified in `aec8670`.

Next add two-finger scroll. Left/middle/right click and modifier latches follow.

### Flat pointer motion

Target: default to flat motion for Trackpad only. Leave Mouse Emu and external mouse settings unchanged. Android 13 applies acceleration to the current relative `uinput` path after ThorUtil sends deltas. The firmware acceleration control is per display and does not isolate one mouse.

A root-only probe sent three absolute mouse hover positions to the top display. Android accepted all three, but the system cursor sprite stayed in place. An absolute backend needs a separate visible cursor or another device-specific route. Before making it the default, verify hover, button events, focus, rotation, and equal travel for slow and fast swipes. The installed Trackpad still uses Android acceleration.

A `KB` button and controller shortcut switch between full trackpad and the selected IME, Unexpected Keyboard in the target setup. Reuse ThorUtil's IME pin path. The important check is whether the keyboard can show on the bottom without taking input focus away from the top app. Some clients need to request the IME themselves. Do not claim universal summon until that works on-device.

The trackpad row can expose Ctrl, Shift, Alt, Super, Esc, Tab, and Space. Use physical-style key events so modifiers can combine with click, drag, scroll, or a keystroke. Start with Ctrl, Shift, and Space. Latch until the next action completes, and always release held input on exit, lock, or disconnect. Verify that adding the virtual keyboard does not suppress the software IME.

- Figma in a desktop-mode browser: Space + drag pans, Shift + click extends selection, Alt + drag duplicates, and the keyboard types into the selected text field.
- Local Winlator and X11/Wayland clients: verify mouse buttons and modifier forwarding independently.
- Hyprland via Moonlight: test Super + Enter and Super + drag. If the client or Android consumes Super or Alt+Tab, document a host-side remap instead of claiming passthrough.

## Analogue input

In Analog mode, map bottom touch to joystick axes and test whether apps combine the virtual device with the physical pad. Center axes on release and on mode exit, lock, or disconnect. Off must restore ordinary bottom touch immediately. Defer layouts and stick zones until the input path is proven.

## Display chrome

Hide only the gesture pill and keep swipe gestures and IME insets. Trace the owner of the green outline before choosing how to hide it. Treat the two controls as reversible, independent options. Verify Home, Back, Recents, and keyboard behavior on both displays.
