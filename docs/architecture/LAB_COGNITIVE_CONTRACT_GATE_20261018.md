# Jarvis Lab: existing-module cognitive contract gate (host only)

**Status:** isolated JVM contract test, not a new runtime module, feature or phone test.
**Base:** `fix/lab-shadow-queue-rejection-20261018` @ `e0919cb026968f81c63b834f7c6193e4645d0475`.
**Scope:** existing `TaskContext` + `GoalReasoningCore`. Only a test file, a test runner and this note are added.

## Why this gate exists

The agreed architecture preserves Jarvis Lab's existing Hearing/Voice, AgentRuntime,
Cognitive Core, TaskContext, CELL, AgentOrchestrator, ActionEngine,
AndroidOperationAuthority, CompletionVerifier and evidence path. It does **not**
create a second TaskManager/agent/Android executor or a global cognitive bus.
Model inference (local or optional cloud provider) must not own task authority.
Commercial Jarvis Lab must not require OpenAI or any external model for its
base supported functionality. Samsung A52 is the current prototype device,
not the product's only target.

## Controlled contract sequence

1. An *already structured* first request has an unknown `downSteps` parameter.
   The harness refuses to infer a default (e.g. one step).
2. A second *already structured* turn supplies two steps without replacing the
   `TaskContext.taskId`. The test fixture tracks its own revision; current
   `TaskContext` does **not** implement this cross-turn revision in production.
3. `GoalReasoningCore.propose` takes caller-supplied current volume 8/15 and
   proposes 6/15. The capability is symbolic, not a native action permit.
4. A new synthetic device sample is 5/15. Replanning proposes 3/15; the old
   fixture revision cannot satisfy the new proposal.
5. Synthetic 3/15 readback is only `UNVERIFIED_MATCH`, never verified execution.
   A non-matching, expired or non-newer readback cannot imply completion.
6. Expired observations, unsupported modifiers, stale task generation and an
   epoch mismatch fail closed. Already-at-boundary state produces no plan.
7. Shadow task cleanup still cannot restore any Android authority.

## What this does NOT demonstrate

- Speech recognition, model language understanding, follow-up parsing or
  real attachment of a second utterance to an active live task.
- Authentic Android observations: `DEVICE_ADAPTER` is a **caller-supplied label**.
- CELL access, revocation, attention decisions, live AgentRuntime wiring,
  `ActionEngine` dispatch, OwnerGate, native confirmation, native effect evidence,
  recovery after process death or actual microphone/Android behavior.
- Production task storage. The fixture's `Meaning.revision` is test-local,
  not a newly introduced authoritative state machine.
- Compatibility with a real Android Gradle build or A52 performance/battery.

No production source is added or changed. No implementation flag is enabled.
Do not interpret the result as an integrated end-to-end assistant.

## Verification

Run `bash scripts/test_lab_cognitive_contract_gate_jvm.sh` with `kotlinc` and `java`.
On the initial host snapshot: **23/23 assertions PASS**; two copied source blobs
match the base GitHub Git-blob SHA (`TaskContext` `6bdba81ab09701d3a882d87b7e6774c8c0bebc7f`;
`GoalReasoningCore` `1743e46da1cb0da7491e1bea422a2bd3f2cd0dc3`).
This is a JVM test, **not** an Android build or device verification.

## Integration decision still required

Before any live cognitive wiring, choose a canonical task owner and a typed
meaning contract (quantities, conditions, order, negation, unknown/unsupported
fields, provenance), then add a trusted Android observation port and independently
verified result. Reuse current modules; do not promote this test fixture into a
second production core. Preserve STOP, OwnerGate and ActionEngine boundaries.
