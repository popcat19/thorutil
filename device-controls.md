# Device controls

Purpose: Define stick lighting and screen-off fan behavior while preserving Odin ownership where needed.

## Stick RGB

Odin Settings observes three `Settings.System` keys and writes to the stick LED driver. ThorUtil only needs to write those settings. Do not write LED driver nodes directly.

| Key | Value |
| --- | --- |
| `joystick_light_enabled` | Left,right pair of `0` or `1`. |
| `joystick_led_light_picker_color` | Left,right pair of hex colors. Odin accepts `#RRGGBB` and `#AARRGGBB`. |
| `led_light_brightness_percent` | Shared fraction, e.g. `0.02` for 2%. |

Verified on the Thor: left purple → left green → right purple, then right dimmed from 2% to 1%. All three original settings were restored. SystemUI's cached tile still reported Off during external writes with Quick Settings closed. The tile reads the same settings when refreshed; live refresh with Quick Settings open is unverified.

A quick toggle must preserve saved colors and per-stick enable selections. Config covers color and brightness. Verify agreement with the stock LED tile and Odin Settings after edits, sleep, and boot.

## Standby fan

The native fan daemon yields at screen-off. Measure duty, power, temperatures, and suspend on screen-off and lid close before proposing changes. If the hardware supports it, allow an opt-in, short cooldown for a hot screen-off transition. Keep lid-closed and pocket carry behavior stock. Treat unknown lid state or failed telemetry as a stock handoff. Leave firmware thermal protections in place.

A cool device must suspend as it does now. A hot device must return to stock within a hard time limit. Do not add a persistent wake lock or a standby polling loop. Verify with battery and charger runs, on wake, and when the user selects a stock fan profile.
