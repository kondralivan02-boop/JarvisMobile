# CG-07: Stage C clock-domain alignment, Lab-only

Base 18fad89074c53d5f904a500f4560998d6c12b7d4. Created 2026-10-21.

TaskEvidenceLedger timestamps use System.nanoTime; Android volume and torch
observations use SystemClock.elapsedRealtime. Their offsets change on suspend.
Comparing them against the same nowMs is not valid.

The new read-only bridge accepts paired samples of both clocks before the
ledger task begins and after its last ledger update. It rejects invalid
ordering, long windows, offset drift above 50ms and out-of-bracket timestamps.
Only then does it copy the ledger's timestamps into elapsedRealtime space and
call the existing CognitiveEvidenceReview. It never sets permission,
completion or native execution evidence. LIVE_INTEGRATION_ENABLED remains false.

Clock pairs are caller-supplied and NOT authentication. Before any live use,
a native Android host must obtain the real paired samples, re-check STOP and
current task ownership, and independently verify current Android state.
The source marker DEVICE_ADAPTER is not provenance attestation.
Do not switch the production ledger clock or connect to Android actions here.

Reproduce (no GitHub Actions):
bash scripts/test_cognitive_clock_domain_bridge_jvm.sh
bash scripts/test_cognitive_evidence_review_jvm.sh
git diff --check

Host JVM checks are not Android compilation or Samsung device evidence.
