# Operation-bound authority gate (Lab)

Base: fcc84539962de853f3dbd4995503312182ed284e, branch
feature/lab-master-foundation-20261016. No merge, biometric integration or APK
publication. Issue #21 API read returned Forbidden in this environment; this
implementation follows the explicit user request and master handoff, not an
assertion that the issue or its comments were read or closed.

## Implemented boundary

Extend ConfirmationTicketGate, not a second confirmation database. Ticket ID,
monotonic two-minute expiry and cancellation epoch remain. An accepted ticket
is no longer an execution permit: the final native executor consumes the exact
original object once against its immutable OperationBinding. Substitution burns
the approval. A copied, unaccepted, unbound, expired, cancelled or superseded
ticket cannot authorize Lab execution.

Binding contains the canonical typed action and arguments, current authorized
owner/session digest, live target/window fingerprint, permission snapshot,
revocation revision and resolved call/SMS handler. Contacts resolve before the
prompt, into a concrete number; dispatch never resolves that contact again.
Ambiguous app aliases fail closed. Call/SMS intents are explicitly pinned to
the bound handler. SMS canonicalization matches the existing 4000-char limit.
Phone syntax rejects USSD and executable suffixes instead of silently filtering.
Prompt creation is bracketed by matching snapshots so a changed target cannot
be bound to an earlier prompt. Prompt arguments are no longer appended to the
planner result log.

UI and voice retain the ticket through worker handoff. ActionEngine's Lab path
rechecks actual OwnerGate, scope, expiry/epoch and context; caller-supplied
camera booleans are ignored. Native dispatch is private. Its one-operation,
thread-local lease serializes owned effects and is removed on exceptions.
Delayed native APIs (including media playback after session discovery) revalidate
right at their own call site; a root check alone cannot cover the wait.
For an unconfirmed non-UI compound operation, only window-event revisions may
advance (opening the selected player itself changes windows). STOP/logout/lock/
disconnect still revoke it. Confirmed and UI-targeted operations always require
the exact original revision; none is silently rebound.
Raw owned Accessibility and notification mutation/read wrappers require that
lease and exact action arguments. Selected nodes and notification objects are
checked again before use. A separate photo prompt is still mandatory for a
shutter; generic approvals cannot confer it. ScreenCaptureService and raw
Accessibility observations recheck owner identity as well as existing sensitive
screen policy. Lock/window/service events, logout, STOP and new approvals revoke
outstanding tickets. Permissions are read again at dispatch; no privileged
permission-listener permission or manifest permission was added.

Existing OwnerGate, action budget, sensitive-screen and last-check camera
policies remain. CELL is unchanged/OFF; no memory-to-executor route was added.
Non-Lab retains the existing executor behavior. No identity/provider migration,
voice engine rewrite or biometric implementation is part of this gate.

## Reproducible checks

- test_operation_authority.sh: 17 JVM scenarios; one-use, owner/context/permission/
  recipient substitution, expiry, cancellation, revocation, clone, process reset,
  two-thread handoff and phone canonicalization.
- test_android_operation_authority_host.sh: 19 host-stub scenarios compile the
  actual AndroidOperationAuthority adapter. Owner/no-session, missing lease,
  confirmation, exact scope/replay, permission/target change, exception cleanup,
  nesting, locked/non-UI behavior, generic/photo approval, STOP and resolved
  notification substitution, STOP/permission changes before delayed native calls. These fixtures are NOT Android runtime.
- check_master_authority_gate.sh now verifies denied changed-context handoff;
  the original action-only acceptance gap is no longer its expected result.
- Existing ticket 35/35, AgentRuntime cancellation 19/19, observed-camera tap 7/7,
  sensitive UI 42, OS lock 9, intent 31/31; voice cancellation and step telemetry.
- scripts/validate_*.py, including new operation call-path source regression.
- Android SDK compile, assembleLab and lintLab: exact final execution results
  and APK identity are recorded in the final report. No device PASS inferred.

## Acceptance limits / next runtime gate

Biometrics remain HOLD. Host evidence closes the reproducible ticket handoff
contract gap, not all Android runtime/security acceptance. No connected device
or emulator: notification PendingIntent behavior, lock/window broadcast delivery,
permission revocation, UI overlay changes, performance and normal successful
confirmations need real Android testing. Opening Jarvis to confirm a different
app's UI changes the target and intentionally requires a fresh request; voice
confirmation should be tested while that target stays visible.

Android does not provide atomic snapshot-and-tap transactions. The OS may change
between the final check and IPC. Neither a digest nor a camera API return proves
physical execution; existing evidence classification remains. Known package/
password protection is incomplete for arbitrary unmarked sensitive screens.
Owned wrappers are gated, not a sandbox against arbitrary injected native code:
public inherited Android framework APIs cannot be made private by this Kotlin
adapter. Untrusted model/CELL content stays data and cannot supply a lease.

Before any biometric or commercial-ready claim: test on A52 with Accessibility
explicitly enabled, OwnerGate AUTHORIZED and CELL OFF; verify a normal approved
synthetic action, generic-vs-photo consent, target replacement, STOP after accept,
lock/permission/session changes, raw wrapper denial and one-use replay. Do not
use real financial credentials or delete the installed app/data.
