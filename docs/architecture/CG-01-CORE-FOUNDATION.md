# Cognitive Core CG-01: goal-driven planning foundation (Lab only)

**Status: experimental, OFF / not wired to AgentRuntime or AgentOrchestrator.**

New core-level Kotlin source: `app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/GoalReasoningCore.kt`.
Not a speech phrase dictionary, Android action executor, LLM prompt, or new permission store.
Debug/release do not compile the Lab-only file; working Lab has no call site.

## Capability-based reasoning

The input is a typed goal predicate, a fresh observed-world snapshot, and a bounded
registry of capabilities declaring preconditions and *predicted* effects.
Bounded breadth-first search composes compatible capability IDs into a shortest
candidate path. The same goal yields a different path with different observations.
There are **no hardcoded Russian phrases** in the reasoning engine.

Returns `Plan`, `AlreadyObserved`, or `CannotPlan`, but never invokes a real Android
action. Even `AlreadyObserved` only reflects a caller-supplied snapshot and
**cannot establish** device-state truth or issue a success reply.

## Trust boundaries

- Only a future trusted adapter can populate audited `ActionEngine` capabilities
  and real Android observations. `Source.DEVICE_ADAPTER` is currently an
  unauthenticated *label*, not evidence, and must not be supplied by the LLM.
- `Source.MEMORY_OR_MODEL` never verifies current phone state. CELL is optional
  context, not an execution authority or a current-state oracle.
- Predicted effects may only guide a proposal, never become execution receipts.
- `forbiddenMutationKeys` excludes declared modifications. This only works if
  the trusted capability registry comprehensively declares *all* real effects.
- `requiresOwnerConfirmation` is metadata, not an accepted ticket. Current
  OwnerGate, operation-bound confirmation, permission/camera/sensitive-UI checks
  and CompletionVerifier remain authoritative.
- No independent executor, networking, file persistence, logging, LLM inference,
  background service, secret management, user transcripts, or device access.
- Limits: 4 proposed steps, 32 capabilities, 512 visited states, 64 observations,
  8 goal facts, 60 seconds maximum observation age.

## Verification

Run `bash scripts/test_cognitive_goal_core_jvm.sh` at repo root.
It compiles the actual Lab source and fake-world tests on Kotlin/JVM.
Checks dynamic 3-step plan composition, different current states, forbidden
mutation keys, stale/model claims, contradictions, confirmation metadata
and bounds. **JVM PASS is not Android build, runtime, or A52 device PASS.**

## Integration gates

CG-02: in-memory fake phone with observe → propose → policy preflight →
fake action → fresh independent observation, including changed screens,
false model success, user STOP, duplicate and stale callbacks.

CG-03: adapter via **existing AgentRuntime and AgentOrchestrator**, never a
second executor. Lab-only opt-in switch default OFF; keep local fast path.
Explicitly recheck current UI/permissions, owner authority and confirmation
at real dispatch and completion boundaries.

CG-04: shadow regression, Android assembleLab/lintLab, real Samsung A52 device
tests and resource profiling before even considering enabling the experiment.
Stable Mobile, CELL, NeuroVoice and installed owner-bound Lab APK untouched.
