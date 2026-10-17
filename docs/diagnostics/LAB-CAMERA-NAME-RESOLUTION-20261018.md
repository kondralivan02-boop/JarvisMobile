# Camera action diagnostics, 2026-10-18

Repository: `kondralivan02-boop/JarvisMobile`.
Isolated branch: `fix/lab-camera-diagnostics-20261018`.
Source baseline matching the reported APK revision:
`730000f0aad85d3c5062e679a04251d41528e645`.
At preflight the separate voice integration branch was still
`e44e228d7d7cfd9b7301bde09af31cc0547a1bc7`; it is not silently merged here.

## Device evidence and its limits

Owner reports good responsiveness on 730000f, but camera did not open and no
photo was taken. Available diagnostics: OwnerGate AUTHORIZED, Accessibility
connected, voice running, several CLOUD/RETURNED_UNVERIFIED tasks with
actions_total=0, one OpenAiHttpException. No command-to-task association or
exact spoken error is available. None of those task/exception records is
attributed to a camera command in this investigation. No device was controlled.

## Confirmed source defect and minimal repair

The real `ActionEngine.appNameMatches` rejects English `camera` against the
Russian launcher label `Камера`, Russian `камера` against `Camera`, and
`камеру` against `Камера`. In Lab, `canonicalAction(OpenApp)` resolves the
planner's app string through `resolvePackage` before dispatch. Without a match,
it throws `OPERATION_APP_AMBIGUOUS_OR_MISSING`; the orchestrator returns an
invalid-recipient preflight response before Android launch.

This exact matcher was compiled and executed before the repair: regression
failed at English camera plan versus Russian launcher label. This is a
reproduced source defect, **not proof of the A52 incident's root cause**.
The actual planner app argument and installed launcher catalogue remain unknown.

Repair: only in Lab, permit the exact requested names `camera`, `камера`,
`камеру` to match exact launcher labels `Camera` or `Камера`, ignoring case and
outer whitespace. No Samsung package is hardcoded. Existing exact package/label
preference and distinct-package ambiguity rejection remain in `resolvePackage`.
Stable app matching, OwnerGate, operation binding, dispatch authorization,
permissions, cancellation and shutter confirmation are unchanged.

## Inspected chain and actions_total=0

- `IntentClassifier`: the exact phrases `открой камеру`, `сделай фото`,
  `сфотографируй` classify as OPEN_APP, TAKE_PHOTO, TAKE_PHOTO respectively.
  Classification is not execution or authorization. LocalCommandRouter has no
  camera shortcut; these commands normally need the cloud route. Local-only
  voice mode can refuse unmatched commands by design; its actual phone setting
  is unknown and was not changed.
- `AgentOrchestrator`: parses `open_app`, canonicalizes its name, checks owner
  action eligibility and preflight, then dispatches through `ActionEngine` and
  AndroidOperationAuthority. `openApp` uses a launcher intent and revalidates
  authority immediately before `startActivity`. Acceptance of the launch is
  not proof the camera became foreground; later package observation is separate.
- Shutter presses are ClickText/ClickViewId/Tap actions. Capture intent checks,
  a separate shutter-specific confirmation, bound single-use tickets and fresh
  dispatch-time target inspection still apply. This repair never presses a shutter.
- `TaskEvidenceLedger.actions_total` is a count of recorded action outcomes,
  not the length of the model's actions array. An empty/missing actions array
  returns without dispatch; preflight refusal or a pending confirmation can
  also occur before the first receipt. Cancellation/early failures and unmatched
  task IDs likewise prevent inferring a camera launch from this count.
  A nonblank textual model reply can legitimately accompany zero actions.
  No cloud/parser/OpenAI behavior was modified.

## Actual checks

Host: Windows, downloaded portable JDK 17.0.20.1 (archive SHA-256 verified),
Kotlin 1.9.0, Bash and Python. These are host tests, not Android instrumentation.

- `scripts/test_camera_app_names.py`: **18/18 PASS** after the red reproduction.
  Compiles actual extracted matcher and resolver bodies plus production alias
  policy. Launcher-catalogue stubs cover translation, inflection, exact package,
  exact-label priority, duplicate components and ambiguous/missing apps. Does
  not run PackageManager or startActivity on Android.
- `scripts/test_intent_layer_jvm.sh`: **34/34 PASS**, including the three exact
  reported Russian phrases and existing screenshot/negation guards.
- `scripts/test_camera_observed_tap_gate.sh`: **7/7 PASS**.
- `scripts/validate_camera_flow.py`: static PASS and **61 camera JVM checks PASS**.
- Confirmation tickets **35/35 PASS**; Android authority host stubs **19 PASS**;
  operation preflight **21 PASS**; cloud no-action reply **10 PASS**;
  runtime pipeline host **28 PASS**; task evidence ledger and completion verifier PASS.
- All 32 source validators executed: **30 PASS, 2 baseline FAIL**.
  `validate_agent_truthfulness.py`: obsolete `plannedReply.ifBlank` expectation.
  `validate_ui_contract.py`: two obsolete literal expectations for readiness-aware
  UI wording/conditions. Relevant sources and these validators are unchanged
  from the baseline; their failures were also present before this camera repair.
  They were not bypassed or weakened in this branch.
- Independent review: no actionable findings; 18/18 host assertions and
  `git diff --check` PASS.

## Handoff

No APK built, installed, removed or replaced. No GitHub Actions. No changes to
main, NetworkClient, OwnerGate or OpenAI sources. Camera-specific regression
is now included in the existing Lab build's host preflight.

A new APK would be needed to exercise this source repair on the phone, but
none is provided or declared fixed on-device. A future build must resolve the
remaining verification gates, assemble/lint Lab and verify its signing identity
and SHA-256. Preserve the working 730000f APK. For subsequent device testing,
first confirm JarvisAccessibilityService enabled, OwnerGate authorization and
the exact installed build; test open-only separately from shutter confirmation.
