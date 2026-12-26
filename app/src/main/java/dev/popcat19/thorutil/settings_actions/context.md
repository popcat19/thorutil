# Settings actions

One place per feature to save a choice and apply it. Cards, closed-card buttons, tiles and config import call these instead of repeating the steps.

- `effects.kt` Purpose: Run a setting's slow work in order, then report back on the main thread.
- `display-actions.kt` Purpose: Save rotation and PiP choices and apply them for every caller.
- `sound-actions.kt` Purpose: Save volume choices and apply them for every caller.
- `controls-actions.kt` Purpose: Save keyboard pin, mouse and AYN choices and apply them for every caller.
- `performance-actions.kt` Purpose: Save fan and performance choices and apply them for every caller.
- `apps-actions.kt` Purpose: Save Home, Recents and background app choices and apply them for every caller.
- `import-effects.kt` Purpose: Bring running features in line with a restored config.
