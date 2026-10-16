# Master program: completed foundation subset / HOLD

Rollback baseline: `0c8b4b9f33935eb46a04124abc08b8c42d56f9be`.
The architecture ADR is `MASTER_ARCHITECTURE_BASELINE_20261016.md`.
No branch was merged; security sources were compared before adaptation.

## Implemented, not a unified-authority completion claim

* Reuse DeviceLockActionPolicy and SensitiveUiActionPolicy from `42392f5`.
  Policies apply at real Lab ActionEngine/Accessibility boundaries.
* Lab queries both Android lock states; unknown/exception -> protected UI.
  Missing package/tree, truncated nodes, null child and tree exceptions deny.
* Gestures, node actions, text and scrolling consult the same sensitivity
  decision. Raw global actions deny while OS lock is showing; raw screenshot
  also consults sensitivity. Non-Lab behavior is retained.
* Screen summaries redact protected context. Vision is gated in ActionEngine
  and the raw ScreenCaptureService API, including rechecks while waiting for
  an image and before/after encoding. No second classification system.
* Window state/windows-change and service interrupt/unbind/destroy invalidate
  existing pending ConfirmationTicketGate approvals. They do not cancel normal
  planner runs; consumed approvals still require the next architecture step.
* OwnerGate/auth, action budget, voice/hearing, model files and CELL unchanged.
  No biometrics, providers, identity migration or speculative permissions added.

Follow-up review found a real bound issue in the imported traversal: after the
512-node limit, parent loops could continue calling getChild for all remaining
siblings. A source regression was observed FAIL, then fixed by checking budget
before child IPC and propagating truncation immediately. This bounds child
lookups as well as recursive visits; real Android Binder/performance NOT RUN.
Integration review also found that the existing XML subscribes only to
TYPE_WINDOW_STATE_CHANGED. Lab now adds TYPE_WINDOWS_CHANGED through serviceInfo
at connection; otherwise that new callback branch would never receive events.
Production XML/subscription is unchanged. The source regression failed before
this fix; actual Android event delivery remains NOT RUN.

## Real checks

* Device lock JVM 9 states; sensitive UI JVM 42 assertions.
* Camera JVM 61; observed camera tap JVM 7/7.
* Existing confirmation tickets 35/35; AgentRuntime cancellation 19/19.
* Wake/STOP matching and voice cancellation JVM suites.
* CELL 12 integration + 11 bridge host cases: OFF/authority isolation.
* Source validators for lock, sensitive UI, direct capture, foundation wiring,
  security, camera, voice lifecycle/hearing. Source checks are not runtime proof.
* Actual Android SDK compilation/lint performed; final exact-SHA assemble/lint
  and APK identity/signature results are reported separately after execution.

## Explicit acceptance blocker

`bash scripts/check_master_authority_gate.sh` is a negative contract probe,
not a passing regression suite. It exits 2 (BLOCKED) on the current actual
ticket API: same Action selector is accepted without a screen/recipient input.
This is a pre-existing missing contract, not a regression caused by these
guards. No fake Android transition is claimed. The current engine additionally
checks camera/sensitive UI, but neither makes an immutable operation identity.

Therefore full stage B/C is HOLD. Replacing the existing UI/voice confirmation
handoff with a biometric success Boolean would leave replay/context gaps or
lose working confirmations. Do not enable such an experiment.

Next integrated step must carry resolved contact number/package/window/target,
operation ID, captured cancellation epoch, expiry and risk from issuance through
consumption to the final executor. ContactResolver must resolve before showing
the challenge and dispatch must use exactly that resolved target. The read-only
memory and model/tool observations must not issue that capability. The public
engine and service bypass surfaces must be closed in the same verified change.
This is not implemented by this foundation commit.

## Runtime and commercial blockers

No connected Android device/emulator: lock transitions, multi-window, recovery,
capture races and biometric lifecycle are NOT RUN. Rechecks are not an atomic
OS screen transaction. Known package/password detection is incomplete; bank
notifications, unmarked secrets and prompt injection are not comprehensively
handled. AI-neutral provider, post-install enrollment/revocation/transfer,
cloud consent and data migrations remain unfinished. Store policy, licenses
and legal requirements by market are NOT verified. No commercial-ready claim.

Keep the new owner-bound APK LOCAL for review. The master handoff prohibits
release to the owner without agreement/state confirmation; no artifact upload
or automatic installation is part of this foundation pass. Preserve all old APKs.

For future device gate: enable JarvisAccessibilityService; verify OwnerGate
AUTHORIZED and CELL OFF. Use synthetic nonsecret screens, never real banking
PINs. Verify locked Tap/Swipe/Type/Screenshot deny, normal unlocked non-sensitive
actions work, flashlight/media remain owner-gated, and a pending confirmation
is rejected after a window change or service disconnect. No installed app/data
should be removed to bypass compatibility.
