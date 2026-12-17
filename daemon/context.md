# Native helpers

- `mouse-bindings.def` shares controller bindings between Mouse Emu and Trackpad.
- `thor-mouse.c` Purpose: Bridge the gamepad and native pointer on AYN Thor.
  - HID stick capture merges HAT axes and D-pad buttons before Android key filtering.
- `thor-fan.c` smooths fan speed changes.
- `thor-perf.c` adjusts the Odin performance profile.
- `thor-gamma.c` previews upper shadow curves and restores on loss of the UI heartbeat.
