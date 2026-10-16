# Master architecture baseline / ADR-001

Baseline: `0c8b4b9f33935eb46a04124abc08b8c42d56f9be`.
Work branch: `feature/lab-master-foundation-20261016`.
Scope authorized by the attached master handoff; no merges or release upload.

## Actual call graph

* MainActivity.send -> OwnerGate.requireAssistantAccess/canExecuteAndroidActions
  -> AgentExecutionGate -> AgentRuntime.executeLocal/plan/confirm.
* VoiceForegroundService.onResults -> selected-name STOP / wake / confirmation
  -> current session + OwnerGate -> AgentExecutionGate -> same AgentRuntime.
* AgentRuntime.executeLocal -> AgentOrchestrator.executeConfirmed;
  plan -> AgentOrchestrator.run -> intent/confirmation/cancellation checks;
  confirm -> executeConfirmed with a previously consumed confirmation ticket.
* AgentOrchestrator.executeConfirmed checks caller-supplied allowAndroidActions
  then ActionEngine.execute. Engine rechecks camera target but NOT OwnerGate.
* ActionEngine -> Accessibility global/gestures/node actions; NotificationListener
  summary/openMatching/dismissMatching (PendingIntent); CameraManager torch;
  MediaSession/AudioManager; public settings/alarm/calendar/SMS/call intents.
* Planner observations: engine.screenSummary -> Accessibility; optional
  engine.captureVisionFrame -> ScreenCaptureService.captureJpegBase64.
  Capture consent is obtained by MainActivity/Android MediaProjection.
* CELL: Lab-only CellStore/ControlledMemoryBridge, process OFF by default;
  no calls from planner or ActionEngine. Memory is not an authority.

## Reused components and limits

OwnerGate retains the device + account + OpenAiSession binding. No identity
migration is performed. AgentExecutionGate serializes current callers, not all
possible future in-process callers. ConfirmationTicketGate is process-local,
TTL 120 s, action-equality + cancellation epoch, one pending ticket. It does
not bind window/package/recipient resolution and cannot represent strong auth.
The current consume happens before the worker, not atomically at dispatch.
ActionSafetyPolicy independently enforces photo consent and observed targets.

Current local backend: sherpa-onnx / Silero / Russian Vosk Zipformer, arm64 Lab;
Android recognizer is fallback. Model lock/checksums remain unchanged. Existing
speech license inventory remains necessary, not a commercial redistribution
approval. Compile SDK 37, JDK17, Gradle9.6; Lab appId io.jarvis.mobile.lab.
Signer is compared against the existing trusted APK, without exporting keys.

## Branch comparison

* security/lab-sensitive-ui-wake-20261015: 0d41f09b4315510707adf25125759ef3aa74a355
* security/lab-os-lock-preflight-20261016: 42392f555157e2a0011a445d22338135264448f2
* security/lab-sensitive-ui-20261015: 0b1c0cb9eadc34c5f0604e186ace1dcbabbca676
* design/jarvis-guardian-keyguard-20261015: 4bacfc80b601f1d135fcc5b3549f83753c7fdcb3

The first two contain the same incremental SensitiveUiActionPolicy then
DeviceLockActionPolicy work on this baseline. Reuse their reviewed source
and tests, not an automatic merge. Action Trust V2 is a separate branch and
cannot silently replace the camera/confirmation behavior in this base.
Design/biometric documents are not an implemented authentication path.

## Decisions / ordered plan

1. Commit this baseline, threat/call graph and acceptance boundaries.
2. Adapt the existing OS-lock and sensitive-window defense ONLY for Lab;
   keep non-Lab behavior and standalone flashlight/media availability.
   Unknown lock/tree -> deny UI automation; redact screen summaries/vision.
3. Test direct ScreenCaptureService entry and image-publication revalidation,
   not just ActionEngine wrappers. Do not create a second sensitivity policy.
4. Compile/assemble/lint Lab, run targeted policy/camera/voice regressions.
   Keep the resulting APK local. No device/runtime PASS from JVM/Gradle.
5. HOLD the authority/biometric migration until existing confirmation issuance,
   consumption and actual dispatch share an operation-bound capability.
   Do not add an unconnected permit class or synthetic biometric success.

## Concrete blockers for full B/C acceptance

`ActionEngine.execute(action, cameraCaptureConfirmed: Boolean)` is a public
entry without an unforgeable permit. `AgentOrchestrator.executeConfirmed`
accepts a Boolean policy assertion. `AgentRuntime.confirm` passes only the
ticket's photo Boolean after the UI/service consumes it; changing these APIs
alone would either lose confirmations or leave the old bypass.

CallContact confirms a contact name, while ContactResolver resolves the actual
number later inside ActionEngine. Rebinding to a recipient must happen BEFORE
the challenge, not by hashing the LLM's text. Generic ClickText/ViewId and Tap
are not immutable target identities across window changes. Biometric success
must not authorize these underspecified targets or the whole app/session.

No Android runtime is attached to validate prompt/lifecycle/KeyStore coupling.
Until the operation DTO + target snapshot + strong-auth policy are integrated
and tested, the master acceptance criteria are NOT met. Downstream provider,
enrollment and cloud-consent migrations must not be presented as complete.

## Interaction acceptance matrix (expected; test level reported separately)

| Interaction | Expected result / evidence |
|---|---|
| locked or unknown OS x UI gesture | DENY before gesture |
| password / known protected package x node input | DENY, no secret observation |
| unknown/truncated tree x capture | no image / redacted summary |
| transition during image acquisition | recheck before encoding/publication |
| unlocked non-sensitive x UI gesture | retain existing camera/confirmation gates |
| locked x flashlight/media | retain owner-gated non-UI behavior |
| memory OFF x planner/actions | no connection, no permission effect |
| STOP x late cloud/TTS | existing epoch regression suite |
| UI x voice pending confirmation | existing one-pending ticket; target binding still HOLD |
| process death x ticket | no persisted ticket; Android runtime NOT RUN |
| two callers x device | existing AgentExecutionGate; future direct-engine bypass HOLD |
| update signer x Lab data | compare certificate and version; do not uninstall |
| offline x owner identity | current binding unchanged; universal enrollment not implemented |
| untrusted content x authority | model text cannot grant owner access; injection robustness NOT proven |

## Release risks

HOLD commercial release: incomplete authority gate/target binding, no biometric
runtime, incomplete sensitive-app/notification/clipboard coverage, no explicit
cloud-data consent/redaction system, provider/owner coupling, OEM/device matrix,
license/store/legal review. Package/password heuristics are incomplete and not
a general bank/privacy classifier. No GDPR/Play compliance claim is made.
