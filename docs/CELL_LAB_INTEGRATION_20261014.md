# CELL in current JarvisLab

Base: `feature/agent-ui-phone-20261012`, `3b6f51bc741634633671c57396d73cdcd5c52de2`.
This includes AgentRuntime, OwnerGate, offline hearing and the SSE fixes.

Only Lab depends on `cell-contract`. Debug/release have no CELL backend;
their settings entry point is a no-op. Existing agent, owner, hearing and
action sources are unchanged. No context is passed to the planner or cloud.

The experimental settings switch controls an in-memory process singleton.
It defaults OFF after every process restart/update, while activity recreation
preserves the current explicit selection. OFF queries do not access storage
or keys; proposals, confirmations and revocations are rejected at OFF.
Explicit erasure may run at OFF to support privacy requests.

The bridge exposes only confirmed context. User confirmation always requires
the version shown to the user, rejects replay, and is not historical Android
action evidence. No write/confirm UI or automated candidate capture is added.

The previous integration's caller-supplied GCM IV was incompatible with
AndroidKeyStore randomized encryption. The new backend uses provider IVs,
authenticated schema, a 64 KiB/128-record bound, and AtomicFile. Missing keys
over existing history fail closed. CELL storage has its own alias and lives
in noBackupFilesDir. Confirmed timestamps and versions survive reopening.
Old integration files are not imported/migrated automatically.

Run `bash scripts/test_cell_lab_integration.sh` for the shared core and bridge.
Host AES-GCM and new instances do not prove AndroidKeyStore/process death.
The seven CELL-07.2 device cases are not repeated. Real Lab runtime still
requires Samsung testing; force-stop does not prove power-loss durability.

Manual check: install the compatible Lab update without uninstalling either
app, re-enable JarvisAccessibilityService, check OwnerGate AUTHORIZED, verify
CELL OFF, toggle ON/OFF, recreate the Activity, then force-stop/reopen and
verify OFF. Exercise an ordinary existing voice command with CELL ON and OFF.
The memory switch alone does not create or confirm records.
