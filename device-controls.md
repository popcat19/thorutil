# Device controls

Purpose: Define stick lighting and screen-off fan behavior while preserving Odin ownership where needed.

## Stick RGB

Use the existing Odin settings before considering direct LED control: `joystick_light_enabled`, `joystick_led_light_picker_color`, and `led_light_brightness_percent`. Check the firmware observers and round-trip semantics before building the UI. A quick toggle must preserve saved colors and per-stick enable selections. Config covers color and brightness. Verify live hardware response and agreement with the stock LED tile and Odin Settings after edits, sleep, and boot.

## Standby fan

The native fan daemon yields at screen-off. Measure duty, power, temperatures, and suspend on screen-off and lid close before proposing changes. If the hardware supports it, allow an opt-in, short cooldown for a hot screen-off transition. Keep lid-closed and pocket carry behavior stock. Treat unknown lid state or failed telemetry as a stock handoff. Leave firmware thermal protections in place.

A cool device must suspend as it does now. A hot device must return to stock within a hard time limit. Do not add a persistent wake lock or a standby polling loop. Verify with battery and charger runs, on wake, and when the user selects a stock fan profile.
