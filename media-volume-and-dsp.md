# Media volume and DSP

Purpose: Separate fine volume control from DSP gain and define a two-layer EQ stack without an external controller app.

## Volume contract

Default maximum: 100% at stock media gain. Each rocker step should move ±4 percentage points to match the Hyprland `wpctl` bindings. The Thor reports a 0–15 music stream, and the secondary speaker has its own 0–15 vendor control.

Firmware `AudioService` reads `ro.config.media_vol_steps` during init. With the one-boot Magisk probe, AudioService and audio policy both reported 0–25. Rocker events moved one index at a time (4 percentage points), including 11/25 → 10/25. The stock panel appeared. On the speaker route, policy reported −17.363 dB at 11/25 and −19.897 dB at 10/25; this verifies a real gain change in the audio stack, not acoustic loudness. The speaker policy curve was unchanged. The probe script removed itself.

After reboot, `ro.config.media_vol_steps` was unset, the stock maximum returned to 15, and the saved Bluetooth index remained 9 (60% instead of 36%). The USB safe-volume index returned to 20 in internal tenths; the wired limit remained 100. The probe neither migrates saved indices nor changes hearing-protection settings. Saved indices map to lower percentages at 25 steps and higher percentages when stock 0–15 returns. Safe media volume stayed active; the wired limit remained index 10 (40% instead of 67%), while the USB limit changed from 2 to 4. Verify rollback, stock slider range, and wired and Bluetooth behavior before shipping a persistent setting. A separate boost indicator is needed if gain exceeds what the stock slider represents.

Boost is a separate opt-in, off by default and disabled for headphones by default. Start by validating a 150% ceiling (about +3.5 dB), then consider 200% (about +6 dB) only if the limiter and hardware headroom are verified. Clear boost on route changes. Never change preset preamp when the rocker changes.

## Preset layers

| Layer | Route | Import contract |
| --- | --- | --- |
| Personal APO EQ | Global on supported media paths | Preserve filter type, frequency, gain, Q, and preamp from the source. The first fixture is a ten-bell, zero-preamp APO export. |
| Joey's Thor tuning | Built-in speakers only | Import GraphicEQ and supported DSP settings, including postgain and limiter. Expose stereo widening through a trusted built-in option if supported. |

Joey's [preset archive](https://github.com/androosio/thortune/blob/main/app/src/main/assets/app/support/conf_files/joeys_retro_handhelds_preset.tar) declares +15 dB postgain, a –0.1 dB limiter threshold, 500 ms limiter release, and LiveProg stereo widening. Do not execute imported LiveProg. Report unsupported fields in the preview; do not silently drop them. Check redistribution terms before bundling the preset. Keep personal presets out of Git.

Keep both layers independently switchable. Measure the combined response and clipping margin before enabling rocker boost. A GraphicEQ approximation is not a faithful import of the original APO filters and must be labeled as such if offered.

## Backend proof

A temporary target-SDK-35 probe with `MODIFY_AUDIO_SETTINGS` attached to JamesDSP 4.01 (`f27317f4-c984-4de6-9a90-545759495bf2`) on session 0 and reported `hasControl=true`. AudioFlinger confirmed one client with control. The effect stayed disabled, and the chain was empty before attachment and after release. The probe was uninstalled. Both existing controller effects were absent during the test; Equalizer's AOSP Dynamics Processing effect had owned session 0 beforehand.

On this Thor, JamesDSP is supplied by ThorTune's mounts, not stock firmware. Stopping the controller apps did not remove the loaded backend. The probe used the hidden UUID-based `AudioEffect` constructor with the device's existing `hidden_api_policy=1`. Attachment without that policy and persistence without ThorTune are unverified.

A speaker A/B test on session 0 verified JamesDSP's GraphicEQ processing. A temporary probe played 1 kHz and 2.5 kHz tones at speaker index 6/25 and alternated flat and a 9 dB cut around 1 kHz. Relative to the 2.5 kHz reference, the onboard mic measured cuts of 9.05 dB and 9.15 dB against the neighboring flat phases. Flat ratios repeated within 0.08 dB. `UNPROCESSED` capture did not recover a reliable tone at this test level; `VOICE_RECOGNITION` did. This verifies an acoustic change, not calibrated frequency response or boost headroom. The probe kept only tone levels, released the effect, restored mute at 0/25, and was uninstalled.

GEP 3.4's APO text and EasyEffects `Bell` / `APO (DR)` export match to rounding: ten filters, shared left/right curve, zero preamp. The probe compiled the APO bell frequency, gain and Q values into normalized biquad coefficients at 44.1 and 48 kHz and passed those data to JamesDSP's existing [DDC stage](https://github.com/james34602/JamesDSPManager/blob/5aed6a4a9a4cb109e2d8246e103bb1578cb83cfb/Main/libjamesdsp/jni/jamesdsp/jdsp/Effects/vdc.c#L257-L365). No new DSP engine or LiveProg was used. JamesDSP processed stereo PCM at 48 kHz. Over two flat/bell comparisons, the measured response shape from 750 Hz to 10.5 kHz matched the calculated cascade within 0.55 dB after normalizing at 10.5 kHz. Absolute levels showed about 1.3 dB of extra attenuation across most of that range. The 300 and 475 Hz results varied more. Do not claim calibrated parity, stereo separation measurement, or 44.1 kHz route verification from this run.

An existing JamesDSP controller took control as playback started on the first pass. The isolated retry worked after stopping it. Afterward the controller service was running again, the probe was removed, and speaker volume was restored to muted 0/25. Check competing controllers again before enabling ThorUtil DSP.

The next speaker probe loaded the GEP 3.4 DDC coefficients and the `thor-gep1` archive's 19 GraphicEQ nodes into the same effect, using independent commits (`10009`, `10006`) and enable switches (`1212`, `1210`). It cycled flat, bell-only, graphic-only, and both, then repeated in reverse. Speaker volume was 6/25, with 0 dB postgain and no LiveProg or stereo widening. AudioFlinger showed one controlling client and two-channel 48 kHz processing. The measured mean cuts relative to flat were:

| Hz | Bell (dB) | Graphic (dB) | Both (dB) |
| ---: | ---: | ---: | ---: |
| 947 | -11.65 | -19.30 | -30.66 |
| 1350 | -9.23 | -20.48 | -27.24 |
| 1890 | -10.71 | -21.59 | -30.68 |
| 3771 | -11.94 | -23.14 | -33.83 |
| 7524 | -9.09 | -6.08 | -13.61 |
| 10500 | -4.42 | -1.41 | -4.14 |

Both stages work concurrently and independently. At these frequencies the combined cut differed from the sum of the separate cuts by 0.29 to 2.47 dB. Lower-frequency combined signals approached the mic noise floor. Calibrated gain parity and boost headroom remain unverified. The probe was removed, the original controller restarted, session 0 released, and speaker volume restored to muted 0/25.

A silent Buds2 route probe confirmed actual A2DP routing (`AudioDeviceInfo.TYPE_BLUETOOTH_A2DP`), successful DDC-on/GraphicEQ-off commands, and an enabled 48 kHz stereo JamesDSP instance. No acoustic headphone measurement was made. Thor firmware rewrites positive audio effect session IDs to session 0 (`AudioFlinger: admin: createEffect sessionId 0: sessionId_old 705`), so per-track attachment cannot isolate routes or competing controllers on this firmware. Pausing the existing JamesDSP controller restored control; the separate Dynamics Processing effect remained attached. While Buds2 remained connected, `setPreferredDevice(speaker)` returned true but the playing track still reported A2DP. The probe aborted without enabling speaker GraphicEQ. A later AudioService dump showed the speaker route at muted 0/25 while audio policy still selected A2DP for media and retained the Buds2 index of 9/25. No stream-volume calls were made by the probe. The probe was removed and the JamesDSP service restarted. Do not depend on device presence or a successful preferred-device request alone.

The follow-up silent playback monitor observed physical A2DP → speaker → A2DP switching during one session. On each route change it disabled the effect, cleared the speaker stage, sent the route-specific enable commands, and re-enabled the effect. The reported states were DDC on / GraphicEQ off, DDC on / GraphicEQ on, and DDC on / GraphicEQ off. The probe retained control, completed successfully, and made no stream-volume calls. Buds2 returned to 9/25 and speaker index stayed at 0/25. The original controller restarted and the probe effect was released. This verifies route observation and command acceptance for those transitions, not acoustic isolation, simultaneous output routing, idle routing, or protection against transient route changes before the observer runs.

With ThorTune's engine disabled and after a reboot, its config bind mounts and soundfx tmpfs mounts were absent, and AudioFlinger did not register JamesDSP. A local-only Magisk module `thorutil-dsp` was staged with the previously tested 64-bit library and the stock SKU XML with exactly two registration elements added. No stock partitions or running audio services were modified. No effect is automatically enabled. Disable the module and reboot to revert. After cold boot, both module files were mounted from `/adb/modules/thorutil-dsp` with the expected hashes and stock SELinux contexts. No ThorTune audio mounts were present. AudioFlinger registered JamesDSP 4.01. A disabled attachment probe loaded both EQ data payloads and returned `hasControl=true`, `enabled=false`, effect ID 35. The existing JamesDSP controller joined the effect as a second client and regained control on probe release; the probe was uninstalled. This verifies independent backend registration and parameter acceptance after reboot, not exclusive ownership or acoustic processing on the standalone installation. Distribution requires a verified redistributable library build and firmware-specific config validation.

ThorUtil owns preset import, effect attachment, and persistence. Next, implement exclusive controller ownership checks and a fail-closed route policy for real playback. Expose built-in stereo widening separately, off by default. Keep programmable LiveProg opt-in work deferred; the `thor-gep1` archive contains both EQ stages, +15 dB postgain, and an enabled script, so do not apply it wholesale.

Pass criteria: speakers receive both layers; wired and Bluetooth receive only the global APO layer on supported paths. Measure the response instead of relying on a process ID. Verify after cold boot with no manual app launch, sleep/wake, service restart, route changes, and playback in representative games and media apps. Direct and offload paths require their own checks.
