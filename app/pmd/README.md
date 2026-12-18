# PMD atom contract

ThorUtil projects the atoms it uses from canonical Project Minimalist Design [`5bce9d10ffc0fe03fe7ecffcc32358b458718dd5`](https://dawn.wine/popcat19/project-minimalist-design/commit/5bce9d10ffc0fe03fe7ecffcc32358b458718dd5). `pmd-components.json` is ThorUtil’s schema 2 projection. `pmd-components.sha256` pins its bytes.

The extractor reads PMD’s schema 1 `dist/pmd-components.json`. It checks the component contract, numeric tokens and playground atom CSS against their generators. `doc/components.md`, `doc/effects.md`, and `doc/spacing.md` describe the geometry, surface hierarchy, and touch targets.

Regenerate and verify from a clean checkout at the intended revision.

```sh
bun app/pmd/project-atoms.ts /path/to/project-minimalist-design
bun app/pmd/project-atoms.ts /path/to/project-minimalist-design --check
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Gradle verifies the digest and generates Kotlin using only files tracked in ThorUtil. The native bindings resolve Base16 roles against the live palette. JVM tests compare paired slider behavior to all `rail.navigation` transitions in the same pinned projection. Modal pickers retain their existing presentation and use the shared action paint for their options.
