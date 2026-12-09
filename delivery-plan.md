# Delivery plan

Purpose: Sequence independent ThorUtil changes and define the proof needed before expanding them.

## Roadmap

```mermaid
flowchart TD
    swap["Verified: Home-safe Swap"] --> rgb["Next: verify Odin stick RGB controls"]
    rgb --> rgb_ui["Add ThorUtil RGB controls"]
    rgb_ui --> trackpad["Prototype trackpad and keyboard toggle"]
    trackpad --> analog["Prototype Analog mode"]
    trackpad --> dsa["Deferred: review DSA replacement"]
    chrome["Trace gesture pill and green outline owners"] --> hide["Test reversible display chrome controls"]
    hide --> dsa
    volume["Prove 4-point rocker steps at stock 100%"] --> boost["Optional: test 150% boost with limiter"]
    dsp["Prove JamesDSP takeover and preset routing"] --> boost
    dsp --> packs["Ship local data pack import and rollback"]
    packs --> updates["Later: check for pack updates"]
    fan["Measure stock screen-off fan behavior"] --> cooldown["Test bounded cooldown when hot"]
```

Swap → RGB → Trackpad is the planned order. Display chrome, audio, and fan checks can run independently.

## Acceptance checks

| Slice | Change | Proof |
| --- | --- | --- |
| Home-safe Swap | Select visible apps only and leave the source on Home when moving one app. | Verified both App/Home directions on the Thor with [CI build `8d73a76`](https://github.com/popcat19/thorutil/actions/runs/48233173457). App/App and Home/Home covered by unit tests. |
| Stick RGB | Use Odin controls before adding ThorUtil settings UI. | Toggle and per-stick config stay in sync with the stock tile and settings. |
| Trackpad | Prototype mouse events, bottom IME toggle, and modifier latches. | Figma pointer and typing workflows work without losing top-app focus. |
| Analog mode | Add a separate bottom touch mode after the pointer prototype. | A game receives stick axes without breaking physical controller input. |
| Display chrome | Trace the gesture pill and green outline independently. | Each can be hidden and restored without breaking navigation or IME placement. |
| Volume | Prove fine media steps with the stock maximum before adding any DSP boost. | Rocker, media slider, and route changes agree without increasing max loudness. |
| DSP | Prove ThorUtil alone can take control and apply the two preset layers. | Speaker and headphone responses match the intended layers after boot and standby. |
| Standby fan | Measure the stock handoff before changing it. | Any cooldown is bounded and never prevents suspend or changes lid-closed behavior. |

Keep AYN Dual Screen Assistant replacement undecided until the individual display and input features establish what ThorUtil needs to own. Do not require a new third-party app for the volume or DSP plan. Reuse the existing Auto Launch feature for app startup only; process liveness does not prove audio processing is active.

Next: verify that writing the Odin stick RGB keys updates the hardware and agrees with the stock LED tile before building UI. Keep implementation commits and release notes on the app branch; keep this branch for concepts, decisions, and acceptance criteria.
