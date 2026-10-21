# Cognitive Core × CELL × Weight Lab — isolated integration contract

Status: EXPERIMENTAL / OFF. No Android or production wiring.
Base: Weight Lab commit 12ebc7387dda059f23e4b9532de128d46a3f8d14.
Related: issues #33 and #34.

## Purpose
Compare four conditions on the same frozen tasks and seeds:
1. Cognitive Core baseline (no CELL, no learned weights).
2. Cognitive Core + CELL context (read-only).
3. Cognitive Core + candidate weights (no CELL).
4. Cognitive Core + CELL + candidate weights.

This document does not claim the components are already connected.

## Data flow and authority
- Observation: externally sourced facts, source ID, timestamp, confidence, freshness, and provenance. Never synthesized from a model suggestion.
- Goal: user-requested objective, not a permission grant.
- PlanCandidate: untrusted suggested next step, with model/version and evidence references.
- OutcomeEvidence: measured result and source; distinguish observed state from causation.
- MemorySnapshot: CELL-provided contextual facts with revision and provenance, read-only to the experiment.
- TrainingProposal: candidate examples with immutable dataset version and digest.
- ModelSuggestion: untrusted output; NEVER authorization, confirmation, or Android action.
- OwnerApproval: cryptographically verified owner approval of exact labels and weight activation, separate from OwnerGate.

Memory != permission. Context != command. History != current state. Intelligence != authority.
CELL may supply evidence or a consistency check but cannot authorize weights or establish rollback resistance merely by residing on the same device or in the same rollback domain.

## Offline/online policy
OFFLINE: active last-verified model remains available for inference; CELL read-only context is available if validated; new candidate training can occur in a disposable sandbox with test keys; never promote weights while external anchor freshness cannot be verified.
ONLINE: compare signed checkpoint sequence/hash/weight digest against an independently writable-protected external anchor before activation; require explicit owner-signed activation. An unavailable/mismatched anchor fails closed for promotion, not for use of the last trusted model.
No secrets in repository, telemetry, or test fixtures.

## Isolation
Do not modify app/, CELL, Cognitive Core, OwnerGate, main, or the existing Weight Lab acceptance policy. No Android runtime wiring, no network call from the learning process, no GitHub Actions. Use adapters and synthetic fixtures in a separate research directory. Experimental modules disabled by default. Keep owner key PENDING_OWNER_APPROVAL.

## Experiment gates
- Same seed/task split, frozen baseline, held-out novel phrases and sequential tasks; no training/test leakage.
- Measure accuracy, false activation, calibration, catastrophic forgetting, replay/rollback, latency, memory footprint, and offline behavior.
- Adversarial cases: false evidence, stale CELL facts, conflicting preferences, mislabeled signed examples, replayed approvals, partial and consistent history rollback, owner-key downgrade, missing external anchor.
- Independent anchor must be outside the rollback domain of CELL, weights, and ledgers; a signed checkpoint stored beside those files does not suffice.
- Phone tests separately required for battery, lifecycle/process death, permissions, and foreground responsiveness.
- No claims of autonomous intelligence from a small intent classifier.

## Exit criteria
A reproducible offline simulator with executable four-arm comparison, machine-readable metrics, adversarial tests, and explicit failures; independent review before any Android integration. Until then #33 and #34 are HOLD for promotion/integration.
