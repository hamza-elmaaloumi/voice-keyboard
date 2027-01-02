---
name: voice-keyboard-ci
description: Build and debug the full offline APK of rustemar/voice-keyboard via GitHub Actions without installing local Android/JDK tools.
---

## Rules
- Always run `source ./env.sh` from `Voicekeyboard/` so `gh` uses `./.tools/bin/gh` and `./.tools/gh-config`.
- Never install Android Studio, JDK, Gradle, SDK, NDK, or global packages on the Mac.
- Verify the workflow builds the **FULL offline APK** (with TinyASR + the 128 shared dependency files from the `alpha.3` archive), NOT the server-only dev APK.
- Never commit API keys, personal info, APKs, logs, or screenshots into `./voice-keyboard/`.

## Build Loop Discipline
1. **Batch clean edits** before pushing — each Android cloud build takes ~3–10 minutes.
2. Push to the user's fork and watch with `gh run list --limit 3` / `gh run watch <run-id> --exit-status`.
3. On failure, pull exact errors first: `gh run view <run-id> --log-failed | tail -n 150`. Fix the actual root cause (do NOT blindly re-run).
4. On success, download the APK strictly into `./artifacts/`: `gh run download <run-id> -D ./artifacts/run-<run-id>`.
5. Record the artifact path and commit SHA concisely before moving to `adb` verification.
