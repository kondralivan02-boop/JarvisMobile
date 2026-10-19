# Э2 Handoff — after Э1 Cognitive Core Hardening

**From:** `experiment/lab-cognitive-e1-hardening-20261019`  
**Э1 status:** see agent final report (COMPLETE/PARTIAL).  
**DEVICE VERIFIED:** NO

## What Э1 delivered

- Isolated cycle routes reasoning through `TaskOwnedReasoningGate.proposeIfBoundOwner` / `revealIfOwned` (no direct `GoalReasoningCore.propose` in the coordinator).  
- Ownership required before reasoning; cancel/rebind/stale reveal closed by negative JVM tests.  
- `CognitiveCoreRuntimeContract` — model-independent read-only typed proposal surface (volume demo), `dispatch=0`.  
- Memory V3: cheap heap vs expensive PSS; post-SAFETY checkpoint; `LabCognitiveDiagnosticRunLock` atomic ownership; SAFETY wall duration.  
- `buildRef` must match clean HEAD for final APK; diagnostics versionCode 10.  
- Live flags OFF; OwnerGate / AndroidOperationAuthority / production ActionEngine / CELL / NeuroVoice / main untouched.

## What Э2 must do (not done in Э1)

1. Wire `CognitiveCoreRuntimeContract` (or successor) into production `AgentRuntime` / `AgentOrchestrator` **behind flags OFF by default**.  
2. Keep ActionEngine as sole Android executor; re-check owner + generations before every dispatch.  
3. Prove on-device (A52): STOP/cancel/rebind under real hearing/runtime; PSS trends under MEMORY_STRESS.  
4. Do not treat LRU replay history as security; always ownership + generation before accepting live events.  
5. Do not grant Android authority from model / CELL / LocalBrain outputs.  
6. Expand typed capability catalog carefully (still no phrase dictionary); stay within verified Stage C domains first.  
7. Never auto-merge to main without owner approval; keep Lab versionCode 7 / manifest SHA `103a3665…` stable unless a separate Lab release is approved.

## Residual risks / blockers

- Direct `GoalReasoningCore.propose` remains callable outside the owned gate (documented residual for non-cycle callers: FakeWorld, EvidenceReview, StepHandoff read paths).  
- `Runtime.gc()` still a hint; MEMORY stabilization may stay INCONCLUSIVE.  
- LiveState is task currency only (levels 1–2); level 3 Android authority stays with existing security stack.  
- Production integration not validated; no DEVICE VERIFIED evidence.

## Suggested first Э2 JVM gate

End-to-end: Continuity → Meaning → Bind → Propose → Reveal → (mock) ActionEngine refuse without owner — still `androidDispatchCount=0` until an explicit owned Lab flag is enabled and separately approved.
