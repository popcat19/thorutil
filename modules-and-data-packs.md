# Modules and data packs

Purpose: Keep ThorUtil extensible with a small validated data contract before adding any plugin runtime.

Gritforge's `src/modules/voice-module.ts` describes typed params by module ID and kind. `src/modules/builtin-voices.ts` registers built-ins; `studio/modules-spec.md` makes UI a consumer of the contract. Borrow that separation: resolve and validate plans without Android UI, then send them to a built-in Android adapter. Avoid adding extension points before a second real use needs them.

## First contract

`audio-dsp` is a built-in module. It owns route detection, effect attachment, and application of validated settings. Imported audio packs describe values and compatible routes, not behavior. Start with a stable pack ID, kind, schema version, and payload. Preview changes, report unsupported settings, validate numeric ranges, and allow rollback or disable before touching device state. Reject external code, commands, raw native libraries, and LiveProg scripts. Settings UI uses the same typed contract as the importer.

Prove local import with a JamesDSP speaker preset and an APO export, each independently toggleable. Test unsupported input and save/restore without a device, then test the adapter on the Thor. Do not require a general-purpose plugin runtime to ship these two packs.

## Later

An Obtainium-style source can check for versioned pack updates after import and rollback work. Review the diff before applying changes and retain the previous known-good pack. Executable extensions are outside this plan and would need their own trust and permissions design. Decide on any further module kinds only when a second ThorUtil feature needs the contract.
