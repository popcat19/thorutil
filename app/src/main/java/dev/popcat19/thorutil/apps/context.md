# Apps

Shared app and task data. Home, Recents, AYN combos and app volume use this folder and never import each other for it.

- `app-catalog.kt` Purpose: Discover, cache, match, and launch apps.
- `app-library.kt` Purpose: Persist favorites, tags, and local launch history.
- `app-usage.kt` Purpose: Rank apps from local and Android usage data.
- `app-actions.kt` Purpose: Run app info, uninstall and favorite actions.
- `app-tasks.kt` Purpose: Query running tasks and open, move or close them.
- `match-highlight.kt` Purpose: Mark matched characters in an app or task label.
- `other-ime.kt` Purpose: Dismiss a keyboard owned by the other display.
