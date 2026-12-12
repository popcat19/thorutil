# Trackpad

- `absolute-aim-map.kt` Purpose: Size the bottom touch regions and map rotated aim input to the top display.
- `aim-geometry.kt` Purpose: Store aim regions and rotation for preferences, config export, and Undo.
- `absolute-aim-view.kt` Purpose: Draw the rotated aim foreground and route touches against it.
- `aim-gyro.kt` Purpose: Convert gyroscope samples into relative aim movement while the overlay is attached.
- `aim-keys.kt` Purpose: Select tap and controller button outputs and track overlapping key holds.
- `aim-tap-contacts.kt` Purpose: Keep up to two tap contacts assigned to their output slots until release.
- `flat-cursor-position.kt` Purpose: Store and clamp relative and absolute pointer positions.
- `flat-trackpad-cursor.kt` Purpose: Draw the flat pointer without taking focus or touch.
- `FlatMouseProcess.java` Purpose: Send top-screen mouse and keyboard events and combine aim and tap contacts into one touchscreen stream.
- `trackpad-card.kt` Purpose: Configure and start relative Trackpad or Absolute aim from Controls.
- `trackpad-gesture.kt` Purpose: Interpret finger movement, taps, and two-finger wheel motion.
- `trackpad-mirror.kt` Purpose: Run the consent flow and capture the top display for Absolute aim.
- `trackpad-session.kt` Purpose: Own Trackpad input, overlay, mirror, and pointer helper lifecycles.
- `trackpad-surface.kt` Purpose: Attach the bottom-screen touch surface without taking keyboard focus.
- `trackpad-tap.kt` Purpose: Distinguish multi-finger clicks and exit gestures from motion and cancelled touches.
- `trackpad-touch-view.kt` Purpose: Turn bottom-screen touch into relative movement, scrolling, and clicks.
