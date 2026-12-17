# Upper AMOLED correction

- `calibration-activity.kt` hosts lower controls and brightness settings.
- `calibration-session.kt` serializes SDM writers and supplies the heartbeat.
- `pattern-activity.kt` provides the upper gray pattern task.
- `gamma-profile.kt` validates JSON and computes the two-point fade.
- `profile-controller.kt` applies the enabled profile outside preview.
- `profile-store.kt` stores saved profiles and the active selection separately.
- `profile-controls.kt` edits profile names in a PMD field, selects and transfers profiles.
