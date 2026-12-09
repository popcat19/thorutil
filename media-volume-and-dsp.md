# Media volume and DSP

Purpose: Separate fine volume control from DSP gain and define a two-layer EQ stack without an external controller app.

## Volume contract

Default maximum: 100% at stock media gain. Use a proposed 200-tick internal scale where 200 means 100%, and a rocker delta of ±8 ticks (±4 percentage points) to match the Hyprland `wpctl` bindings. Clamp at mute and max. Finer positions must produce real gain differences and keep the stock panel honest; the Thor reports a 0–15 music stream and the secondary speaker has its own 0–15 vendor control.

Firmware `AudioService` reads `ro.config.media_vol_steps` during init. A raised limit alone does not implement the rocker delta, boost, or finer control on every route. Check stock panel behavior, safe media volume, and output gain on speaker, wired, and Bluetooth before choosing the mechanism. A separate boost indicator is needed if gain exceeds what the stock slider represents.

Boost is a separate opt-in, off by default and disabled for headphones by default. Start by validating a 150% ceiling (about +3.5 dB), then consider 200% (about +6 dB) only if the limiter and hardware headroom are verified. Clear boost on route changes. Never change preset preamp when the rocker changes.

## Preset layers

| Layer | Route | Import contract |
| --- | --- | --- |
| Personal APO EQ | Global on supported media paths | Preserve filter type, frequency, gain, Q, and preamp from the source. The first fixture is a ten-bell, zero-preamp APO export. |
| Joey's Thor tuning | Built-in speakers only | Import GraphicEQ and supported DSP settings, including postgain and limiter. Expose stereo widening through a trusted built-in option if supported. |

Joey's [preset archive](https://github.com/androosio/thortune/blob/main/app/src/main/assets/app/support/conf_files/joeys_retro_handhelds_preset.tar) declares +15 dB postgain, a –0.1 dB limiter threshold, 500 ms limiter release, and LiveProg stereo widening. Do not execute imported LiveProg. Report unsupported fields in the preview; do not silently drop them. Check redistribution terms before bundling the preset. Keep personal presets out of Git.

Keep both layers independently switchable. Measure the combined response and clipping margin before enabling rocker boost. A GraphicEQ approximation is not a faithful import of the original APO filters and must be labeled as such if offered.

## Backend proof

ThorUtil owns preset import, effect attachment, and persistence. Test whether it can attach to the device's existing JamesDSP implementation as the sole controller, with other EQ controllers off. Do not assume a loaded effect library is stock on all firmware builds. Test the exact parametric filter capability independently of the GraphicEQ stage. If JamesDSP cannot run both, validate any second built-in stage against the APO response before advertising parity. Consider a custom native effect only if installed backends cannot cover the required routes and filters.

Pass criteria: speakers receive both layers; wired and Bluetooth receive only the global APO layer on supported paths. Measure the response instead of relying on a process ID. Verify after cold boot with no manual app launch, sleep/wake, service restart, route changes, and playback in representative games and media apps. Direct and offload paths require their own checks.
