# DSP

Purpose: Manage data-only EQ presets and a conservative JamesDSP controller.

- `dsp-preset.kt`: Purpose: Provide the bundled Personal APO and validate and compile supported EQ text.
- `dsp-store.kt`: Purpose: Persist imported presets and independent enable preferences.
- `dsp-effect.kt`: Purpose: Own the JamesDSP effect and serialize parameter commands.
- `dsp-controller.kt`: Purpose: Manage effect ownership and route-specific application off the UI thread.
- `dsp-card.kt`: Purpose: Stage bundled or imported presets and display DSP switches and status.
- `dsp-tuning.kt`: Purpose: Calculate bounded gain, bass taper, quiet bass lift and in-place parameter compatibility.
- `speaker-bundle.kt`: Purpose: Validate the speaker seed and import/export data-only speaker bundles.
