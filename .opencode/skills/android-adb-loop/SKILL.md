---
name: android-adb-loop
description: Install APKs, inspect UI, capture screenshots, and read crash logs on the connected Redmi Note 13 (Xiaomi HyperOS) via local adb.
---

## Rules
- Always run `source ./env.sh` from `Voicekeyboard/` so `adb` uses `./.tools/platform-tools/adb`.
- First install replacing the official `Voice Keyboard` (different signing key) requires the user's **one-time** approval before `adb uninstall`.
- Every subsequent update MUST use `adb install -r <apk>` so the downloaded Arabic TinyASR model stays intact.
- **Privacy boundary:** Never open, type in, capture, or send messages in WhatsApp or any private chat. Test ONLY against a safe blank input box (e.g., Voice Keyboard's own test box or a blank note).
- Save all screenshots, XML dumps, and logs inside `./artifacts/`.

## Verification Steps
1. Check device: `adb devices -l` (verify state is `device`, not `unauthorized`).
2. Install APK: `adb install -r <apk-path>`.
3. Clear old logs: `adb logcat -c`.
4. Trigger/exercise the flow:
   - Launch app or `adb shell am start -a android.speech.action.RECOGNIZE_SPEECH` (note component/behavior cleanly).
   - Dump UI hierarchy: `adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml ./artifacts/ui.xml`.
   - Capture screenshot: `adb exec-out screencap -p > ./artifacts/screen.png`.
5. Check crashes & errors: `adb logcat -d -b crash` and filtered `adb logcat -d *:E | tail -n 120`.
6. Xiaomi HyperOS quirk: note if HyperOS kills services or blocks restricted permissions; do not mistake OS-killed background state for a code bug without checking `logcat` / `dumpsys`.
