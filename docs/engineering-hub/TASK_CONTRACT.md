# Task contract for a human, ChatGPT, or Codex agent

Use this as the minimal task message. Blank entries must be answered from code or marked UNKNOWN, not guessed.

```text
PROJECT/REPO:
TASK:
MODE: AUDIT ONLY / CODE CHANGE / TEST ONLY / ANALYZE LOGS
BASE BRANCH:
BASE FULL SHA: confirm from GitHub at start; do not trust an old checkpoint
DONE WHEN: concrete evidence (e.g. test case, diff, commit, build artifact)
SCOPE: affected files/module; preserve existing architecture
FORBIDDEN: secrets, owner fingerprints, weaker gates, automatic GitHub Actions, main changes, unapproved device action
AVAILABLE INPUTS: links to sources, logs, screenshots; strip sensitive content
CONSTRAINTS: club PC limited; no default admin/device access; no new paid API
```

## Execution contract

**Preflight:** identify repository and branch; resolve HEAD; read `AGENTS.md` and handoff; check recent PRs and prior agent work. If working in a real checkout, run `git status --short`, `git rev-parse HEAD`, `git diff --check`; otherwise label local status UNKNOWN. Record capabilities explicitly: GitHub read/write, host tests, Android build, device access.

**Audit:** link a source line or a concrete log to each assertion. Distinguish source truth, architectural inference, and stale documentation. Do not run cloud/device actions or change files in AUDIT ONLY mode.

**Implement:** change code only in the agreed branch, preserve other agents' changes, avoid duplicates; run actual focused tests and available build checks, then create a reversible commit. No build proof means no "BUILT". No device proof means no "DEVICE_VERIFIED".

**Data analysis:** only de-identified logs; aggregate samples by version/commit/build and scenario. Include count, metric, units, test environment, missing data, and comparison baseline. Do not infer improvement from a single run.

**Result (mandatory fields):**

```text
СТАТУС:
РЕАЛИЗОВАНО: [only actual files changed and committed]
ПРОВЕРЕНО: [actual commands, results, evidence]
СОБРАНО: [actual APK/EXE path, bytes, SHA-256, signature if applicable]
НЕ ПРОВЕРЕНО: [runtime/device/other unknowns]
ИЗМЕНЁННЫЕ ФАЙЛЫ:
COMMIT: [full SHA or NONE]
ОСТАВШИЕСЯ РИСКИ:
СЛЕДУЮЩИЙ ШАГ: [one precise action or concrete blocker]
```

Evidence ladder: `UNVERIFIED -> INSPECTED -> TESTED -> BUILT -> DEVICE_VERIFIED`. These are **not** interchangeable; some claims may have no applicable higher rung.

The GitHub connector proves **remote Git objects**, not a clean local `git status`, local build, APK identity or observed phone behavior.
