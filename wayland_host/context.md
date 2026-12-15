# Thor Wayland companion

- `AndroidManifest.xml` declares the permission-free Android display.
- `ThorDisplay.java` presents the Wayland guest and lower-screen trackpad.
- `PadEditor.java` serves the current Android IME without a local text field.
- `WaylandKeys.java` translates IME text and shortcuts into Wayland keyboard events.
- `test/WaylandKeysTest.java` checks text and modifier sequences on the JVM.
- `build.sh` builds the locally signed ARM64 companion with pinned Trierarch libraries.
