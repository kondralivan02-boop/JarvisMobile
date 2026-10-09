# Jarvis Cognitive Core: Task Evidence Ledger (stage 2, source only)

Branch: `feature/task-evidence-ledger-20261009`. Parent: `feature/voice-task-evidence-20261009`.

## Verified scope

- Lightweight, bounded (32 snapshots), in-process Kotlin `TaskEvidenceLedger` with opaque task IDs shared with `VoiceTaskTrace`.
- States: `RUNNING`, `WAITING_CONFIRMATION`, `STATE_CONFIRMED`, `RETURNED_UNVERIFIED`, `BLOCKED`, `FAILED`, `CANCELLED`.
- Routes: `LOCAL`, `CLOUD`, `UNKNOWN`.
- Local flashlight/volume outcomes receive `STATE_CONFIRMED` only after the existing Android readback returns the expected exact result.
- Other positive local returns remain `RETURNED_UNVERIFIED`; `SecurityException` becomes `BLOCKED`.
- Remote planner response stays `RETURNED_UNVERIFIED`; it may be an answer without any Android action, or an action without typed completion evidence. Treat it as *not certified*, not as definitely unsuccessful.
- Pending user approval retains the parent task ID, then confirmation updates that task on Android action return.
- Cancellation and stop mark nonterminal tasks `CANCELLED`; late callbacks cannot overwrite terminal states. A completed physical action cannot be undone by marking the task cancelled.
- Process-local snapshots contain neither raw user words nor model replies, action arguments, contacts, notification data, screenshots or tokens.
- Passive Self-Test gains `Task evidence`, showing a bounded enum-only summary. Trace/ledger vanish on process restart.

## Deliberate limits

- **No SQLite persistence or autonomous learning**. Memory-of-experience is a later feature.
- This increment instruments the **voice** entry point; `MainActivity` has not yet been migrated to the same task ledger.
- `AgentOrchestrator` still has a string-oriented `Outcome.results`. Thus cloud Android actions do not have general typed receipts; any cloud-model task remains `RETURNED_UNVERIFIED` even if it might have succeeded.
- Task statuses are diagnostic. Existing TTS replies are unchanged. Never claim this stage fixes all false-success speech.
- This is source-level engineering, not yet an Android build or device verification. Do not overwrite the known good Jarvis Lab APK.

## Build/test commands for Codex Android environment

```bash
git switch feature/task-evidence-ledger-20261009
git pull --ff-only
bash scripts/test_voice_task_trace.sh
bash scripts/test_task_evidence_ledger.sh
bash scripts/build_runtime_self_test.sh
```

Report actual validator output, Kotlin/JVM tests, Android Gradle outcome, signing/APK hash. `scripts/build_runtime_self_test.sh` is only the known project entrypoint; do not declare success without running it.

## Device acceptance (Galaxy A52)

1. Confirm voice start/stop, wake-only command window, `ERROR_NO_MATCH=7` backoff and spoken cancellation behavior have not regressed.
2. Say `Джарвис, выключи фонарик`, then Self-Test. A local successful readback must produce `LOCAL/STATE_CONFIRMED`. If STT misses, check `STT_ERROR(7)`. If routing goes to OpenAI, check `CLOUD/RETURNED_UNVERIFIED`.
3. `Джарвис, домой` may report `LOCAL/RETURNED_UNVERIFIED` (dispatch is not screen observation). It must never be mislabelled `STATE_CONFIRMED`.
4. Test explicit confirmation through voice. Parent task should go `WAITING_CONFIRMATION` then terminal status of the approved Android action; rejecting approval should cancel it.
5. Stop/cancel an in-flight command; verify late callbacks do not mark a cancelled task as confirmed. Do not assume any already executed device action was reversed.
6. Check app PSS, heap, latency, recognizer stability and sleep/wake relative to approved Lab baseline. No benefit claims without measured data.

## Next architectural slice

After device verification, add **typed ActionReceipts inside AgentOrchestrator** rather than interpreting free-form strings; then reconcile UI and voice to one shared task lifecycle, add UI-facing accurate status, and only then design encrypted bounded persistent experience memory. OwnerGate, approval policy, voice cancellation generation and existing action budget must remain unchanged.
