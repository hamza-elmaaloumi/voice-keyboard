# Fork Handoff — Offline External Dictation for Voice Keyboard

Snapshot: 2027-01-02. Fork: `hamza-elmaaloumi/voice-keyboard` (branch `main`, app code at `8fb88a1`). Upstream: `rustemar/voice-keyboard` (base `e92fa4a`, "Prepare version 2.4.3"). App version `2.4.3`, versionCode `106`.

This document lets a future agent continue from this fork without re-reading the old chat. Agent workflow skills are preserved in [`.opencode/skills/`](.opencode/skills/).

---

## 1. Goal & summary

Make external Android dictation requests (`android.speech.action.RECOGNIZE_SPEECH`, e.g. Microsoft SwiftKey's toolbar mic) work with Voice Keyboard's **on-device TinyASR** engine. Nothing is uploaded when in on-device/local mode, there is no network fallback, and server mode keeps its previous behaviour.

What this fork adds on top of upstream `e92fa4a`:

- **On-device routing for external requests** — `RecognitionAccess` can return `AllowedLocal(route)`; `RecognitionService`/`RecognitionActivity` accept local routes and pin/re-check the selected model. Server mode still requires its key/profile; local mode never touches the server client.
- **Live RTL-friendly preview** — the external dictation UI shows a live TinyASR draft (`WindowRecognitionDraft`, `RecognitionDraftController`) inside a compact or keyboard-slot-sized panel. Arabic/Hebrew direction uses `textDirection="anyRtl"` on status + draft text.
- **Manual stop, 10-minute cap** — external requests record until the user taps **Stop**, with a 10-minute capture ceiling, instead of auto-stopping on silence or after a short initial pause (`automaticStop = false`).
- **Keyboard-slot-sized focusable sheet (Round 3 fallback)** — bottom-anchored sheet sized from the real IME height saved per keyboard (`ImeHeightTracker`; measured SwiftKey fallback `464.7dp` = `1278px` on the test phone), no dim scrim/slide animation, full width, flush to the bottom, Stop/Cancel anchored at the bottom, RTL scrollable draft area. Stays focusable so Back and result delivery work.
- **Optional IME-swap trampoline (Round 4)** — when the gate matrix passes (fresh launch, local mode, local route selected, mic granted, disclosure accepted, `WRITE_SECURE_SETTINGS` granted, Voice Keyboard IME enabled, request valid, no active session), a transparent `RecognitionActivity` trampoline finishes immediately and swaps to Voice Keyboard's own IME. `DictationInputMethod` shows a forced dictation panel in the caller keyboard's exact height, runs the existing local pipeline with live preview + raw transcript, inserts the text once, then restores the previous keyboard. Every ineligible request (including missing `WRITE_SECURE_SETTINGS`, already-default Voice Keyboard without a live service listener, non-local/server mode, rotation/recreate, etc.) automatically uses the Round 3 sheet.

---

## 2. Round-by-round history & key decisions

### Baseline
- `e92fa4a` Prepare version 2.4.3 (upstream). `RecognitionActivity` only accepted server mode, so in on-device mode external callers were rejected with a server-only gate.

### Round 1 — Core offline external dictation (`7eee0e6`, `15bebf4`, `93bba94`)
- `7eee0e6` **Enable offline on-device external dictation and fork build**
  - `RecognitionAccess`: added `AllowedLocal(route)`, denied `LOCAL_MODEL` / `PROFILE` / `DISCLOSURE` / `DISABLED`, pinned `RequestContext` (server prefs vs local route) and `WindowRecognitionProfiles` registry.
  - `RecognitionLocal.kt`: local-only `SpeechToTextClient` around `OnDeviceSpeech` + `WindowRecognitionDraft` `StateFlow`.
  - `DictationRecognitionService`: local branch records 16 kHz WAV, uses `OnDeviceSpeech` only (`beginEarly` for live draft), re-checks pinned local route before transcribing, cancels when dictation mode changes; server branch unchanged.
  - `RecognitionActivity`, `AdvancedSettingsActivity`, `SettingsSearch`: allow "Let apps start dictation" in on-device mode, show local hints/missing-model errors, keep upload opt-in server-only, accept `EXTRA_PREFER_OFFLINE` locally and reject it in server mode.
  - `SpeechToTextClient`: local endpoint `device:whisper` is "configured" without an API key.
  - Added `.github/workflows/fork-offline.yml` and guarded `.github/workflows/build.yml` with `if: github.repository == 'rustemar/voice-keyboard'` so upstream F-Droid signing doesn't turn fork pushes red.
  - Tests: `RecognitionAccessTest`, new `RecognitionLocalTest`, `RecognitionSessionTest`.
- `15bebf4` **Use Maven Central mirror for CI dependency downloads** — GitHub shared runners hit Maven Central rate limits; added `https://maven-central.storage-download.googleapis.com/maven2/` to `settings.gradle.kts` and fork workflow. Fork-only infrastructure, not part of the upstream PR.
- `93bba94` **Fix local mode helper and suspend microphone check** — compile/helper fixes after first CI run (`RecognitionAccess.localMode()`, suspend `MicrophoneGate`/access check in `RecognitionActivity`).
- Passed: fork CI full offline build; on-device Arabic TinyASR external request from a safe test field.

### Round 2 — Compact live-preview sheet (`9f01cbc`)
- **Show external dictation as compact sheet with live preview**
  - Turned `RecognitionActivity` into a bottom sheet over the caller (theme `Theme.VoiceKeyboard.Sheet`, transparent root).
  - Added `RecognitionSheetState.kt` (phases `IDLE/CHECKING/RECORDING/TRANSCRIBING/CONSENT/ERROR/REJECTED`, primary controls `START/CHECKING/STOP/TRANSCRIBING/HIDDEN`, `RecognitionDraftBuffer`, `recognitionResultPayload`), `RecognitionDraftController.kt`, and `RecognitionSheetStateTest`.
  - `OnDeviceSpeech.beginEarly(route, preview)` gained the `preview` flag (forces TinyASR live draft for external windows even if the keyboard live-preview preference is off); `LocalPreviewApp.kt` and `DictationRecognitionService` updated.
  - Resources: `activity_recognition.xml` sheet, colors/drawables for the sheet and draft.
- Passed on device with SwiftKey mic on the test box. (Superseded visually by Round 3 but the sheet logic remains the automatic fallback.)

### Round 3 — Match the external panel to the keyboard slot (`c732e39`)
- **Match external dictation panel to the keyboard slot** (CI green `53182755048`; APK `VoiceKeyboard-2.4.3-c732e39`).
  - Added `core/ui/ImeHeightTracker.kt`: `RecognitionSheetMetrics` pure sizing (`FALLBACK_HEIGHT_DP = 464.7f`, `MAX_DISPLAY_FRACTION = 0.65f`, min `160dp`) + `ImeHeightTracker` persisted per-IME height (`Settings.Secure.DEFAULT_INPUT_METHOD` key) and decor-view insets observer registered from `DictationApp`.
  - Removed the dim scrim and slide animation (`windowIsTranslucent` + window animations disabled); panel is full width, bottom flush, rounded top corners only, `anyRtl` draft, Stop/Cancel anchored bottom, preview fills remaining height and scrolls.
  - Removed the interim `RecognitionSheetLayout.kt`; added `RecognitionSheetMetricsTest`.
  - `RecognitionActivity` now re-resolves height from observed/saved/fallback height on insets and rotation; clamps to display.
- **Rejected experiment — `FLAG_NOT_FOCUSABLE`:** tested on HyperOS with a throwaway activity. It kept SwiftKey alive underneath and taps still worked, but `mCurrentFocus` stayed `null`, Back was dropped (`onBackPressed` never ran), and HyperOS can raise a `no-focused-window` ANR. Decision: the sheet/panel stays focusable so Back/result delivery stay reliable; visual shift is handled with sizing/theme instead.

### Round 4 — Forced dictation inside Voice Keyboard's own IME slot (`09a687f`, `631ac71`, `d28c532`)
- `09a687f` **Run external dictation in Voice Keyboard's IME slot** (CI green `53210230595`; APK `d28c532`).
  - `ExternalDictationTrampoline.kt`: pure `route()` gate matrix → `SHEET` or `IME_SLOT`. `IME_SLOT` requires: fresh launch (`savedInstanceState == null`), recognition enabled, local mode, local route selected, allowed in window, mic granted, disclosure accepted, valid request, no active session, `WRITE_SECURE_SETTINGS` granted, own IME enabled; if Voice Keyboard is already the selected IME, `ExternalDictationSession.hasListener` must be true.
  - `RecognitionActivity`: trampoline branch arms the session (capturing caller keyboard height from `ImeHeightTracker.resolveHeightPx` while still selected), switches IME, calls `finishWithoutTransition()` so no sheet is drawn; otherwise Round 3 sheet unchanged. `trampolinePending` suppresses auto-start in `onResume` until the async 2s mic-disclosure read completes.
  - `ExternalDictation.kt`: state rules (`ARMED → ACTIVE → RECORDING → TRANSCRIBING → RESTORING → ENDED`), 8s arm timeout, 10s active/start timeout, restore helper (`switchInputMethod(previousImeId)` + verified `Settings.Secure.DEFAULT_INPUT_METHOD` fallback), process-wide `ExternalDictationSession` bridge with listeners.
  - `DictationInputMethod.kt` (+721 lines): forced session lifecycle, `onEvaluateInputViewShown()` returns `true` while a forced session is active (fixes the `show_ime_with_hard_keyboard=0` quirk where the IME panel would otherwise stay hidden), `ForcedDictationPanel`, capture start retries every 150 ms while loading, `enableSilenceAutoStop = false`, `preview = true`, raw transcript, `localEditingGrant = false`, single insertion, restore after 150 ms delivery delay / 900 ms failure display, Cancel/Back handling, `onDestroy` pending-restore fallback, recovery to normal keyboard if restore verification fails twice.
  - `ForcedDictationPanel.kt` + `ime_external_dictation.xml` (+ `bg_ime_external_button.xml`): dark full-height panel replacing the keyboard; status, timer, "Live preview" box (`anyRtl`), "Stop & Transcribe", "Cancel"; Stop disabled until capture starts, Cancel stays enabled.
  - `InputOrchestrator.kt`: `beginCapture(enableSilenceAutoStop = false)`, 10-minute local limit, speech-probability endpointer. `ProcessingQueue.kt`: external work IDs/callbacks for empty/failure delivery.
  - Manifest: adds opt-in `WRITE_SECURE_SETTINGS` (`tools:ignore="ProtectedPermissions"`), `RecognitionActivity` theme/soft-input style.
  - Tests: `ExternalDictationRulesTest`, `ProcessingQueueExternalCallbacksTest`, `ExternalDictationTrampolineTest`.
- `631ac71` **Fix ExternalDictation compile errors** — CI compile fixes.
- `d28c532` **Avoid self-referencing timeout initializer** — fixed a Kotlin initialization-order compile/runtime hazard in `ExternalDictation.kt`.
- On-device verification (d28c532): SwiftKey mic → forced panel at full SwiftKey height, RTL and live preview; 99 s of silence stayed recording until manual Stop; Stop → Transcribing → failure message → restored SwiftKey; sheet fallback verified by revoking `WRITE_SECURE_SETTINGS`.
- Measured handoff on the test phone (HyperOS): mic tap → forced panel `AudioRecord start`/surface shown ≈ **1.7–2.2 s total**; a frame captured during the swap shows the host app at full height with **no keyboard/panel for ≈1 s** (`r4_fix_swap_2.png`). The trampoline activity itself is transparent and never flashes the Round 3 sheet; the visible effect is an OS-level empty keyboard gap between two separate IME processes, not a trampoline UI flash.

### Bug fix — Keep recording until manual Stop (`7402034`, `8fb88a1`)
- Symptom: on the sheet/service path, dictation stopped <1 s after speech ended and began transcribing. Root cause: `RecognitionSession` default `Limits(maximumCaptureMs = 45_000, noSpeechTimeoutMs = 5_000, completeSilenceMs = 1_200, maximumRequestMs = 45_000)` + `AmplitudeEndpointer` auto-stop (still used for non-window service callers).
- `7402034` **Keep external dictation recording until Stop**
  - `RecognitionSession.Limits.automaticStop: Boolean = true`.
  - `AmplitudeEndpointer.action()`: still returns `STOP` at `maximumCaptureMs`; when `!automaticStop` returns `WAIT` before any silence/no-speech checks. Added tests in `RecognitionSessionTest.kt` and `PcmAmplitudeWindowTest.kt`.
  - `DictationRecognitionService`: when `windowProfile != null` (all external window sessions, local or server route) use `Limits(maximumCaptureMs = 10 min, maximumRequestMs = 10 min, automaticStop = false)` matching `OnDeviceSpeech.MAX_SECONDS`. `maximumRequestMs` wraps only post-Stop finalize + transcribe.
  - CI run `53212767388` failed on the new `PcmAmplitudeWindowTest` expectation (`assertFalse` on `endpointer.amplitude(800, 100)`; it should be `assertTrue` because amplitude returns true when speech starts).
- `8fb88a1` **Fix manual-stop endpointer test expectation** — CI run `53213517390` green (debug + release unit tests, lint, release APK). APK `VoiceKeyboard-2.4.3-8fb88a1`.
- On-device verification on `8fb88a1`:
  - Sheet fallback (revoked `WRITE_SECURE_SETTINGS`, then re-granted): 63 s of continuous silence stayed "Recording…" (AudioRecord active 23:30:39 → 23:31:42) with **no** 5 s speech timeout / 1.2 s post-speech auto-stop; manual Stop → Transcribing → "No speech detected. Try speaking louder." → Cancel returned to `LocalSetupActivity`, field unchanged, SwiftKey visible.
  - Forced IME path: 27.2 s speech → manual Stop → 5.4 s transcribe → single Arabic insertion into the empty `LocalSetupActivity` field → auto-restore to SwiftKey. Another run recorded >59 s with live preview and no auto-stop.
  - Concurrent physical phone use was observed during testing (Notes/WhatsApp/Telegram opened by touch events and speech). No private chats were opened or viewed by the agent; screenshots showing private apps were deleted; the 23:33 forced session ended when the phone was switched to another app/process restarted, leaving SwiftKey as default.
  - Final state restored on device: default IME SwiftKey, `show_ime_with_hard_keyboard 0`, `screen_off_timeout 600000`, `WRITE_SECURE_SETTINGS granted=true`, crash buffer empty.

---

## 3. Architecture & touched files map

### Request paths
1. External app launches `RecognitionActivity` with `ACTION_RECOGNIZE_SPEECH` (SwiftKey mic goes through `com.swiftkey.voice.VoiceInputHelperActivity` first).
2. **Trampoline eligible** → `RecognitionActivity` arms `ExternalDictationSession`, switches default IME to `com.tyraen.voicekeyboard/.feature.ime.DictationInputMethod`, finishes without transition. `DictationInputMethod` shows `ForcedDictationPanel`, records locally via `InputOrchestrator`/`ProcessingQueue`, inserts raw transcript once, restores previous IME (Settings fallback verified after 500 ms).
3. **Otherwise** → Round 3 focusable sheet in `RecognitionActivity`, which binds `SpeechRecognizer` to `DictationRecognitionService` (local route with `OnDeviceSpeech`/TinyASR, or server route if in server mode). Any external window request uses manual-stop limits and 10-minute ceiling.

### App files changed/added (all under `app/`)
| File | Role |
| --- | --- |
| `src/main/AndroidManifest.xml` | Opt-in `WRITE_SECURE_SETTINGS`; `RecognitionActivity` sheet theme + `windowSoftInputMode=stateAlwaysHidden\|adjustNothing`. |
| `src/main/java/.../app/DictationApp.kt` | Registers `ImeHeightTracker.activityCallbacks()`. |
| `src/main/java/.../core/ui/ImeHeightTracker.kt` | `RecognitionSheetMetrics` pure height rules (`464.7dp` fallback, 65% clamp) + per-IME height persistence/insets observer. |
| `src/main/java/.../feature/recognition/RecognitionAccess.kt` | `AllowedLocal`, `Denied`, `RequestContext`, `WindowRecognitionProfiles`, `localMode()`/`serverMode()`. |
| `src/main/java/.../feature/recognition/RecognitionLocal.kt` | Local-only `SpeechToTextClient`; `WindowRecognitionDraft` `StateFlow`. |
| `src/main/java/.../feature/recognition/RecognitionDraftController.kt` | Live draft rendering helper. |
| `src/main/java/.../feature/recognition/RecognitionSheetState.kt` | Sheet phases/controls/buffer + result payload. |
| `src/main/java/.../feature/recognition/RecognitionActivity.kt` | Trampoline vs sheet routing, sizing, live preview, Stop/Cancel/Start, consent, local errors. |
| `src/main/java/.../feature/recognition/DictationRecognitionService.kt` | Local branch (TinyASR-only, pinned route recheck, `beginEarly`, draft), window manual-stop limits, cleanup. |
| `src/main/java/.../feature/recognition/RecognitionSession.kt` | `Limits.automaticStop`, default limits. |
| `src/main/java/.../feature/recognition/AmplitudeEndpointer.kt` | `WAIT` when `automaticStop=false` except capture ceiling. |
| `src/main/java/.../feature/recognition/ExternalDictationTrampoline.kt` | Pure gate matrix for `SHEET` vs `IME_SLOT`. |
| `src/main/java/.../feature/ime/ExternalDictation.kt` | Rules, timeouts, Settings restore helpers, `ExternalDictationSession`. |
| `src/main/java/.../feature/ime/ForcedDictationPanel.kt` | Forced panel controller (initial/capturing/transcribing/failed/draft/height). |
| `src/main/java/.../feature/ime/DictationInputMethod.kt` | Forced session lifecycle, IME swap/restore, `onEvaluateInputViewShown()`, cancel/back, retries. |
| `src/main/java/.../feature/ime/InputOrchestrator.kt` | `beginCapture(enableSilenceAutoStop=false)`, 10-min local limit, `SpeechProbabilityEndpointer`. |
| `src/main/java/.../feature/ime/ProcessingQueue.kt` | External callback/workId handling for empty/failure/success. |
| `src/main/java/.../feature/setup/AdvancedSettingsActivity.kt`, `SettingsSearch.kt`, `res/layout/activity_advanced_settings.xml` | Allow/describe external dictation in local mode; keep upload opt-in server-only. |
| `src/main/java/.../feature/transcription/OnDeviceSpeech.kt` | `beginEarly(route, preview)`; `MAX_SECONDS = 600`. |
| `src/main/java/.../feature/transcription/SpeechToTextClient.kt` | Local endpoint needs no API key. |
| `src/localPreview/java/.../local/LocalPreviewApp.kt` | Implements `beginEarly(route, preview)`; release includes `src/localPreview`. |
| `src/main/res/layout/activity_recognition.xml` | Bottom sheet UI (handle, status, draft, Stop/Cancel/advanced). |
| `src/main/res/layout/ime_external_dictation.xml` | Forced IME panel, RTL (`anyRtl`) on status + draft. |
| `src/main/res/values/themes.xml`, `values/colors_recognition_sheet.xml`, `res/color/recognition_*`, `res/drawable/bg_recognition_*`, `bg_ime_external_button.xml` | Theme + sheet/panel colors, backgrounds. |

### Unit tests added/updated
- `app/src/test/java/.../feature/recognition/RecognitionAccessTest.kt` (updated)
- `.../feature/recognition/RecognitionLocalTest.kt` (new)
- `.../feature/recognition/RecognitionSessionTest.kt` (updated; manual-stop limits + ceiling)
- `.../feature/recognition/RecognitionSheetStateTest.kt` (new)
- `.../feature/recognition/ExternalDictationTrampolineTest.kt` (new)
- `.../feature/audio/PcmAmplitudeWindowTest.kt` (updated; manual-stop endpointer)
- `.../feature/ime/ExternalDictationRulesTest.kt` (new)
- `.../feature/ime/ProcessingQueueExternalCallbacksTest.kt` (new)
- `.../core/ui/RecognitionSheetMetricsTest.kt` (new)

### Fork-only files (keep on fork `main`, exclude from upstream PR)
- `.github/workflows/fork-offline.yml` — full offline APK build/sign/verify on the fork.
- `.github/workflows/build.yml` — only the `if: github.repository == 'rustemar/voice-keyboard'` guard.
- `settings.gradle.kts` — Google Maven Central mirror (CI rate limits).
- `FORK_HANDOFF.md`, `.opencode/skills/`, and the fork note at the top of `README.md`.
- Note: `app/src/localPreview/.../LocalPreviewApp.kt` is **not** fork-only filler: it is required by the `OnDeviceSpeech.beginEarly(route, preview)` signature change because release builds compile `src/localPreview/java`.

---

## 4. Local-only orchestration & rebuild guide (no Android Studio/JDK on Mac)

Everything lives in the workspace root `Voicekeyboard/` (outside the git repo): `env.sh`, `.tools/`, `artifacts/`, `voice-keyboard/`. Never commit `.tools/`, `artifacts/`, APKs, screenshots, UI dumps, logs, keystores, or secrets into the repo.

### 4.1 `env.sh` (already present)
```bash
VK_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]:-$0}")" && pwd)"
export PATH="$VK_ROOT/.tools/bin:$VK_ROOT/.tools/platform-tools:$PATH"
export GH_CONFIG_DIR="$VK_ROOT/.tools/gh-config"
```
Always run `source ./env.sh` from `Voicekeyboard/` before `gh` or `adb`.

### 4.2 Recreate `.tools/` on a fresh Mac (standalone binaries, nothing global)
```bash
cd Voicekeyboard
mkdir -p .tools/bin .tools/gh-config
# GitHub CLI 2.108.0 (macOS arm64 used originally; amd64 has the same archive layout)
curl -fL -o /tmp/gh.zip https://github.com/cli/cli/releases/download/v2.108.0/gh_2.108.0_macOS_arm64.zip
unzip -q -o /tmp/gh.zip -d /tmp/gh-extract
cp /tmp/gh-extract/gh_2.108.0_macOS_arm64/bin/gh .tools/bin/gh && chmod +x .tools/bin/gh
# Android platform-tools 37.0.3
curl -fL -o /tmp/platform-tools.zip https://dl.google.com/android/repository/platform-tools-latest-darwin.zip
unzip -q -o /tmp/platform-tools.zip -d .tools/
source ./env.sh
gh --version   # gh version 2.108.0
adb version    # Android Debug Bridge 1.0.41 / 37.0.3
```
Authenticate `gh` into the local config dir using browser/device login (`gh auth login --hostname github.com --git-protocol ssh --web`) or a token via stdin (`gh auth login --with-token`); credentials stay in `.tools/gh-config/` and must never be copied into the repo. `origin` uses SSH (`git@github.com:hamza-elmaaloumi/voice-keyboard.git`); upstream is `https://github.com/rustemar/voice-keyboard.git`. Do **not** install Android Studio, JDK, Gradle, SDK/NDK, or global packages on the Mac; there is no local `kotlinc`/Gradle 8.5 build — only GitHub Actions.

### 4.3 Fork CI workflow (`.github/workflows/fork-offline.yml`)
Trigger: push to `origin main` or manual `workflow_dispatch`; job only runs when `github.repository == 'hamza-elmaaloumi/voice-keyboard'`; `ubuntu-24.04`, JDK 17, Gradle 8.5 wrapper, `compileSdk=34`, `minSdk=24`, `targetSdk=34`.
Steps:
1. Restore 128 shared dependency source files from the public **`VoiceKeyboard-2.0.0-alpha.3-source.zip`** bundle (`preview-2.0.0-alpha.3` release, `tools/sources/restore.py`; `tools/sources/bundles.tsv` + `tools/sources/files.tsv`, bundle sha256 `98a7ca084207298bfce7416b7f28ed455a25c889db40c4737b227dead3bf788e` — verification is handled by `tools/sources/restore.py`).
2. Build pinned ONNX Runtime reduced AAR from source (cached), install NDK `29.0.14206865`, run `prepareSpeechRuntime`, `buildSpeechRuntime -PspeechRuntimeJobs=3`.
3. Build ARM64 TinyASR and whisper.cpp (`tools/local-asr/tinyasr/build.sh`, `tools/local-asr/build.sh`, Rust 1.101.0), run `testDebugUnitTest`, Rust tests, `:app:testReleaseUnitTest`, `:app:lintRelease`.
4. Decode fork signing keystore from **GitHub Actions secrets** (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` — names only; values live in the fork repo's Actions secrets, never in files). Build `assembleRelease -PspeechRuntimeAar=...`.
5. Verify runtime/model in APK (`tools/verify_speech_apk.py --combined`), APK size ≤ 64 MiB, and fork signing certificate SHA-256:
   `928889e5408fb204b71f002ddc98700a0cbe8675c3c2e16d3b59618cbfeac8ce`
   (same package `com.tyraen.voicekeyboard`, different key from official upstream; hence first switch from the official APK needs a one-time uninstall with explicit user approval, after which `adb install -r` keeps app data/models).
6. Upload artifact `VoiceKeyboard-<versionName>-<7-char-sha>`; download into `./artifacts/` only:
   ```bash
   gh run list -R hamza-elmaaloumi/voice-keyboard --branch main --limit 3 \
     --json databaseId,status,conclusion,headSha --jq '.[] | [.databaseId,.status,.conclusion,.headSha[0:7]] | @tsv'
   gh run watch <in-progress-run-id> -R hamza-elmaaloumi/voice-keyboard --exit-status --interval 30
   gh run download <run-id> -R hamza-elmaaloumi/voice-keyboard -n VoiceKeyboard-2.4.3-<sha> \
     -D ./artifacts/download/r4/VoiceKeyboard-2.4.3-<sha>
   ```
   **CI quirk:** every push triggers two workflow runs — `Build & Release APK` is skipped by the repo guard and `Fork offline APK` runs. Watch the `in_progress` run, not the skipped one. On failure use `gh run view <id> -R hamza-elmaaloumi/voice-keyboard --log-failed`. Batch edits: each run takes ~5–10 min. `[skip ci]` in the commit message skips docs-only runs.

### 4.4 Install & device testing (adb)
```bash
source ./env.sh
adb devices -l
adb install -r ./artifacts/download/.../VoiceKeyboard.apk   # ALWAYS -r; never uninstall/clear production data
adb shell dumpsys package com.tyraen.voicekeyboard | grep -E "versionName=|versionCode=|WRITE_SECURE_SETTINGS: granted"
adb shell pm grant com.tyraen.voicekeyboard android.permission.WRITE_SECURE_SETTINGS   # re-run/verify after every install
```
- On Xiaomi HyperOS, granting a protected permission with `pm grant` requires **Developer options → USB debugging (Security settings)** to be enabled (and the RSA prompt accepted). Without it the grant fails; the app then falls back to the Round 3 sheet.
- Device used: Redmi Note 13, Android 15/arm64-v8a, 1080×2400, 440 dpi (density 2.75), SwiftKey `com.touchtype.swiftkey/com.touchtype.KeyboardService`, own IME `com.tyraen.voicekeyboard/.feature.ime.DictationInputMethod`. Do not record or commit phone serials.
- Test field: `com.tyraen.voicekeyboard/.local.LocalSetupActivity` (reach via `SetupActivity` → "On-device models"); its test `EditText` has `privateImeOptions=com.tyraen.voicekeyboard.quickStart`. With SwiftKey full keyboard the toolbar mic is ≈ `(690,1185)` and the forced panel Stop ≈ `(540,2022)`, Cancel ≈ `(540,2172)` (verify the current UI first; layouts change with scroll/RTL/height). Use `uiautomator dump`/`artifacts/ui.py` and screenshots saved under `./artifacts/`.
- HyperOS quirk: `show_ime_with_hard_keyboard=0` can stop IME input views from showing; the forced session overrides `onEvaluateInputViewShown()` to `true`. After tests restore:
  ```bash
  adb shell settings put secure show_ime_with_hard_keyboard 0
  adb shell settings put system screen_off_timeout 600000
  ```
  and restore the default IME to SwiftKey if the test changed it (`adb shell settings get secure default_input_method`). Clear the test field with Ctrl+A combo (`adb shell input keycombination 113 29`) + Delete (`adb shell input keyevent 67`) when focused, or select-all from the keyboard.
- To exercise the sheet fallback deliberately: `adb shell pm revoke com.tyraen.voicekeyboard android.permission.WRITE_SECURE_SETTINGS`, test, then `pm grant` again.

### 4.5 Syncing upstream later / regenerating the clean PR branch
```bash
git fetch upstream
git switch main
git merge upstream/main        # or rebase; keep fork-only files on main
git push origin main
# clean upstream-only feature branch (app/ only):
git switch -C feat/offline-external-dictation upstream/main
git checkout main -- app/
git commit -m "Support on-device TinyASR for external RECOGNIZE_SPEECH requests"
git push --force-with-lease origin feat/offline-external-dictation
```
If upstream changes conflict, resolve in the feature branch without pulling fork-only files (`.github/workflows/fork-offline.yml`, `build.yml` guard, `settings.gradle.kts` mirror, `FORK_HANDOFF.md`, `.opencode/`, README note). Re-run the fork workflow before updating the PR.

---

## 5. Hard privacy/safety rules

- **Never open, type in, capture, tap inside, or send messages in WhatsApp or any private chat/note during adb tests.** Test only on `LocalSetupActivity`'s blank field or a blank test note. Before any coordinate tap, check `topResumedActivity` and a screenshot; if the phone is being physically used or another app is foreground, stop and recover via explicit `am start -n com.tyraen.voicekeyboard/.feature.setup.SetupActivity` only when safe. Never tap blind in another app.
- **Never uninstall/clear `com.tyraen.voicekeyboard`** without explicit user approval (preserves downloaded Arabic TinyASR model and fork signing identity). Use `adb install -r` for every update.
- **Never commit** secrets, API keys, signing keystores, base64 keystore blobs, APKs, screenshots, UI dumps, logs, device serials/phone identifiers, or absolute home-directory paths. Keep build artifacts and test evidence in `./artifacts/` outside the repo.
- Preserve the RTL live draft: `ime_external_dictation.xml` and the sheet draft use `textDirection="anyRtl"`; keep it.
- Restore phone settings (`show_ime_with_hard_keyboard 0`, `screen_off_timeout 600000`, original default IME) before finishing a session.

---

## 6. Known limitations & open ideas

- **~1 s OS swap gap:** switching between two separate IME apps (SwiftKey → Voice Keyboard) removes SwiftKey and shows the host app at full height for roughly 1 s before the forced panel draws; measured total handoff ≈ 1.7–2.2 s. The trampoline activity itself is transparent and never draws a sheet, but the key-less gap is visible. Closing it would likely require platform support or a single-IME architecture, not a simple flag.
- **Manual grant:** `WRITE_SECURE_SETTINGS` is opt-in and cannot be requested via a runtime dialog; it must be granted via adb/device-owner provisioning. Without it, the sheet works fully (including live preview, manual stop, 10-min cap). After an uninstall/reinstall you must re-grant.
- **10-minute ceiling:** external dictation stops automatically only at the capture ceiling (same as Voice Keyboard's local limit); no silence/no-speech auto-stop on any external window path. Non-window service clients (direct `SpeechRecognizer` bindings without `WindowRecognitionProfiles`) keep the old auto-stop `Limits()` default.
- **Already-default / edge gates:** when Voice Keyboard is already the selected IME but `DictationInputMethod` service isn't alive, the trampoline falls back to the sheet; rotation/recreate and non-local/server requests also use the sheet.
- **Upstream PR scope:** the optional IME-swap trampoline (`WRITE_SECURE_SETTINGS`, `ExternalDictation*`, `ForcedDictationPanel`, `DictationInputMethod`/`InputOrchestrator`/`ProcessingQueue` changes) is separable from the core offline external dictation + live preview + manual-stop + sheet changes. If upstream asks, split into (a) core on-device `RECOGNIZE_SPEECH` + manual stop + live preview + sheet and (b) optional IME-slot swap.
- **Automated tests:** all unit tests passed in fork CI `53213517390` for `8fb88a1`; on-device checks need a real Android device with SwiftKey/TinyASR installed. No local Gradle/JDK build is available in this workspace.
