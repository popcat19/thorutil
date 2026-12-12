# Trackpad

- `absolute-aim-map.kt` Purpose: Size the bottom touch regions and map rotated aim input to the top display.
- `aim-geometry.kt` Purpose: Store aim regions and rotation for preferences, config export, and Undo.
- `absolute-aim-view.kt` Purpose: Render the playfield and send aim-only touch positions.
- `aim-keys.kt` Purpose: Select tap and controller button outputs and track overlapping key holds.
- `aim-tap-view.kt` Purpose: Capture independent tap contacts below the aim square.
- `flat-cursor-position.kt` Purpose: Store and clamp relative and absolute pointer positions.
- `flat-trackpad-cursor.kt` Purpose: Draw the flat pointer without taking focus or touch.
- `FlatMouseProcess.java` Purpose: Send top-screen mouse and keyboard events and combine aim and tap contacts into one touchscreen stream.
- `trackpad-card.kt` Purpose: Configure and start relative Trackpad or Absolute aim from Controls.
- `trackpad-gesture.kt` Purpose: Interpret finger movement, taps, and two-finger wheel motion.
- `trackpad-mirror.kt` Purpose: Run the consent flow and capture the top display for Absolute aim.
- `trackpad-session.kt` Purpose: Own Trackpad input, overlay, mirror, and pointer helper lifecycles.
- `trackpad-surface.kt` Purpose: Attach the split or full-screen bottom touch surface without taking keyboard focus.
- `trackpad-tap.kt` Purpose: Distinguish multi-finger clicks and exit gestures from motion and cancelled touches.
- `trackpad-touch-view.kt` Purpose: Turn bottom-screen touch into relative movement, scrolling, and clicks.
