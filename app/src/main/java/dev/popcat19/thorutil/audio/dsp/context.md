# DSP

Purpose: Manage data-only EQ presets and a conservative JamesDSP controller.

- `dsp-preset.kt`: Purpose: Validate and compile supported APO bell and GraphicEQ text.
- `dsp-store.kt`: Purpose: Persist imported presets and independent enable preferences.
- `dsp-effect.kt`: Purpose: Own the JamesDSP effect and serialize parameter commands.
- `dsp-controller.kt`: Purpose: Manage effect ownership and route-specific application off the UI thread.
- `dsp-card.kt`: Purpose: Import presets and display DSP switches and status.
- `dsp-transition.kt`: Purpose: Preserve media mute state during effect changes and calculate bounded tuning.
