# Native helpers

- `mouse-bindings.def` shares controller bindings between Mouse Emu and Trackpad.
- `thor-mouse.c` Purpose: Bridge the gamepad and native pointer on AYN Thor.
  - Mouse Emu and Trackpad share TrackPoint gain, with independent hold timers and reversal detection per stick.
  - Both wheel axes use the same limit in Android notches per second.
  - HID capture merges HAT axes and D-pad buttons before Android key filtering.
  - Absolute aim can capture just the D-pad while forwarding both sticks.
- `stick-motion-test.c` Purpose: Check cursor and scroll motion on the host without opening input devices.
  - Run from repo root: `cc daemon/stick-motion-test.c -lm -o /tmp/stick-motion-test && /tmp/stick-motion-test`.
- `thor-fan.c` smooths fan speed changes.
- `thor-perf.c` adjusts the Odin performance profile.
- `thor-gamma.c` previews upper shadow curves and restores on loss of the UI heartbeat.
