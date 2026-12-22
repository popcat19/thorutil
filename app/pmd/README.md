# PMD atom contract

ThorUtil projects the atoms it uses from canonical Project Minimalist Design [`0c1ea3627e3b7ad46443de8b9ec586e4747a6c86`](https://dawn.wine/popcat19/project-minimalist-design/commit/0c1ea3627e3b7ad46443de8b9ec586e4747a6c86). `pmd-components.json` is ThorUtil’s schema 2 projection. `pmd-components.sha256` pins its bytes.

The extractor reads PMD’s schema 1 `dist/pmd-components.json`. It checks the component contract, numeric tokens and playground atom CSS against their generators. `doc/components.md`, `doc/effects.md`, and `doc/spacing.md` describe the geometry, surface hierarchy, and touch targets.

Regenerate and verify from a clean checkout at the intended revision.

```sh
bun app/pmd/project-atoms.ts /path/to/project-minimalist-design
bun app/pmd/project-atoms.ts /path/to/project-minimalist-design --check
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Gradle verifies the digest and generates Kotlin from tracked files. `gradle/stratified.gradle` projects `stratified.version` 1 and `rail.navigation` into `stratified-policy.kt` alongside the atom tokens. The extractor also pins `stratified-navigation.json` and `stratified-scroll.json` in `app/src/test/resources`. JVM tests use those upstream cases and the pinned rail table offline.

## Settings hierarchy

The projector uses the pinned [Electron ruler](https://dawn.wine/popcat19/project-minimalist-design/src/commit/0c1ea3627e3b7ad46443de8b9ec586e4747a6c86/doc/electrons.md) at a one-pixel quantum. Gradle verifies the ranks and emits measured values as `PmdSettingsMeasures`. These values are logical dp (sp for labels), never snapped device pixels. The asymmetric widths are ThorUtil policy from PMD's bento guidance. Below 600dp, subtract two 8dp floor insets once. At 600–959dp, medium and wide share 360dp. At 960dp, they split to 344dp and 408dp. Narrow columns stay at 296dp above compact.

Compose atoms supply the controls. `settings-microns.kt` combines them into headings and disclosures. `settings-macros.kt` owns tabs, columns and focus groups. `settings-frame.kt` hosts those groups and the dock. The Android adapter in `settings-screen.kt` supplies summaries, shortcuts and live bodies. Features supply body content only, with the shared heading taken from the summary. Display numbers follow the filtered registry order and never identify saved settings.

The projection includes `interactionRow`, `glyphPress` and `stratified.controls`. Up and Down move to the first enabled control in the adjacent rendered row. Left and Right stay in that row. Editors and open sliders handle their own directions first. The controller test dispatches Android key events through Settings and verifies focus, activation and the held Test badge. ThorUtil dims sibling cards to 72% while a card is open, a local override of PMD's opaque default.

## Stratified mapping

| Surface | Shared navigation | Native responsibility |
| --- | --- | --- |
| Settings | Filtered panes and cards, enter, activate, Back, dock, paired sliders, measured card and focus reveal | Compose finds enabled controls and keeps text input, standalone number steps and touch editing. Controller Back at the root is consumed; Android Back exits. |
| Home and Secondary Home | Same cards, directions, repeat, activation and dock policy, linear lists and scroll targets | Host selects initial favorites, preserves app/task identity, handles incomplete grid rows, media, launching and display routing. Open, Restore and Trigger identify the actual action. The clock is passive. |
| Home search and menus | Modal and editor Back, menu selection, linear movement and focus reveal | Menu, keyboard and query take precedence over closing the card. EditText owns typing. Select stays unbound at Home root for the mouse shortcut. |
| Recents | List and tab stepping, binding glyphs, activation, focused row reveal and Back | The overlay has no card grid. Confirmation, keyboard and query precede dismissal. Task locks, volume modifier, horizontal stick filtering and session ownership stay local. |
| Settings dialogs | Modal dismissal, quick prompts and nested editor Back | Android owns the dialog focus window. Explicit confirm, cancel and app-specific labels remain local. |

Calibration, pattern display, HID keyboard, capture consent, trackpad overlays and the Wayland companion have no Stratified card hierarchy. They keep native input. Analog hat priority, stick release hysteresis, system shortcuts, animation and display scaling are Android adapters. Manual scrolling never changes the active scope.
