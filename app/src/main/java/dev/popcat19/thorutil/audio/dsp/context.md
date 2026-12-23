# DSP

Purpose: Manage data-only EQ presets and a conservative JamesDSP controller.

- `dsp-preset.kt`: Purpose: Provide the bundled Personal APO and validate and compile supported EQ text.
- `dsp-store.kt`: Purpose: Persist EQ settings, save live tuning and preserve pending edits on Undo.
- `dsp-effect.kt`: Purpose: Own the JamesDSP effect and serialize parameter commands.
- `dsp-controller.kt`: Purpose: Retune the global effect on live edits and release it on bypass.
- `dsp-card.kt`: Purpose: Tune sliders live after one session warning and stage EQ switches and presets.
- `dsp-tuning.kt`: Purpose: Calculate bounded route gains and identify compatible live updates.
- `speaker-bundle.kt`: Purpose: Validate and import data-only speaker bundles without changing output levels.
