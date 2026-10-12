# Jarvis Cognitive Core — Cloud Action Receipts (stage 3)

Branch: `feature/cloud-action-receipts-20261012`  
Base: `fix/voice-wake-boundaries-20261010` at `1e54464906512f9a97743457141447419509a03e`

## Goal

Close one deliberate gap from Task Evidence stage 2:

> a cloud-planned Android action must not be represented only by free-form
> `Outcome.results` strings when the task ledger decides whether there is
> evidence of completion.

This stage adds a privacy-safe typed receipt channel **in parallel** with the
legacy result strings. It does not remove the old diagnostic/user-facing path.

## Added

### `ActionReceipt`

Each Android action actually attempted by `AgentOrchestrator` emits:

- monotonically ordered action ordinal inside that orchestrator run;
- a fixed enum `Kind` covering the current `Action` sealed hierarchy;
- a fixed evidence enum:
  - `STATE_CONFIRMED`
  - `RETURNED_UNVERIFIED`
  - `FAILED`
  - `BLOCKED`
  - `CANCELLED`

A receipt stores **no action arguments**. It therefore does not retain message
text, phone numbers, contact names, coordinates, notification contents, model
text, user text, screenshots or tokens.

### Evidence source

Initial receipt evidence uses the existing `LocalActionEvidence` whitelist.

That means successful return alone is still not proof:

- flashlight exact readback can be `STATE_CONFIRMED`;
- volume exact readback can be `STATE_CONFIRMED`;
- other successful action returns stay `RETURNED_UNVERIFIED` unless a separate
  trusted observation promotes them.

Existing exact-package Accessibility verification can promote:

- `OPEN_APP`;
- `OPEN_NOTIFICATION`.

The promotion happens only after the existing transition observation says the
target package is actually present.

### Cloud task aggregation

`TaskEvidenceLedger.cloudResult()` consumes typed receipts, not model prose.

Current aggregation is deliberately conservative:

1. any cancellation -> task `CANCELLED`;
2. otherwise any security block -> task `BLOCKED`;
3. otherwise any failure -> task `FAILED`;
4. positive receipts are retained only as privacy-safe counts
   (`confirmedActionCount/actionCount`);
5. even when **all attempted Android actions are confirmed**, the cloud task
   itself stays `RETURNED_UNVERIFIED` until a separate TaskContract /
   CompletionVerifier proves that the original user intent is complete.

This separation is intentional. “Every action I tried succeeded” is not the
same proposition as “the whole user task is complete”. Thus neither model text
nor a set of positive action receipts can manufacture task-level success.

## Voice integration

For a cloud task without pending user confirmation,
`VoiceForegroundService` now feeds `outcome.actionReceipts` into the ledger.

The model-return trace also receives the typed aggregate evidence.

When a task is waiting for confirmation, the task remains
`WAITING_CONFIRMATION`; this stage does not claim that receipts from work done
before the confirmation fully describe the eventual whole-task result.

## Deliberate limits

This is **not** universal completion proof yet.

1. `MainActivity` is still not migrated to the task ledger. This increment
   changes the voice cloud evidence path only.
2. Confirmation spanning multiple cloud steps still needs a task-level evidence
   accumulator so pre-confirmation evidence and the confirmed action are combined
   correctly.
3. `LocalActionEvidence` remains intentionally narrow. Do not mark gestures,
   SMS/call dispatch, alarm/timer dispatch or arbitrary clicks as confirmed just
   because Android accepted the request.
4. Receipts remain process-local and bounded by the existing ledger.
5. No persistent ExperienceStore or autonomous policy learning is added.
6. Existing `OwnerGate`, confirmation tickets, action budget, cancellation and
   camera safety remain authoritative and are not weakened.
7. PR #16 / PR #17 are independent experimental work. This branch does not merge
   either of them.

## Verification hooks

New source contract:

```bash
python3 scripts/validate_cloud_action_receipts.py
```

Existing JVM evidence suite now compiles `ActionReceipt.kt`:

```bash
bash scripts/test_task_evidence_ledger.sh
```

The Lab build route requires the new source validator before Gradle:

```bash
bash scripts/build_lab.sh
```

GitHub Actions must not be used.

## Current evidence

After writing the branch, the GitHub source was re-read and an independent
source inspection checked:

- 43 current `Action` classes / 43 receipt kinds;
- every Action type referenced by the exhaustive mapper;
- no raw payload fields in the receipt data class;
- receipt list attached to `AgentOrchestrator.Outcome`;
- receipt emission after actual execution;
- OpenApp/OpenNotification observation promotion;
- typed cloud aggregation with task-level positive promotion forbidden;
- voice wiring to `cloudResult`;
- removal of the old voice `modelReturned(traceId)` terminal path;
- receipt included by the JVM runner;
- mixed confirmed/unverified regression coverage;
- confirmed-action counts kept separate from cloud task completion.

Those are **source-level checks**, not Android execution.

A separate local Kotlin smoke harness for the receipt/ledger semantics compiled
under Kotlin 1.9.0 + JDK 21 and returned PASS. It was a reconstructed isolated
harness, not a complete checkout of this branch, so it does **not** promote the
branch to full TESTED status.

## Required next verification

In the configured Codex/Android environment:

1. checkout this branch and record exact HEAD;
2. run `git diff --check`;
3. run `python3 scripts/validate_cloud_action_receipts.py`;
4. run `bash scripts/test_task_evidence_ledger.sh`;
5. run the existing Lab host suites;
6. compile `:app:assembleLab` through `bash scripts/build_lab.sh`;
7. verify package, signing and APK SHA-256;
8. only then install an owner-bound Lab build on the Samsung A52;
9. confirm cloud tasks cannot become `STATE_CONFIRMED` from model text alone.

Until those steps are observed:

**STATUS: IMPLEMENTED / SOURCE-INSPECTED. FULL JVM SUITE, ANDROID BUILD AND DEVICE VERIFICATION NOT YET PERFORMED.**
