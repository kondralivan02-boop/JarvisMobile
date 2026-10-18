# Structured clarification contract — OFF/shadow only

Base: `experiment/lab-cognitive-contract-gate-20261018` at
`19f6b01a03d1115f09b82d2698f5de6f7d9d0ab0`.
Work branch: `experiment/lab-clarification-contract-20261018`.

## Implemented boundary

The existing TaskContext owns the single process-local shadow task and its
meaning revision in the same atomic slot. No second task manager or executor
is introduced. Explicit AgentRuntime.beginShadowMeaning/clarifyShadowMeaning
connectors require a Lab application and an installed shadow sink; no sink is
installed by this change. Ordinary text/voice routing remains unchanged.

An already structured first turn may leave downSteps unknown. An explicit
second USER_TURN can fill only that missing quantity (1..10), keeping taskId,
conditions, negations, order and unsupported modifiers. Neither MODEL nor CELL
can fill this slot. Turn IDs and origins are retained. Collections are copied
and frozen before storage. Origin is a caller-supplied provenance label, NOT
authenticated speech, owner identity, permission or device evidence.

A revision token binds process UUID, task ID, generation and cancellation epoch.
CAS rejects stale/replayed revisions; replacement, close, cancellation and sink
replacement invalidate the context. A new JVM cannot reuse a remembered token,
even when numeric task IDs and generations collide. Nothing is persisted.

The Lab-only MeaningGoalConnector previews exact volume reduction using the
existing GoalReasoningCore. Missing quantities, insufficient volume and any
conditions/negations/order/unsupported modifiers block this narrow connector.
Those modifiers are retained as bounded opaque clauses; their semantics are
not interpreted or silently discarded. The connector checks the real STOP
epoch before planning and before returning. Inputs are synthetic caller-supplied
volume values, not a trusted Android observation adapter. Preview always has
authorityGranted=false and deviceEffectVerified=false.

## Verification performed

- `scripts/test_clarification_meaning_jvm.sh`: 26 contract assertions, actual
  second-JVM restart check, 7 AgentRuntime host assertions (Android stubs).
- `scripts/test_task_context_v0_jvm.sh`: 39/39 plus separate restart check.
- `scripts/test_lab_cognitive_contract_gate_jvm.sh`: original 23/23 fixtures.
- `scripts/test_agent_runtime_task_flow_host.sh`: 28 assertions, Android stubs.
- `scripts/test_agent_runtime_cancellation.sh`: 29/29, real cancellation source.
- `git diff --check`: PASS.
- Shared AgentRuntime and operation-authority source validators: PASS (static).

Compiler: existing local Kotlin toolchain and JDK 17. A regression against a
temporary connector copy without the real STOP checks failed specifically at
`replayed old epoch after actual STOP cannot produce preview`; the fixed source
passes. An independent source review found that issue and confirmed the fix.

## Limits and next boundary

No Android build, APK, device, microphone, parser or live cognitive execution
was tested or enabled. No automatic second utterance attachment is claimed:
ordinary matchLocal still opens a request independently. These are explicit
structured shadow APIs for a future reviewed input adapter, not a live dialogue
feature. Preview callers must revalidate the revision before consuming results.

OwnerGate, AndroidOperationAuthority, ActionEngine, evidence verification and
CELL permissions were not changed. No model/cloud dependency is added; optional
providers and future weights have no authority. Commercial provider independence
is preserved as a requirement, not claimed as a completed product migration.

Local preflight found unrelated dirty voice-validator files on
`integration/lab-voice-recovery-diagnostics-20261017` at `e44e228`; those files and
the camera worktree were left intact. Experimental branches were not merged.
CURRENT_TASK/STATUS-named files were absent at this base; existing README,
AGENTS, DEVELOPMENT_RULES, PROJECT_STATE and CODEX_HANDOFF were inspected.
GitHub read/write permissions were confirmed; Actions were not started and this
commit was not pushed. Android SDK/platform-tools were absent at the standard
local location and adb was unavailable on PATH.

The referenced chat returned opaque content-reference placeholders for assistant
messages. Full independent Grok/Claude/Astra audit texts were therefore not
recovered; this implementation follows the explicit constraints supplied in the
current request and the base contract note. No claim of reading all audit texts.
