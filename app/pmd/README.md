# PMD atom contract

ThorUtil projects the atoms it uses from canonical Project Minimalist Design [`v0.17.0`](https://dawn.wine/popcat19/project-minimalist-design/releases/tag/v0.17.0) at `5daef71b518526522ba733c8fe6ec75227ddbc01`. `pmd-components.json` is ThorUtil’s schema 2 projection. `pmd-components.sha256` pins its bytes.

The extractor reads `src/ts/pmd/atom-specs.ts` and its action, checkbox, dropdown, field, rail, and token modules. It checks the generated playground atom CSS against `dist/atom-tokens.css` and reads the playground CSS rules for transient states, choice height, and placeholder paint. `doc/components.md`, `doc/effects.md`, and `doc/spacing.md` describe the geometry, surface hierarchy, and touch targets.

Regenerate and verify from a clean checkout at the intended revision.

```sh
bun app/pmd/project-atoms.ts /path/to/project-minimalist-design
bun app/pmd/project-atoms.ts /path/to/project-minimalist-design --check
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Gradle verifies the digest and generates Kotlin using only files tracked in ThorUtil. The native bindings resolve Base16 roles against the live palette. Modal pickers retain their existing presentation and use the shared action paint for their options.
