# Delivery plan

Purpose: Sequence independent ThorUtil changes and define the proof needed before expanding them.

| Slice | Change | Proof |
| --- | --- | --- |
| Home-safe Swap | Fix task selection before adding new display modes. | Both App/Home directions leave the vacated screen on Home. App/App and Home/Home still work. |
| Stick RGB | Use Odin controls before adding ThorUtil settings UI. | Toggle and per-stick config stay in sync with the stock tile and settings. |
| Trackpad | Prototype mouse events, bottom IME toggle, and modifier latches. | Figma pointer and typing workflows work without losing top-app focus. |
| Analog mode | Add a separate bottom touch mode after the pointer prototype. | A game receives stick axes without breaking physical controller input. |
| Display chrome | Trace the gesture pill and green outline independently. | Each can be hidden and restored without breaking navigation or IME placement. |
| Volume | Prove fine media steps with the stock maximum before adding any DSP boost. | Rocker, media slider, and route changes agree without increasing max loudness. |
| DSP | Prove ThorUtil alone can take control and apply the two preset layers. | Speaker and headphone responses match the intended layers after boot and standby. |
| Standby fan | Measure the stock handoff before changing it. | Any cooldown is bounded and never prevents suspend or changes lid-closed behavior. |

Keep AYN Dual Screen Assistant replacement undecided until the individual display and input features establish what ThorUtil needs to own. Do not require a new third-party app for the volume or DSP plan. Reuse the existing Auto Launch feature for app startup only; process liveness does not prove audio processing is active.

Start with Home-safe Swap. Keep implementation commits and release notes on the app branch; keep this branch for concepts, decisions, and acceptance criteria.
