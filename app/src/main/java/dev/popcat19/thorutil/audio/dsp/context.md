# DSP

Purpose: Manage data-only EQ presets and a conservative JamesDSP controller.

- `dsp-preset.kt`: Purpose: Provide the bundled Personal APO and validate and compile supported EQ text.
- `dsp-store.kt`: Purpose: Persist staged EQ settings and independent, opt-in output levels.
- `dsp-effect.kt`: Purpose: Own the JamesDSP effect and serialize parameter commands.
- `dsp-controller.kt`: Purpose: Own the global effect only while the active media route needs processing.
- `dsp-card.kt`: Purpose: Stage DSP levels, EQ tuning and preset edits for explicit Apply or Undo.
- `dsp-tuning.kt`: Purpose: Calculate route-specific boost, EQ headroom and volume-dependent bass limits.
- `speaker-bundle.kt`: Purpose: Validate and import data-only speaker bundles without changing output levels.
