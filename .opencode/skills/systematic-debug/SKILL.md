---
name: systematic-debug
description: Root-cause debugging discipline for Android Kotlin/Java code, Gradle CI failures, and offline speech routing bugs.
---

## Protocol (No Shotgun Edits)
1. **Evidence first:** Read the exact failing code path, CI compiler error (`--log-failed`), `adb logcat` stack trace, or UI dump BEFORE editing any file.
2. **Trace end-to-end:** Map the full path (caller intent → gate/UI toggle → recording → offline TinyASR engine → result `Intent` back to calling app) and confirm zero accidental server/network fallback in on-device mode.
3. **One root-cause hypothesis:** State the exact cause in 1–2 sentences and explain why the minimal edit fixes it without breaking existing keyboard or offline privacy behavior.
4. **Minimal change + check:** Add or update focused unit tests for routing logic whenever possible; avoid sweeping refactors of unrelated files.
5. **Re-verify:** After CI rebuild and `adb install -r`, confirm the original symptom is gone and no new crash appeared in `logcat -b crash`.
