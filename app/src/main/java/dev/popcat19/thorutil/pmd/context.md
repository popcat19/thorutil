# Project Minimalist Design

- `PmdColor.kt` Purpose: Generate the live Base16 palette and Material theme colors.
- `PmdComponents.kt` Purpose: Provide the PMD theme, control sizing, bento surfaces and shared non-field components.
- `PmdDisplayScale.kt` Purpose: Apply PMD display scaling to native UI contexts.
- `PmdFonts.kt` Purpose: Provide Fredoka and Fira Code in Compose and native Views.
- `PmdPrompts.kt` Purpose: Render native View actions, controller prompts, and search shell state from PMD paint.
- `PmdQuickActions.kt` Purpose: Register settings shortcuts and render prompt chips.
- `PmdThemeCard.kt` Purpose: Expose theme preferences and display palette samples.
- `SettingsNav.kt` Purpose: Map settings identities and pane layouts to Stratified navigation.
- `settings-microns.kt` Purpose: Compose numbered headings, counts and disclosure states from shared PMD atoms.
- `settings-macros.kt` Purpose: Keep tab and column reveal in sync and limit inner focus to the open disclosure.
- `settings-frame.kt` Purpose: Host the PMD settings macros, independent scroll owners and contextual controller dock.
- `card-navigation.kt` Purpose: Bind the selected card's measured focus target to one scroll owner and one Select action.
- `pmd-action.kt` Purpose: Render ordinary, selected, and danger actions with the pinned PMD states.
- `pmd-atom-contract.kt` Purpose: Resolve native atom geometry and paint against the active PMD palette.
- `pmd-field.kt` Purpose: Paint the PMD field shell and placeholder and manage native editing.
- `slider-navigation.kt` Purpose: Keep one controller focus stop per paired slider and route its nested actions.
- `stratified.kt` Purpose: Interpret the pinned Stratified policy for Compose, Home and native lists.
