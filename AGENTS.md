# AGENTS.md — JarvisMobile

> **MANDATORY FIRST READ FOR ALL AGENTS (including Work & Codex):** [Jarvis Lab — foundational neural-link architecture](docs/architecture/JARVIS_LAB_FOUNDATIONAL_NEURAL_LINK_PRINCIPLES.md). Jarvis is **ONE interconnected AI agent**, not a command dictionary, a separate Cognitive Core AI, or a bolt-on model. Preserve addressable signals, ownership, feedback, inhibition, resources and verified Android authority. **Work/Codex must never be started or handed off from ChatGPT without explicit owner permission. No GitHub Actions.**

This file is the execution contract for coding agents working in this repository.

## Start here

1. Read `DEVELOPMENT_RULES.md`.
2. Read `PROJECT_STATE.json` and `CODEX_HANDOFF.md` for current project context.
3. Confirm the current branch and HEAD before editing.
4. Work on `feature/runtime-self-test` unless the user explicitly requests another branch.
5. Do not modify `main` or `stabilize/first-apk` as part of routine runtime stabilization.

## Current goal

Stabilize JarvisMobile on the real Android test device. Prioritize regressions, phone-wide lag/resource use, truthful action results, media/session behavior, auth refresh, and voice reliability before adding unrelated features.

## Required behavior

- Evidence before claims.
- Never equate an API/event dispatch with confirmed user-visible success.
- Preserve local safety/confirmation gates and OwnerGate.
- Do not weaken Android security restrictions to make tests pass.
- Do not commit credentials, tokens, signing material, or owner-binding secrets.
- Avoid broad architecture rewrites unless runtime/compiler evidence requires them.
- Keep changes focused and reviewable.

## Android environment

If Android SDK is not already available, prepare it with:

```bash
bash .devcontainer/setup-android.sh
```

Primary verification/build entry point:

```bash
bash scripts/build_runtime_self_test.sh
```

Also run, when applicable:

```bash
git diff --check
```

Do not report an APK as buildable until Gradle has actually succeeded in the current environment.

## Device-test handoff

When a change needs real-device validation, return a compact handoff containing:

- exact commit SHA;
- tests/validators actually run and their result;
- whether Gradle build actually succeeded;
- APK path and SHA-256 if an APK was actually produced;
- one minimal device test sequence;
- expected PASS condition and what evidence to capture on failure.

## Known runtime evidence

Recent device testing established that simple Android actions, alarms/timers/calendar, flashlight/volume, and active-session media play/pause can work. A cold request to play music in a named app exposed orchestration/truthfulness problems: opening the app or dispatching a media key is not sufficient proof that playback started. A real DNS failure resolving `api.openai.com` has also been observed and belongs to the later network-diagnostics stage rather than being mislabeled as an action-engine failure.

## Performance rule

Because the test device has shown severe lag after Jarvis activity, changes touching Accessibility, voice recognition, agent loops, screen capture, UI history, diagnostics, or foreground services must be reviewed for lifecycle leaks, repeated callbacks/retries, unbounded history/allocations, and work continuing after the relevant session stops.
