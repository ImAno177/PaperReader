---
name: device
description: Use the app on an Android emulator as a real reader would, with scripts/ui.py (boot headless, tap by label, type, scroll, screenshot). Use for a manual device check, a screenshot, reproducing a UI bug, or "test it like a real user".
---

# Device

Follow the device rules in [AGENTS.md](../../../AGENTS.md#local-environment) and the
[device checks](../../../docs/TESTING.md#device-and-screenshot-checks).

- Use only an emulator this session owns: set `ANDROID_SERIAL`, and agree on serials with any other agent on the machine.
- `python .claude/skills/device/scripts/ui.py -h` lists the commands. Run `screen` before tapping a screen you have not seen.
- Build the library through the app's own screens with real papers, never with fixtures or adb writes.
- A partial `tap` takes the first match: `tap Search` hits the Library search icon, and `=Library` also matches the More header.
  Pass an index from `screen`, such as `tap =Library 2`.
- BACK at the Library root exits the app.
- uiautomator lags the reader WebView. Judge reader content from a screenshot.
- Report the AVD, API level, screen size, and exact actions.
