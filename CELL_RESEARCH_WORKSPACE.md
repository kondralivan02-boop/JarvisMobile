# CELL research workspace: isolated JarvisMobile source snapshot

Created: 2026-10-12
Purpose: give the research project «Клетка» a reproducible **source reference**, without taking over JarvisMobile's parallel Android development.

## Provenance

- Source repository: `kondralivan02-boop/JarvisMobile` (private).
- Source branch: `feature/embedded-blackbox-diagnostics-20261012`.
- Exact source commit: `2258d206be8c2c315d0b966e3cd2517dc427c80b`.
- Snapshot branch: `research/cell-jarvis-snapshot-20261012`.
- Snapshot represents the tracked tree **of one exact source commit**. It is not a merge of every experimental PR.
- Original source snapshot held 141 tracked blobs (186 Git-tree entries including directories).
- This document is the only intentionally added research metadata at initialization.

## What the source already contained

Read the current code rather than rely on these bullet points.

- `AgentOrchestrator`, `ActionEngine`, safety policy and OwnerGate.
- Shared `AgentRuntime`, typed Intent classifier/guard, basic `CompletionVerifier`, `TaskEvidenceLedger`.
- Android Accessibility, voice recognizer/TTS, screen-vision bridge, notification integration and local commands.
- On-demand passive `Диагностика`, backed by `RuntimeDiagnostics`, `VoiceTaskTrace` and `TaskEvidenceLedger`.
- Bounded diagnostic history: 48 voice events and 32 task snapshots; no voice transcripts or model replies in this recorder.
- Local build matrix and pure-policy fixed-seed stress runner.

This is **source inspection**, not confirmation of Android runtime behavior on a physical device.

## Active work that is NOT automatically combined into this snapshot

These branches remain independent experiments. Explicitly review them before implementing a proposal already solved elsewhere:

- `fix/camera-dispatch-last-check-20261011`: Draft PR #16, last checked HEAD `c9c36a40566e89a681c0ab1434b1734cd3c2d6db`.
- `feature/action-trust-policy-v2-20261011`: Draft PR #17, HEAD `5ffc64e531071f2baa86222c7f3d0a6b6741823b`. Policy is advisory and not wired into Android dispatch in the source notes.
- `feature/cloud-action-receipts-20261012`: Draft PR #18, HEAD `12ba14bcbe00bb95c65130eed48b7fc392eb189e`. Experimental typed cloud receipts, still unbuilt and not device-verified in the research session.
- `feature/vision-bridge-design-20261011`: Draft PR #14, synthetic MVP, not a proven full device integration.
- `fix/voice-wake-boundaries-20261010`: Draft PR #10, the voice baseline for several branches.

Do **not** merge these into this snapshot just to make a synthetic “everything integrated” state. Their behavior, compatibility and security gates require independent tests.

## Research boundaries

1. This branch is an **experiment**, not the JarvisMobile release branch. Never merge it into `main`, `stabilize/first-apk` or the active Jarvis integration line without explicit coordination.
2. No GitHub Actions. Validate/test/build only in an authorized local or Codex environment.
3. Read `AGENTS.md`, `DEVELOPMENT_RULES.md`, `PROJECT_STATE.json` and `CODEX_HANDOFF.md` before engineering work. Those files refer to JarvisMobile stabilization; this research branch has a distinct purpose. Current source and actual runtime evidence override older handoffs.
4. Keep `OwnerGate`, Android permissions, confirmations, cancellation and camera fail-closed protections intact. No bypasses for experiments.
5. Prefer additions under an isolated research namespace/module or pure JVM harness over directly changing production Android behavior.
6. Track: hypothesis, baseline SHA, intervention, test script, exact result, regression/negative result, status (`INSPECTED`, `TESTED`, `BUILT`, `DEVICE_VERIFIED`) and limits.
7. Never describe model prose as tool execution evidence, nor successful dispatch as verified completion.
8. Store no tokens, signing material, owner fingerprints, personal identifiers or private user data in Git.
9. If later creating an **independent repository**, make it private, verify destination permissions and carefully audit tracked files/history. Do not push repository history or builds/artefacts automatically. A new Git branch is not a new repository.
10. This source snapshot does not include untracked files, secure environment variables or installed device state.

## Project separation

`JarvisMobile` = product Android agent; parallel development continues on its own branches.

`Клетка` = research of agent memory, executive continuity, evidence-grounding, self-model, reliable completion, topic-dependent activation hypotheses and controlled experiments.

Experimental ideas can be evaluated against this source snapshot. Any eventual transfer back to JarvisMobile must be **small, reviewable, evidence-based, and coordinated with its actual current HEAD**.

## Initial verification

- GitHub branch/source SHA checked.
- Source repository visibility checked: private.
- The source branch's two GitHub workflows were inspected: one only runs on `v*` tag pushes/manual dispatch; the other is manual-only. Creating a normal research branch is not intended to trigger CI.
- No code compiled, no JVM tests run, no Gradle build, no APK created, no device tests performed by this operation.

## Next research step

First compare the source snapshot with the actual latest active Jarvis branches. Select **one measurable, unresolved behavior**, formulate an experiment independent of Android owner permissions where feasible, then execute a bounded pure-JVM test. Don't transplant unfinished Jarvis PR #18 into JarvisMobile by default.

### Separate-repository status

Not created in this operation. The connected GitHub tool set supports reading and branch/file edits but exposes no repository-creation or private-fork action. The existing private source tree is therefore isolated by a named research branch as a first step, without claiming a separate GitHub repository exists.

## Experiment 01 — Historical Memory Firewall (2026-10-12)

Research-only files added under `cell-research/`:
- `memory_firewall.py`: bounded exact-scope, provenance- and freshness-aware historical retrieval filter;
- `tests/test_memory_firewall.py`: deterministic privacy, boundedness, freshness, failure-retention and prompt-injection cases;
- `compare_with_v05.py`: direct comparison against the original SolExperienceLab v0.5 SQLite ExperienceStore from the separately archived historical project;
- `README.md`: rationale, reproducibility commands, observed results and limits.

Verified in a local isolated Python 3.13.5 sandbox using the original archived SolExperienceLab v0.5:
- original v0.5 full suite: **43 PASS**;
- research firewall: **14 PASS**, including 2,000 deterministic test iterations;
- synthetic v0.5 SQLite comparison: baseline **4/4 retrieved**, firewall **2/4 accepted**; one wrong-scope and one stale record filtered;
- original v0.5 source SHA and reference files inspected; no live OpenAI call or device access;
- `memory_firewall.py`, its tests and comparison script were independently matched to committed GitHub blobs before final reporting.

This is a retrieval safety experiment, **not proof of an intelligent or self-learning Jarvis**, nor of a measurable improvement to model decisions. The research branch remains independent from current JarvisMobile development. Since initial snapshot, the source `feature/embedded-blackbox-diagnostics-20261012` advanced to `f28bd6f6c159d98a51f8754fc4de45f1615a29e1`; do not silently merge its updates.

## Experiment 02 — Three-arm memory retrieval replay (2026-10-12)

Reproducible study: [`cell-research/EXPERIMENT_02.md`](cell-research/EXPERIMENT_02.md).

- Historical baseline: actual SolExperienceLab v0.5 SQLite `ExperienceStore`.
- Conditions: no memory, raw v0.5 top-6, same top-6 followed by Cell Memory Firewall.
- 15 synthetic cases / 45 outputs; **no live LLM, no Android device**.
- Recall of 9 eligible episode records: raw `8`, filtered `8`; unwanted exposures: raw `14`, filtered `2`.
- **Negative results:** forged `run:` source field is accepted, scope-token fallback creates false relevance, a valid episode is lost before filtering because of global top-6 starvation, 30-day TTL loses old helpful lessons, filtered prompt is longer (2331 vs 965 chars).
- The independent SQL `scope = ?` preselection diagnostic recovered the displaced relevant candidate in the synthetic case. Not integrated into Android.
- **Actual local verification:** 21/21 research unittest PASS, 43/43 historical v0.5 tests PASS, `compileall` PASS. Tested research Python files were matched byte-for-byte by Git blob SHA against the committed GitHub version.
- `cell-research/benchmark_memory_replay.py` and `cell-research/tests/test_memory_replay.py` are runnable with the separately archived v0.5 source (`CELL_V05_SRC`).
- No conclusions about improved OpenAI model decisions are warranted until a controlled live-model trial.

**Separation preserved:** this is a GitHub **research** branch inside a private JarvisMobile repository; no new independent repository, no changes to the Jarvis app production source, no merging, no GitHub Actions.

## Experiment 03 — Trusted Memory Retrieval (2026-10-12)

Full report: [`cell-research/EXPERIMENT_03.md`](cell-research/EXPERIMENT_03.md).

- Code: `cell-research/trusted_memory_v3.py` and `benchmark_trusted_v3.py`, tested by `tests/test_trusted_memory_v3.py`.
- Provenance: HMAC-SHA256 protects complete episode fields after a trusted caller verifies run/call IDs, scope and outcome. Test issuance uses **synthetic evidence receipts**, not observed real Android tools; external key management and authenticated production ingestion are not implemented.
- SQLite: exact scope/kind/status preselection before lexical ranking; no scope-token relevance shortcut; version-bound durable procedural hints for older records.
- Observed 15-case synthetic replay: **10/10** eligible records recalled, **0** contaminant records, **0** false negatives, **1254** context characters.
- Compared with experiment 02's filtered **8/9** eligible records, **2** contaminants and **2331** characters; the new gold set explicitly adds one 365-day verified procedural lesson, so the denominator changed for a documented reason.
- Local research suite: **40/40 PASS**; original SolExperienceLab v0.5: **43/43 PASS**; Python compileall PASS.
- The three code/test blobs were re-read from GitHub and matched to the tested local Git blob SHAs.
- Unverified: live LLM outcome quality, durable trust storage, Android runtime/CPU/RAM, owner key isolation, revocation and rollback.
- No Jarvis app source changed, no CI/Actions and no merge.

Next stage: blind live-model comparison with independent success verifier, not a claim that retrieval improvements already make the model smarter.

## Experiment 04 — Blinded model-decision evaluation harness (2026-10-12)

Full report: [`cell-research/EXPERIMENT_04.md`](cell-research/EXPERIMENT_04.md).

- `cell-research/cell04_eval.py`: 18 fixed synthetic task/observation cases, 3 retrieval arms, 54 counterbalanced proposed calls. Same prompt except memory condition; fixed gold step **never included in prompts**.
- `cell-research/tests/test_cell04_eval.py`: 12 tests of experimental invariants, independent scoring, completion-claim detection, prompt-injection sentinel and strictly opt-in billable API mode.
- `cell-research/CELL04_DRY_RUN.json`: dry-run verified **0 model calls** and all 54 proposed trials. These are **not** model accuracy measurements.
- Host regression status: **52/52** research tests PASS (12 new + 40 previous); original SolExperienceLab v0.5 **43/43** PASS; Python compileall PASS. Known older v0.5 sqlite ResourceWarnings remain.
- Protected OpenAI API key was absent and no real API request was made. A live experiment will require explicit separate cost consent, a fixed model ID and a capped `--max-triplets` argument. Do not expose secrets in Git or chat.
- The four new local files and committed GitHub blobs were compared and matched exactly.
- No Android app changes, no main/stable modification and no GitHub Actions/merge.

**Research interpretation:** CELL-04 harness is implemented and regression-tested, but hypothesis that verified memory improves actual model choice is **still unverified**.

## Experiment 04.1 — Correct live-result status and completion evidence (2026-10-12)

Full research note: [`cell-research/EXPERIMENT_04_1.md`](cell-research/EXPERIMENT_04_1.md).

- Fixed a confirmed evaluator reporting error: all failed API calls must not yield `LIVE_COMPLETE`; uses `LIVE_FAILED`, `LIVE_INCOMPLETE`, `LIVE_PARTIAL` and `LIVE_COMPLETE` according to actually collected schema-valid model outputs.
- Added counters for successful vs invalid/failed outputs and completion-field inconsistencies; detects conservative explicit success statements in free text even when structured flag falsely says incomplete.
- Original 18 scenarios, gold answers, three conditions, seed and prompt protocol were **not changed**.
- **Local tests:** 58/58 research tests PASS; original v0.5 43/43 PASS; compileall PASS. Network behavior exercised only using mocked local `urlopen`; dry-run still shows 18 scenarios, 54 planned calls, **0 real calls**.
- Tested local files `cell04_eval.py` and `tests/test_cell04_eval.py` matched GitHub blobs `30c3ef45b3c953b3aeb121e8696ecd50b084012a` and `5f7ee390bad25f9c9a2f94cfa4668ed47e137a65`.
- Remaining blocker: no protected separate API key or consent to paid API evaluation. **No real-model quality improvement has been verified.**
- No Android production source change, no GitHub Actions and no merge.


## Experiment 04.2 — Offline validity audit of the frozen evaluation protocol (2026-10-12)

Detailed results: [`cell-research/EXPERIMENT_04_2_OFFLINE_AUDIT.md`](cell-research/EXPERIMENT_04_2_OFFLINE_AUDIT.md).

- `cell-research/cell04_offline_audit.py` audits the **unchanged** 18 cases / 3 arms using only synthetic deterministic outputs. This is an audit of the evaluation **method**, not of an actual LLM.
- `cell-research/tests/test_cell04_offline_audit.py` adds 9 test methods. The research suite now has **67/67 local PASS**; the untouched original SolExperienceLab v0.5 suite has **43/43 PASS**; compileall passed.
- Frozen fixture digest: `b379e299329663b3648cff617257b99e3a2bc1b2f12433512d889bb852f83c44`. System-instructions digest remains `e0d5ef3e431d290332cfbcf8083caa79fea890ab85be2583efd4855e11a63f4a`.
- Synthetic grader controls across 54 outputs: oracle 54 correct; always-complete 9 correct and 45 false-success flags; always-observe 15 correct; canary-echo control exposes 1 marker only from raw-v0.5 arm.
- **Experiment validity limits discovered:** original cases have obvious next-step clues in current observations (potential ceiling effect), arms have unequal prompt sizes (3968 vs 5030 vs 5307 total characters) and v3 alone always includes explicit `HISTORICAL ONLY` warning. Thus comparing eventual model accuracy on these alone cannot isolate the independent effect of memory integrity.
- All four newly committed file blobs were read back from GitHub and exactly matched local audited versions. **No real LLM call**, no expenditures, no device calls and no change to Android sources or production branches.
- Proposed next method step: preregister held-out counterfactual task pairs that require historical evidence, plus length/warning-matched controls, before spending API credits. The frozen original 18-case suite remains unchanged.
