# PMD atom contract

ThorUtil projects the atoms it uses from canonical Project Minimalist Design [`ecfb0171c3dba144b8bd3c347d04425e3ff8f884`](https://dawn.wine/popcat19/project-minimalist-design/commit/ecfb0171c3dba144b8bd3c347d04425e3ff8f884). `pmd-components.json` is ThorUtil’s schema 2 projection. `pmd-components.sha256` pins its bytes.

The extractor reads PMD’s schema 1 `dist/pmd-components.json`. It checks the component contract, numeric tokens and playground atom CSS against their generators. `doc/components.md`, `doc/effects.md`, and `doc/spacing.md` describe the geometry, surface hierarchy, and touch targets.

Regenerate and verify from a clean checkout at the intended revision.

```sh
bun app/pmd/project-atoms.ts /path/to/project-minimalist-design
bun app/pmd/project-atoms.ts /path/to/project-minimalist-design --check
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Gradle verifies the digest and generates Kotlin using only files tracked in ThorUtil. The native bindings resolve Base16 roles against the live palette. Modal pickers retain their existing presentation and use the shared action paint for their options.
