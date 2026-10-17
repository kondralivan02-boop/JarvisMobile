# Engineering Hub | Read-only first, evidence before action

**Status:** operational runbook + GitHub source checkpoint. This is NOT a new OpenAI product, not an automated integration, not a running agent, and not a build.

**Owner:** private development projects: JarvisLab/JarvisMobile, MLBB Fenrir, NetworkClient, Bodycam Diagnostics.

## What works without extra payments

1. **ChatGPT Project** (existing project): central discussion, task framing, comparing source-backed findings. ChatGPT GitHub connector can read/write the permitted private repositories in this session.
2. **GitHub**: immutable commit SHAs, separate task branches, reviewable diffs, issues/PRs, source of truth for code. See [CHECKPOINTS.json](CHECKPOINTS.json) for a verified *point-in-time* registry, not a live sync.
3. **Codex / Work**: optional job runner for substantial edits/builds **only if the user elects to launch it** and the account has quota. Do not silently hand off to Work or interact with the club PC. No tool job was started by creating this document.
4. **ChatGPT data analysis**: upload *redacted* CSV/JSON/test logs and analyze error counts, latency, regressions; analysis must cite exact inputs and distinguish statistical observations from device proof.

**No new paid subscription, no paid OpenAI API token, no local LLM installation, no required Windows admin access.** Existing plan usage limits still apply. No recurring monitors are activated.

## Start a real task (5 steps)

1. Open [TASK_CONTRACT.md](TASK_CONTRACT.md) and specify repository, goal, success criterion and change permission. "Investigate" and "implement" are not interchangeable.
2. Read this repo's `AGENTS.md`, `DEVELOPMENT_RULES.md`, `PROJECT_STATE.json`, relevant handoff and actual code. Select task branch, read remote HEAD/full SHA and PR state **again**. Never blindly use the static registry as current state.
3. Audit the actual sources and logs first. Attach evidence to each finding with `path:line`, branch and full SHA; list unknowns and conflicts. For local checkout, additionally run `git status --short`, `git rev-parse HEAD`, `git diff --check`. Remote GitHub APIs cannot provide local working-tree status.
4. For an authorized code change: make a small branch-scoped diff; run the **real** available tests/validators/build in a capable environment; commit; reread the remote commit to prove publication. No local computer control by default.
5. For performance/voice diagnostics, send *sanitized* logs to ChatGPT data analysis. Record test type: source validator, host JVM, Android build, signed APK, or device check. They are not equivalent.

## Safety and scope

- Respect OwnerGate and AndroidOperationAuthority. CELL or cloud suggestions are never an authorization source. No stored memory can approve a physical device action.
- Voice Runtime, CELL and Cognitive Core may occupy **different branches**. No synthetic merged "current" system and no assertion that the reviewed branch is installed on the Galaxy A52.
- **Do not** execute GitHub Actions, modify `main`, overwrite earlier artifacts, force-push, publish secrets/fingerprints, uninstall stable APK, or enable experimental Lab features without separate approval.
- Existing evidence/docs: `AGENTS.md`, `DEVELOPMENT_RULES.md`, `docs/JARVIS_LAB.md`, `docs/ARTIFACT_STORAGE_POLICY.md`, `docs/architecture/CG-04-UNIFIED-TASK-PIPELINE-20261017.md`.
- The engineering agent/AI report is not ground truth. Code beats docs for current implementation; real device observation beats a static assertion.
- Club PC: do not rely on admin privileges, enduring background tasks or D: persistence without verifying. Model installation is out of scope and deliberately postponed.

## Where to continue

- [CHECKPOINTS.json](CHECKPOINTS.json): observed refs of four private repositories.
- [TASK_CONTRACT.md](TASK_CONTRACT.md): ready-to-use task request and truth-status template.
- [AUDIT_AND_ANALYSIS.md](AUDIT_AND_ANALYSIS.md): lightweight review and log-analysis procedure.

**This branch is documentation-only and does not activate any new code path.**
