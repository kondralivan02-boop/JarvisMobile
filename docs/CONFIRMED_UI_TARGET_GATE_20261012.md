# JarvisLab confirmed UI target gate — 2026-10-12

Base: audit branch `bb0b13adce887dd1577887462b5392d617fdba6f`.
No changes to main, installed APK, OwnerGate, signing, Actions or "Клетка".

## Original defect

`ActionSafetyPolicy.confirmationText()` prompted for risky UI targets
(such as a delete/payment button), but `canDispatch()` at the final Android
dispatch checked only camera capture. A harmless button could change to
"Удалить аккаунт" after preflight and still pass the non-camera gate.

## Implemented in this isolated, unbuilt branch

- A `ConfirmationTicketGate.Ticket` stores the exact displayed
  `approvedConfirmationText` alongside action, cancellation epoch,
  one-use consumption and camera-specific authorization.
- `AgentRuntime.confirm()` forwards that text to
  `AgentOrchestrator.executeConfirmed()`, then to
  `ActionEngine.execute()`.
- The action engine checks the current Accessibility target with
  `ActionSafetyPolicy.canDispatch()`, including generic high-impact UI
  labels, not just camera shutters.
- ClickText, ClickViewId and Tap forward the approved prompt to the
  Accessibility or gesture pre-dispatch safety check. The second
  Accessibility check re-evaluates the selected live clickable ancestor.
- If the live risky prompt differs from the originally presented prompt,
  the action is blocked. A shutter-specific approval does not approve a
  newly observed generic dangerous button, and the inverse is also refused.
- An unconfirmed risky click/tap is denied even if the first preflight
  missed the target.

This does not change other typed action confirmations, OwnerGate,
or the existing cancellation epoch and one-use ticket semantics.

## Compatibility considerations

An Accessibility node's descriptor can vary between the planner preflight
and final selected clickable ancestor. A legitimate high-impact click may
now fail closed rather than execute. This is intentional pending device
verification; do not loosen the check merely to get a green success message.

The displayed risk prompt includes a bounded description; equal prompts
are not a cryptographic identity for arbitrary long/complex UI targets.
For higher assurance use a separate canonical target fingerprint stored
with the ticket, with independent live target validation. Do not claim
exactly-once/high-assurance semantic equivalence from this initial patch.

Coordinate taps remain non-atomic with Android UI updates: the selected
target can change between reading Accessibility and dispatching a gesture.
No code-only check removes that platform race entirely. Continue to
prefer semantic ClickViewId/ClickText over Tap for high-impact operations.

## New regression coverage

- `tests/kotlin/CameraObservedTapGateTest.kt`: unchanged shutter cases
  plus generic deletion/payment swap, incompatible camera/delete
  approvals, safe ordinary target and unknown target.
- `tests/kotlin/ConfirmationTicketGateTest.kt`: preserve exact approval
  text in the one-time ticket and reject target/privilege changes.
- `scripts/validate_live_ui_approval.py`: check forwarding through
  all layers.
- `scripts/validate_camera_flow.py`: update source contracts for new
  function signatures without dropping legacy camera safety checks.
- `scripts/build_lab.sh`: require new policy validator and targeted
  observed-tap JVM tests before Android packaging.

GitHub source inspection verified the key source propagation and build
script hook. **No Kotlin/JVM executions, complete Python validators,
Gradle compile, APK signing or device tests were performed in this
specific remediation session.** Do not call this build-verified.

## Device path when build environment is restored

Run `bash scripts/test_confirmation_ticket_gate.sh`,
`bash scripts/test_camera_observed_tap_gate.sh`,
`python3 scripts/validate_camera_flow.py`,
`python3 scripts/validate_live_ui_approval.py` and then
`bash scripts/build_lab.sh` with secure Lab owner binding and previous
signed APK for update signature comparison.

Check safe local flashlight/STOP first. For high-impact target tests,
use a dedicated simulated UI with safe, reversible buttons; NEVER test
real delete/payment/call flows. Verify both direct confirmation and
UI-change denial. Keep previous owner-bound Lab APK for rollback.
