# CG-05: one existing runtime, explicit Lab experiment

Base: `340dc0aef29a84830983b76dc6100956c2c60e86`.

## Design and implementation plan

The owner authorized autonomous implementation. Keep AgentRuntime →
AgentOrchestrator → ActionEngine → AndroidOperationAuthority as the only native
execution route. No CELL input or caller-supplied source label authorizes a step.

1. Add a finite, package-restricted execution policy for the existing orchestrator:
   stable remains 4 actions/5 rounds; opt-in Lab can use configurable budgets,
   deadline, independent HTTP-attempt accounting, and progress/replay stops.
   Test 8/12/20-step tasks and resource/error/cancellation boundaries on the real
   orchestrator with host engine/client fixtures, not a replacement task loop.
2. Add a typed proposal source to that same orchestrator loop. Local native
   volume observations supply a rolling one-step Core/Handoff plan towards one
   fixed target. Recheck observations before dispatch and after every step.
   CognitiveClosedLoop contributes read-only snapshot validation only; its
   simulator never dispatches Android. CognitiveShadowPort stays HOLD and its
   diagnostic output cannot supply executable facts.
3. Add Lab-only process-local opt-in, reset OFF on restart. A strict explicit
   `громкость N процентов` goal uses the existing AgentRuntime local route; cloud
   requests use the same optional policy. Other variants have no-op facades.
   Disabling invalidates the experiment's generation and stops in-flight work.
4. Run targeted JVM/host and security contracts, real assembleLab/lintLab if
   tools are available; preserve old APKs and report device testing separately.

Native authority, operation tickets, permission/screen checks, STOP and the
completion/evidence verifier remain mandatory. A matching observation is not
causation or permission. Unsupported goals retain their existing route. No
automatic microphone start, no new service, model, executor or memory integration.

## Review focus

- Stop/disable after planning, before preflight or dispatch: no subsequent step.
- Spoofed DEVICE_ADAPTER metadata: never an input to the native volume source.
- No progress, repeated step, missing permission or execution error: finite stop.
- Model fallback/retries: every HTTP attempt counts separately from local actions.
- OFF/non-Lab: existing routes and stable budgets retain their behavior.

Physical Android execution, other command domains, battery and broad autonomous
planning remain outside the minimal volume path until device evidence exists.

## Implemented minimal path

`CognitiveRuntimeFeature` is Lab-only. Build availability is controlled by
`JARVIS_LAB_COGNITIVE_RUNTIME_ENABLED=true`, default false in every variant.
Even that test build requires a process-local settings switch; restart is OFF.
The explicit text goal `громкость N процентов` (digits, 0..100) uses the existing
local route, without a cloud session. Ordinary unsupported phrases keep their old
route. No ASR/TTS engine was changed. Voice passes its original task ID through
the local runtime so the per-action receipts stay on the same task.

Only the existing native volume observer supplies observations. Core/Handoff
proposes one index towards the fixed original goal. The orchestrator's existing
canonicalization, preflight, operation binding, confirmations and executeConfirmed
remain on the path; ActionEngine and AndroidOperationAuthority are unchanged.
The native reader is sampled again before dispatch. A changed volume/max discards
the old proposal and replans in the SAME bounded loop. No vision capture is needed
for this native goal. Failure/no progress stops; a matching target is reported as
observed but unattributed, never as proof that every goal was caused by Jarvis.

Policy defaults for explicit Lab opt-in: 64 actions, 129 planner rounds, 24 actual
HTTP attempts, 120 seconds; factory bounds permit other finite configurations.
8/12/20 are test lengths, not product limits. Stable/OFF retain 4 actions/5 rounds.
Deadlines are checked at checkpoints, including after native revalidation; they
do not preempt an already-blocking Android/Binder/HTTP call or reverse a sent action.
No replay of an identical action/observation pair, and three unchanged observation
transitions stop the expanded route. Native-confirmed receipts also inform the
cloud progress key. Extended cloud final text cannot certify whole-goal completion.

Two failures were reproduced and corrected during this implementation:
- After experimental routing, OFF could otherwise fall back to direct one-shot
  SetVolume. A Match now carries its opt-in generation; OFF and OFF→ON cancel old
  matches before dispatch. They never fall back to a different execution route.
- Existing host stubs and static validators assumed the old fixed signature or
  exact source spelling. They were updated to check the stronger active/epoch
  predicate, policy boundaries and preserved voice receipt correlation.

The first assembled intermediate had versionCode 8: a later pre-existing output
callback overrode the newly added 13 callback. APK metadata verification caught
this before signing/delivery. The duplicate was removed; the existing Lab-only
version override is now 13, and the packaging validator requires one unambiguous
Lab update version. The v8 intermediate is not a release. Stable stays 7 and the
separate diagnostics variant stays 12.

## Actual verification / open blocker

- Real AgentRuntime + AgentOrchestrator + native observer + Core/Handoff + ledger:
  55 host checks PASS. Only Android services/engine and cloud transport are host
  fixtures. Includes 8/12/20 local and cloud steps, STOP, OFF/re-enable races,
  stale-state replan, owner/permission denial, confirmation, execution failure,
  no progress, separate HTTP/deadline limits and no local vision/cloud use.
- Policy: 93 checks PASS; CG-05 simulator/Core: 15+19 PASS; Handoff/provenance:
  30+7 PASS; native volume host: 51 PASS; confirmation tickets: 35 PASS;
  real AndroidOperationAuthority with platform fixtures: 21 PASS; intent: 34 PASS.
- Existing runtime cancellation: 29 PASS; pipeline: 28 PASS; clarification and
  voice clarification host tests PASS; task ledger/completion tests PASS.
- Twelve related static validators and camera safety JVM (61 checks) PASS.
- Actual Android `:app:compileLabKotlin` PASS. Final assemble/lint/signature receipts
  belong with the final APK outside source control; no device test has run.

`test_cognitive_shadow_runtime_jvm.sh` is NOT GREEN: 32 PASS / 40 FAIL /
3 INCONCLUSIVE. The unchanged archived base `340dc0a` produces the SAME counts.
The synthetic diagnostic adapter constructs SYNTHETIC_DIAGNOSTIC observations;
the native meaning port refuses these as STALE_OR_UNTRUSTED_WORLD, while old
diagnostic tests expect VerifiedSeen and later race windows. Do not relabel these
observations DEVICE_ADAPTER or remove the negative checks to obtain a PASS.
CognitiveShadowPort remains unchanged, factEligible=false / HOLD. This is a
blocker for claiming complete generic shadow→native integration; the tested narrow
volume path reuses the separate existing Android observer instead of trusting it.

Samsung tests remain required. Volume step count depends on the device's actual
maximum index; the 20-step host fixture does not prove 20 hardware steps on A52.
Start manual testing with media paused and a modest target such as 20 percent.
Verify OwnerGate and re-enable JarvisAccessibilityService after any APK update.
Enable the explicit experiment, send the text goal, inspect receipts, then test
STOP and turning the switch OFF; neither process restart nor reopening the app
may re-enable it. No automatic installation is authorized/performed.

CELL, OwnerGate, native executor, operation authority, confirmation implementation,
model weights, main branch and original CG-05 branch were not changed. No Actions.
