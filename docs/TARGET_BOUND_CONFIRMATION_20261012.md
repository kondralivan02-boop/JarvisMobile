# JarvisLab consent-to-target hardening — 2026-10-12

## Branch scope

Branch: `fix/confirm-target-bind-20261012`, based on audit checkpoint
`bb0b13adce887dd1577887462b5392d617fdba6f`.
No main/stable APK changes, no GitHub Actions, no PR merging, no OwnerGate weakening.
The earlier audit fixes (neutral voice notification content and honest local-only
task telemetry) are inherited.

## Root cause and reproduced case

`ActionSafetyPolicy.confirmationText()` demanded explicit consent when a risky
Accessibility target was observed, but `canDispatch()` initially guarded
camera shutter only. A harmless-looking ClickViewId/Tap could turn into
"Удалить аккаунт" or "Оплатить" by dispatch time and still be clicked.

Additional edge case: the warning exposes only the first 180 characters of
the observed target, so two different long target descriptions can generate
the same consent warning.

## Implementation

- Dispatch now checks the **current** target's entire required confirmation,
  not just whether a camera-specific Boolean was granted.
- Confirmations to dangerous calls, notification deletion, raw horizontal
  gestures and semantic/coordinate UI targets are rechecked in ActionEngine.
- The pending one-use ConfirmationTicketGate ticket retains the approved
  warning and SHA-256 of the **full** observed UI target for Tap, ClickText and
  ClickViewId. No raw target is written to new durable storage.
- ActionEngine.confirmationRequest() captures warning and digest in a single
  observation; AgentOrchestrator.Outcome forwards both to MainActivity and
  VoiceForegroundService. AgentRuntime.confirm forwards ticket metadata to
  the guarded executor.
- At the last Accessibility ACTION_CLICK dispatch, the currently selected
  view's descriptor must match the approved digest, and any newly introduced
  risky ancestor/camera label is blocked. Coordinate gestures re-observe
  before dispatch as well.
- Missing, mismatched or stale metadata fails closed for approved UI targets.
  Existing single-use and cancellation-epoch checks are retained.
- Unconfirmed low-risk local actions such as flashlight and Home are not
  forced through a consent dialog. Camera approvals do not authorize payment
  or deletion.

## Evidence actually executed

- Exact GitHub-matching blob IDs used for ActionSafetyPolicy.kt and
  ConfirmationTicketGate.kt: the local files' git hash-object results match.
- Kotlin/JVM 27/27 full-target digest/camera/risk regression tests PASS,
  including two different descriptions sharing identical first 180 chars.
  The test file in GitHub matches the executed local test byte-for-byte.
- Kotlin/JVM 21/21 older one-use confirmation/cancellation checks PASS.
- The two suites were repeated 20 times each: 40/40 JVM invocations PASS,
  with 21 + 27 checks per iteration.
- 17/17 static integration/wiring checks against GitHub sources PASS.
- Updated the required static camera/confirmation/security/Lab validators
  to use new function signatures without removing the safety assertions.
- Hooked new `scripts/validate_target_binding_integration.py` and
  `scripts/test_target_binding_regression.sh` into `scripts/build_lab.sh`.

These are host JVM and source-structure results only. The complete Android
Gradle build/lint, APK signing and device behavior are **NOT VERIFIED** for this
branch. Do not claim this fix has been installed. Source validators updated
in GitHub have not all been executed in the full repository/Android environment.

## Residual security and UX limitations

- Android's AccessibilityNodeInfo can become stale at any time; even a
  near-dispatch re-check cannot make the target observation and Android
  performAction atomic. A stale node, identical accessible labels from
  distinct app contexts, or unlabelled actions can still create ambiguity.
- Long or dynamically re-rendered target descriptions may yield conservative
  false negatives, requiring a fresh approval. This is safer than guessing.
- The heuristic high-impact terms list is not a complete catalog of all
  dangerous UI behavior.
- No Android build and no physical A52 risky-click test has run.
- The app's last device-proven hearing APK remains 2731cb8.

## Next stage

1. In an authorized Codex/Android SDK environment: checkout branch HEAD,
   inspect git status and run `bash scripts/test_target_binding_regression.sh`,
   `python3 scripts/validate_target_binding_integration.py`,
   `python3 scripts/validate_camera_flow.py`,
   `python3 scripts/validate_confirmation_lifecycle.py`,
   `python3 scripts/validate_security_contract.py`,
   and `python3 scripts/validate_lab_integration.py`.
2. Run complete `bash scripts/build_lab.sh` with owner-bound configuration
   available through protected build secrets, not chat.
3. Verify signing continuity, application ID io.jarvis.mobile.lab and SHA-256.
4. Test on physical A52 with Accessibility re-enabled, camera/safe dialogs,
   rejection of changed dangerous targets and existing local hearing.
   Never perform real payments/deletes during this test; use mock UI labels.
5. Preserve previous known-good APK as rollback; no merge to main until
   build and device tests complete.
