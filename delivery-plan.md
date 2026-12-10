# Delivery plan

Purpose: Sequence independent ThorUtil changes and define the proof needed before expanding them.

## Roadmap

```mermaid
flowchart TD
    swap["Verified: Home-safe Swap"] --> rgb["Verified: Odin RGB hardware writes"]
    rgb --> rgb_ui["Installed: ThorUtil RGB controls"]
    rgb_ui --> trackpad["Verified: flat pointer, tap, exit, and 0% opacity"]
    trackpad --> trackpad_scroll["Verified: two-finger scrolling"]
    trackpad_scroll --> trackpad_next["Verified: pinned keyboard handoff"]
    trackpad_next --> trackpad_buttons["Verified: right and middle click"]
    trackpad_buttons --> analog["Prototype Analog mode"]
    trackpad --> dsa["Deferred: review DSA replacement"]
    chrome["Trace gesture pill and green outline owners"] --> hide["Test reversible display chrome controls"]
    hide --> dsa
    volume["Verified: 4-point speaker rocker steps"] --> volume_routes["Verify rollback, slider range, and other routes"]
    volume_routes --> boost["Optional: test 150% boost with limiter"]
    dsp_attach["Verified: isolated JamesDSP attachment"] --> dsp_cut["Verified: speaker GraphicEQ cut"]
    dsp_cut --> dsp_bells["Verified: APO bell response shape on 48 kHz speakers"]
    dsp_bells --> dsp_stack["Verified: independent and combined EQ stages on speakers"]
    dsp_stack --> dsp_routes["Verified: preset commands across A2DP / speaker transitions"]
    dsp_routes --> dsp_boot["Verified: independent cold-boot registration and disabled attach"]
    dsp_boot --> dsp["Implement controller ownership and real-playback route policy"]
    dsp --> boost
    dsp --> packs["Ship local data pack import and rollback"]
    packs --> updates["Later: check for pack updates"]
    fan["Measure stock screen-off fan behavior"] --> cooldown["Test bounded cooldown when hot"]
```

Swap → RGB → Trackpad is the planned order. Display chrome, audio, and fan checks can run independently.

## Onboarding

Fresh installs leave device-affecting features inactive until the user opts in. Offer a first-run choice of conservative stock-like behavior or the opinionated ThorUtil profile, with a preview of each feature and required privileges. Preserve existing preferences on upgrades. Seed preset data without starting the corresponding feature: the speaker EQ includes the fixed width-2 LiveProg StereoWide default, but the speaker layer remains opt-in and explicit StereoWide choices take precedence. Provide a way to review or reset the selected profile later. Do not tag a release until the trackpad refinements and onboarding acceptance checks are ready.

## Acceptance checks

| Slice | Change | Proof |
| --- | --- | --- |
| Home-safe Swap | Select visible apps only and leave the source on Home when moving one app. | Verified both App/Home directions on the Thor with [CI build `8d73a76`](https://github.com/popcat19/thorutil/actions/runs/48233173457). App/App and Home/Home covered by unit tests. |
| Stick RGB | ThorUtil controls use Odin's settings. | Controls installed. Hardware writes and reading saved values verified. Master-toggle round-trip and stock tile refresh still need a retest. |
| Trackpad | Route bottom touch to the top pointer. Uncover the pinned bottom keyboard without taking top focus. | Flat motion, multi-finger clicks, exit, transparent input, fractional scrolling, and keyboard handoff verified on the Thor. Standard-pointer clicks and pointer capture still need device checks. |
| Analog mode | Add a separate bottom touch mode after the pointer prototype. | A game receives stick axes without breaking physical controller input. |
| Display chrome | Trace the gesture pill and green outline independently. | Each can be hidden and restored without breaking navigation or IME placement. |
| Volume | Prove fine media steps with the stock maximum before adding any DSP boost. | Rocker, media slider, and route changes agree without increasing max loudness. |
| DSP | Prove ThorUtil alone can take control and apply the two preset layers. | Speaker and headphone responses match the intended layers after boot and standby. |
| Standby fan | Measure the stock handoff before changing it. | Any cooldown is bounded and never prevents suspend or changes lid-closed behavior. |

Keep AYN Dual Screen Assistant replacement undecided until the individual display and input features establish what ThorUtil needs to own. Do not require a new third-party app for the volume or DSP plan. Reuse the existing Auto Launch feature for app startup only; process liveness does not prove audio processing is active.

Volume probe: native 4-point speaker steps and stock panel visibility verified. On the next reboot, confirm the stock 15-step range returns. Slider range, route checks, and saved-level migration remain open.

Display chrome: the SystemUI radius overlay removed the pill while Back and swipe-up still worked in the device test. ThorUtil `1b14618` bundles the switch and controls the existing probe overlay. Turning it off restored the stock 2 dp resource. Visual restoration remains unverified: the bottom navigation window had no drawn surface during the off checks. Verify both displays, pinned IME, and sleep/reboot behavior. The ES-DE/SDL green border has a documented trigger; confirm whether it matches the outline on this device.

Standard-pointer clicks and stock RGB tile refresh still need device checks. Keep implementation commits and release notes on the app branch; keep this branch for concepts, decisions, and acceptance criteria.
