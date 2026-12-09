# ThorUtil concepts

Purpose: Keep ThorUtil design notes and implementation plans in a Markdown-only branch, separate from the app and release history.

- [Delivery plan](delivery-plan.md): implementation order, dependencies, and device checks.
- [Dual-screen input and display](dual-screen-input.md): Home-safe Swap, Trackpad, Unexpected Keyboard, Analog mode, and display chrome.
- [Media volume and DSP](media-volume-and-dsp.md): fine rocker steps, preset layers, backend, and route checks.
- [Device controls](device-controls.md): stick RGB and bounded screen-off cooling.
- [Modules and data packs](modules-and-data-packs.md): typed module contracts, local import, and future pack updates.

## Work on the notes

The `concepts` branch is an orphan and is not meant to merge into `main`. Use a sibling worktree so app edits can stay dirty without blocking notes.

```sh
# Run once from an existing ThorUtil clone that does not have the worktree yet.
git fetch origin
git worktree add --track -b concepts ../thorutil-concepts origin/concepts
```

If a local `concepts` branch already exists and has no worktree, use `git worktree add ../thorutil-concepts concepts` instead. After setup, commit and push from `../thorutil-concepts`. Only Markdown belongs in this tree. Keep private presets, captures, and scratch notes in Syncthing; track references at the format level here.

## Device builds

For ThorUtil updates on this Thor, build the tested app commit in a detached worktree on `nixos0` over LAN with its existing release signing config. If `nixos0` is unreachable, use the GitHub CI artifact for the same commit. Either way, verify the APK checksum and match its signer to the installed APK before updating in place with `su` and `pm install -r`.
