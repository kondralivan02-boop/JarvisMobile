# Э3 Handoff — G2-FIX2 (trusted path still HOLD)

**From:** `experiment/lab-cognitive-e3-1b-android-sampler-20261019`  
**Parent (Э3.1b PARTIAL):** `4d8ada8fff1f5c6c32ee46aa813ed3c01deba61b`  
**G2-FIX2 base (rechecked):** `1a5cdeab123a302722cd1a78eb4601126823b7c4`
**Status:** **Э3.1 HOLD** — private Android sampler + FIX for review G1–G5; **factEligible=false**.  
**DEVICE VERIFIED:** NO · **BUILT APK:** NO · **Э3.2+:** HOLD · **PR:** none

## Review defects closed

| ID | Defect | Fix |
|----|--------|-----|
| G1 | `callerSuppliedVolumeHint` skipped STALE_VOLUME / VOLUME_SOURCE_REPLACED | Removed `ignoreVolume`; volume checks always apply; flag only tightens (`CALLER_HINT_FORBIDS_DEVICE_CLAIM`) |
| G2 | Both public attach and runtime-owned lambda registration allowed spoofing | Attach stays forbidden; lambda registration removed. Context-only bind constructs a private final reader inside the port; no callback can enter the platform source. |
| G3 | No volume source provenance; platform silently overrode diagnostic | `VolumeSourceKind` in currency (`ANDROID_PLATFORM` / `DIAGNOSTIC` / `UNAVAILABLE`); kind change → `STALE_VOLUME_SOURCE_KIND` |
| G4 | Test hooks released `providerGate` mid-sample | Hooks removed from src/main; atomicity probe uses blocking provider + concurrent install → null (no mix) |
| G5 | AudioManager read under `providerGate` | Volume read outside gate; generation/identity re-checked after read |

## Contract (unchanged HOLD)

1. `factEligible` always false; JVM → `SYNTHETIC_DIAGNOSTIC`.
2. OFF by default; `androidDispatchCount=0`.
3. Cancel / stale / provider-replacement checks preserved.
4. Public foreign volume-reader attach closed; diagnostic `installVolumeFactsProvider` still labels `DIAGNOSTIC`.

## G2-FIX2 boundary

The previous G2 closure claim was incomplete: `registerRuntimeOwnedAndroidVolumeRead(lambda)` was publicly callable and could label synthetic values `ANDROID_PLATFORM`.

That method no longer exists. `CognitiveShadowPort.bindAndroidVolume(Context)` creates a private final `AndroidVolumeRead` containing the fixed AudioManager reads. `AndroidVolumeSampler` only delegates the bind. Kotlin `internal` is not used as a trust boundary. Invalid/missing platform reads are `UNAVAILABLE`; diagnostic providers remain `DIAGNOSTIC`. This boundary prevents callback injection through supported APIs; it does not claim protection against hostile reflection, modified bytecode, or a compromised Android framework.

The host suite compiles both files with test-only Android fixtures. Negative compiler probes (with friend access) reject old lambda registration, lambda bind, and private reader construction. Runtime probes cover invalid reads, generation preservation on failed bind, and detach during an out-of-gate platform read. Host results do not establish Android/device behavior.

## G2-FIX2 verification — 2026-10-19

- Regression on baseline: shadow suite 51 PASS / 1 FAIL; failure identifies the public `registerRuntimeOwnedAndroidVolumeRead(Function0)` method.
- Fixed shadow suite: 55 PASS / 0 FAIL / 0 inconclusive; 3 negative compiler probes PASS; dispatch=0. Platform provenance still produces synthetic observations with factEligible=false.
- 11 host scripts PASS: cognitive shadow runtime, agent runtime cancellation, runtime task flow, clarification meaning, voice clarification shadow, Android volume observation, Android torch observation, ownership bypass, isolated cycle, core runtime contract, task continuity.
- All 15 static validators listed in `scripts/build_lab.sh` PASS (Windows Python UTF-8 mode and Git/Bash PATH configured).
- `:app:compileLabKotlin` attempted through the repository Gradle wrapper with JDK 17.0.20.1. BLOCKED before source compilation: `com.android.application` 9.4.1 could not be resolved from Google, Maven Central or Gradle Plugin Portal. An initial wrapper launch used PATH Java 8; explicit JDK 17 removed that launcher blocker.
- Android SDK/platform tools were not found in the checked locations. No APK/AAB produced; no device test. GitHub Actions not invoked. Android compilation remains required in a prepared environment with the configured AGP and SDK.

## Independent Android compile gate — 2026-10-19 (Codex report)

- Source commit **`a3d5382b0fa04f9747f22d40bc3709910db620e5`** was checked in an isolated snapshot; working checkout and other branches were not switched.
- Reported command: `./gradlew :app:compileLabKotlin --console=plain --no-daemon`.
- **PASS reported by Codex**: exit code 0, `BUILD SUCCESSFUL in 39s`, 16 tasks; `AndroidVolumeSampler.class` in Lab output verified with `javap`.
- Owner environment variables were excluded; no source edits, APK, commit or Actions in this compile run.
- The earlier plugin-resolution BLOCKED entry above describes a *different environment/attempt*, not the final compile status.
- Evidence location from the Codex session: `/tmp/jarvis-sampler-a3d5382-compile.log` (environment-local, not a repository artifact). This handoff records the operator-provided result; it does not independently rerun Gradle.

## Lab volume-probe wiring checkpoint — 2026-10-19

**New commits on the E3.1b experiment branch:**
- `7bc6a1c0168d0a44631b1b6f6498e517316080e4`: add `app/src/lab/java/io/jarvis/mobile/lab/LabVolumeProbeActivity.kt`.
- `558d3f35f170bb56d0f90f71288c3bc3fb7269b9`: expose that Activity as a **separate launcher** in `app/src/lab/AndroidManifest.xml`.

**What the new code does:** explicit-button, read-only physical volume probe; binds `AndroidVolumeSampler` only during a one-shot worker-thread sample, reads `CognitiveShadowPort.sampleVolumeFacts()`, independently reads system `AudioManager` for a numerical comparison, and detaches in `finally` and `onStop`. The UI explicitly says that numerical equality **does not prove** provenance or fact eligibility. No ActionEngine, OwnerGate, trusted-path enablement, background agent, or device permission was added. Main voice UI remains `MainActivity`; its `VoiceController`/`VoiceForegroundService` already reference Android SpeechRecognizer and TextToSpeech. Voice **not device-verified for this SHA**.

**Validation actually performed in ChatGPT:**
- GitHub compared the previous HEAD `69b9ccee` with `558d3f35`: only two `app/src/lab/` files changed.
- 11 source-level assertions PASSED against the fetched GitHub files (manual button, worker, bind, detach in finally/onStop, isolation, manifest declaration, no action authority, no claimed trusted provenance).
- **NOT COMPILED**: no Android SDK or reachable private Git checkout in the current ChatGPT command environment (GitHub connector can read/write; `git ls-remote` DNS lookup failed). Do not interpret those static assertions as JVM/Android BUILD PASS. The latest **successful** `:app:compileLabKotlin` result belongs to `a3d5382`, before these two Lab UI commits.

**Next available build path:** in an **existing** authorized Android/Codex checkout (only on owner's explicit request), fetch latest E3.1b HEAD including this handoff, verify clean tree and owner-secret isolation, run static/JVM contracts and `bash scripts/build_lab.sh`. Require actual APK, `apksigner` PASS, package `io.jarvis.mobile.lab`, SHA-256, and installer signing continuity before asking the owner to install. No Actions, no new Work/Codex chat, no owner-bound build without separate owner authorization. This checkpoint is **SOURCE-ONLY**, not a delivered APK.

**Device sequence after a real build:** use the normal Lab launcher to test mic, STT and TTS; use the *separate* "Jarvis Lab — громкость" launcher, tap "Прочитать текущую громкость", change hardware volume, repeat, and capture the exact bind/read/detach report. Observe foreground/background, STOP/cancellation and resource state. Re-enable `JarvisAccessibilityService` after install if later checking observed-screen actions. E3.2/trusted path/CELL remain HOLD/OFF.

## Portable D-drive SDK installer — 2026-10-19 (source implemented; runtime unverified)

Owner requested a practical **Windows portable Android build kit** with download locations and commands. Implemented on the existing E3.1b experiment branch, **no new Work/Codex session**:

- `scripts/portable_lab_windows.ps1`: `Check`, `InstallSdk`, `Build`. Windows PowerShell 5.1; explicit D: root/workspace; SDK, Gradle cache, temp and user-home redirected to D:, without GitHub Actions. `InstallSdk` checks Google's Windows command-line-tools `15859902` ZIP against official SHA-256 before extraction, then prompts for Android license acceptance and installs required Android 37.0 / Build Tools 36.0.0 / platform-tools. JDK 17 must be unpacked separately.
- `docs/PORTABLE_LAB_BUILD_RU.md`: exact Russian end-user steps, official download sources and D: paths, prerequisites, commands and error interpretation.
- `Build` requires an exact HEAD and unchanged experiment branch/clean Git status; refuses Gradle owner hashes in environment/properties; runs existing Lab validators, voice cancellation and available host JVM suites; calls only `gradlew.bat :app:assembleLab`, checks `apksigner` and `io.jarvis.mobile.lab`, hashes versioned APK in `D:\JarvisBuild\artifacts`, refuses to overwrite differing prior artifacts or allow a mismatched old Lab signer.
- **CHECKED:** repo source changes exist as GitHub commits; source-level static audit performed. **NOT VERIFIED:** no Windows PowerShell 5.1 environment was available here, so the script has **not been executed on Windows**; no SDK download, Gradle build, APK or device install has run. Portable kit is not a verified APK distribution and not a fully offline Android SDK cache.
- The source-based Kotlin compile PASS remains on prior G2 SHA `a3d5382`; it does not transfer to the latest script/UI HEAD. E3.2 trusted path remains HOLD, factEligible=false, dispatch=0; CELL OFF.
- **NEXT ACTION:** owner downloads official ZIP and JDK 17 to D:, uses the one-page guide and runs `-Mode InstallSdk` / `-Mode Check`; then the exact latest HEAD `-Mode Build`. On failure, obtain raw PowerShell error/output without secrets and fix source script in the same experiment branch. Do not ask the owner to upload secrets or use a system drive. The owner has a limited weekly model budget, so avoid duplicated agent sessions.

## Next milestone: Jarvis Lab APK + Samsung device gate (owner requested 2026-10-19)

**Goal:** produce a real, independently installable **Jarvis Lab** integration APK (`io.jarvis.mobile.lab`) and test actual Android volume sampling and voice input/output on Samsung Galaxy A52 / Android 14. This is NOT permission to activate E3.2, CELL memory, or trusted actions.

**Confirmed in source:** `app/build.gradle.kts` defines a separate `lab` variant and `scripts/build_lab.sh` runs validators/JVM suites, `:app:assembleLab`, APK signature and package-ID verification. Lab has `prepareHearingModels`, a Lab-only speech AAR and assets directory; therefore **voice model weights are not optional if the selected local speech path depends on them**. This has not been verified as a complete runtime voice pipeline for this SHA. A Kotlin compile PASS does not prove that an APK was assembled or speech worked.

**Required execution sequence for next engineer:**

1. Read `AGENTS.md`, `DEVELOPMENT_RULES.md`, `PROJECT_STATE.json`, `CODEX_HANDOFF.md`, this handoff, and the latest commit. Verify current branch, HEAD, `git status`, existing worktrees, and other agents' changes. Never overwrite others' work. Work in a clean isolated snapshot/worktree of the chosen SHA.
2. Inspect actual Lab manifest, launcher, `AndroidVolumeSampler` call sites, voice service/recognizer/TTS wiring, and `scripts/prepare_hearing_models.py`. **Do not assume** the sampler is bound at runtime or that voice works just because the source set compiled. Identify the minimal safe integration changes, if any, and test them before making claims. Keep experimental functions isolated and OFF by default.
3. Prepare Android SDK/JDK in an already available build environment; do not start Work or new agent chats without the owner's **explicit permission**. Never run GitHub Actions. Never disclose owner hashes, signing secrets, or credentials. For enrollment-only testing leave Lab owner hashes unset; do not attempt an owner-bound APK without explicit authorization and both hashes present.
4. Run applicable validators and JVM regression suites, `git diff --check`, then `bash scripts/build_lab.sh` in a clean checkout (or the equivalent validated `:app:assembleLab` plus package/signature checks). Record exact SHA, command, exit code, artifact path, APK SHA-256, package ID and signer only if **actually produced**. Preserve the existing Lab signing identity on upgrades; use `JARVIS_LAB_PREVIOUS_APK` / `scripts/verify_lab_update.sh` where applicable. Do not overwrite the stable Jarvis installation.
5. Only after a real APK exists, install on Samsung Galaxy A52 with owner cooperation. Confirm microphone permission, start/stop, Russian speech recognition, TTS playback, no TTS self-listening, `ERROR_NO_MATCH`/cancel/retry handling, repeated start/stop and resource usage. Check sampler bind/unbind, actual `AudioManager` volume/current max, source provenance, unavailable/invalid reads, and lifecycle across background/foreground or process restart. Capture logcat/self-test evidence and distinguish observed results from dispatched events.
6. Before any Accessibility-dependent runtime check, explicitly ask owner to enable/re-enable `JarvisAccessibilityService` after install/update and confirm Self-Test state. Do not treat `NOT_CONFIGURED` as a runtime PASS.
7. Keep `factEligible=false`, `androidDispatchCount=0` for the cognitive shadow, trusted path HOLD, E3.2 HOLD, and CELL OFF. Do not alter `main`, PR #32, OwnerGate, ActionEngine or owner-bound configuration as part of this gate. Do not conflate host JVM, Android compilation, APK assembly and device verification.

**Current status:** G2-FIX2 committed; host checks PASS **per Astra report**; Lab Kotlin compilation PASS **per Codex report**; APK **NOT BUILT for this SHA**; Samsung device test **NOT RUN**; full voice integration **NOT VERIFIED**.

## Owner workflow instruction for all next agents

- The owner's `понял`, `окей`, `го`, or equivalent acknowledgment means **continue the agreed task**, not stop at a ceremonial status summary. Continue until a verified result or a concrete blocker, without asking for redundant authorization for routine in-chat work.
- Do not autonomously open Work, Codex, other agent sessions, or spawn subagents. The owner has explicitly objected to additional chats and their cost/performance impact. Use the existing chat/tools first; if external execution is necessary, state the exact blocker and wait for explicit permission.
- Keep responses short and evidence-based; the owner's weekly model budget was **19% remaining on 2026-10-19**, reset expected **2026-10-24**. Avoid unnecessary audits, repeated reports, or duplicated runs.
- For code changes, distinguish **committed**, **actually tested**, **actually built**, and **unverified**. No assumed build, device access, or memory-based authority.

## What next (execution authorized only within the above safety gates)

1. Verify Lab voice and sampler integration from source; identify missing wiring without inventing features.
2. Produce and verify a safe Lab APK in an available environment, with explicit owner permission before any new agent session.
3. Run Samsung device gate with the owner. Trusted path / E3.2 remain HOLD unless separately authorized.
