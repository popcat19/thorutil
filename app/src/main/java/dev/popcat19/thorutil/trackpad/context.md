# Trackpad

- `absolute-aim-map.kt` Purpose: Map an aspect-fit touch area to the top display and track the aiming finger.
- `absolute-aim-view.kt` Purpose: Draw the aiming area and send aim-only touch positions.
- `flat-cursor-position.kt` Purpose: Store and clamp relative and absolute pointer positions.
- `flat-trackpad-cursor.kt` Purpose: Draw the flat pointer without taking focus or touch.
- `FlatMouseProcess.java` Purpose: Run the root input helper for top-display mouse events.
- `trackpad-card.kt` Purpose: Start or stop Trackpad and configure starting opacity and the AYN shortcut.
- `trackpad-gesture.kt` Purpose: Interpret finger movement, taps, and two-finger wheel motion.
- `trackpad-session.kt` Purpose: Own the bottom overlay controls, keyboard handoff, and pointer process lifecycle.
- `trackpad-tap.kt` Purpose: Distinguish multi-finger clicks from motion and cancelled touches.
