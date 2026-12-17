# Feature assembly

- `assembly.kt` Purpose: Assemble trusted source modules once, independently of activities and services.
- `native-workers.kt` Purpose: Bind native worker controls and batch their PID checks in one privileged call.
- `runtime-modules.kt` Purpose: Bind process, boot and service events to Android feature implementations.
- `settings-host.kt` Purpose: Bind a settings feature to a single screen lifetime.
- `shell-modules.kt` Purpose: Bind shell providers lazily so headless app startup does not create views.
- `shell-ports.kt` Purpose: Share input ownership and shell operations without coupling UI implementations.
- `input-owners.kt` Purpose: Preserve key ownership across input receivers and overlay replacements.
