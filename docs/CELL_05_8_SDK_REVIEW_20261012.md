# CELL-05.8 / Jarvis: independent SDK preflight — 2026-10-12

## Verdict and scope

**HOLD for enabling/integrating persistent memory; GO for the completed compile-only gate.**
No APK was assembled, signed or installed. No production, voice, OwnerGate or
CELL implementation was changed. This report does not supersede unseen issue
comments: reading issue #19 and all comments was **BLOCKED**, as documented below.

## Source identities verified from Git

- Preserved hearing branch: `feature/hearing-engine-20261012`,
  `2731cb8498136c79a7ededb3341f3e3599e53ed7`.
- Newer voice branch: `fix/hearing-offline-voice-20261012`,
  `f7651121b1893fc087b8db9558444113ca30362b`.
- Android source base used by preflight: `feature/agent-ui-phone-20261012`,
  `3b6f51bc741634633671c57396d73cdcd5c52de2`; app tree is identical to f765112.
- Preflight runner/documentation: `integration/cell-lab-compile-preflight-20261012`,
  `d5169a2800755b7cbec5290950dc09c7a700085f`.
- Latest CELL research: `research/cell-05-8-confirmed-cloud-receipts-20261012`,
  `9ec96a72ee99161d351505937ed35e2ed7e0f043`.
- Runner pins `3cb798acbe8bfa9f4424692a3a0b200f52ba4199` for CELL. Its entire
  `cell-research/android-memory` tree is identical to 9ec96a7 (checked Git diff).
  The later commit only changes the experiment report; no repinning was needed.
- Review-only branch: `review/cell-05-8-sdk-20261012`, based on d5169a2.
- Stable `fix/pr16-lab-lint-work-20261011` remains
  `dc8d3219936585c5e726c300be89f1c4d5dc37ff`.

Read AGENTS.md, DEVELOPMENT_RULES.md, PROJECT_STATE.json, CODEX_HANDOFF.md,
CELL_JARVIS_CODEX_HANDOFF_20261012.md, EXPERIMENT_05_8_CONFIRMED_CLOUD.md,
CELL_JARVIS_BRIDGE_PREFLIGHT_20261012.md, the A52 hearing checkpoint and actual
ledger, caller, bridge, port, mapper, writer, journal, factory and runtime sources.
Older global handoff/state documents contain obsolete checkpoints; the above
Git identities and executed commands are the evidence for this report.

## Executed checks

Command: `bash scripts/preflight_cell_android_compile.sh`, using the existing
Codex Android environment. No Actions, paid CI, Work project or old test matrix.

| Check | Actual result |
|---|---|
| contract_guard.py, cell05_3 | 7/7 pinned files match; no call-site drift |
| test_host.sh / ExperienceJournal | 18 PASS |
| test_host.sh / real Jarvis ledger | 6 PASS (includes expected negative gap demonstration) |
| test_host.sh / accepted bridge and queue | 16 PASS |
| test_host.sh / receipt port | 13 PASS |
| test_host.sh / CELL-05.8 confirmed CLOUD | 13 PASS |
| test_android_stub.sh | 4 PASS; NOT Android runtime |
| test_gcm_host.sh | 5 PASS; host provider, NOT AndroidKeyStore |
| test_journal_races.sh | 4 PASS: multi-instance, erase/append, orphan tmp, unrelated files |
| test_contract_guard.py | 6 Python tests PASS |
| :app:compileLabKotlin | BUILD SUCCESSFUL in 38s, 8 tasks executed |
| git diff --check | PASS |

Total: 79 named JVM/stub checks + 6 Python tests; no failed checks.
The confirmed-cloud race includes its existing 48 interleavings; no large stress
suite was added. JVM runner compiled the actual pinned Jarvis Action,
LocalActionEvidence, VoiceTaskTrace and TaskEvidenceLedger, not substitute models.

Toolchain actually used: JDK 17.0.12, Kotlin CLI 2.2.10, Android SDK platform
android-37.0, AGP 9.4.1, Gradle Wrapper 9.6.0. Seven candidate Kotlin files were
staged only under `app/src/lab/java/io/jarvis/mobile/cellresearch` in the runner's
disposable detached worktree. Tracked app diff was empty; main had no CELL hooks.
Gradle compiled those candidates with the real SDK. Source compilation is not
Keystore/device validation. The temporary worktree was removed by the runner.
No application/stable variant was modified.

Nonfatal warnings include deprecated Locale construction, data-class copy
visibility and Gradle deprecations. Android metrics initialization could not
write `/home/agent/.android/analytics.settings`; compilation still succeeded.

## Independent control-flow findings

- Ordinary LOCAL completion, confirmed CLOUD follow-up and ordinary CLOUD step
  are different ledger operations. CELL-05.8 correctly keeps native localResult
  for a confirmed CLOUD follow-up, checks the prior WAITING_CONFIRMATION state,
  and observes a newly accepted receipt under the same ledger monitor. Ordinary
  recordActionResult does not make the multi-step task terminal. Cancellation
  already accepted by the ledger prevents publishing a late receipt.
- The port is a future **replacement**, not an additional hook. Exactly once here
  means one native ledger call per port call, not crash-durable deduplication of
  arbitrary repeated cloud events. No call sites were connected in this review.
- OFF returns before journal/key construction; non-Lab returns before preferences
  access. Stub tests exercise these paths and preservation of native accounting.
  Enabling/clock/sink failures are isolated; the writer has bounded, nonblocking
  submission. This supports a passive optional observer, not an action authority.
- Persisted fields are bounded typed outcomes for flashlight/volume, IDs, route,
  timestamp and build reference. No utterance, action arguments, LLM text or owner
  material is persisted by these candidate classes. No retrieval feeds planning.
- GCM uses a provider-generated IV rather than a caller IV, consistent with the
  randomized-encryption requirement. Real AndroidKeyStore behavior is still
  untested. Host/stub PASS cannot establish key invalidation or device behavior.

## Risks, complexity and next gate

No confirmed implementation/compiler regression requiring a code fix was found
in this bounded pass. There are material integration risks:

1. The erase/append tests serialize journal operations, not the whole producer
   queue. Pending pre-erase events can be processed after an erase. Before adding
   a user delete control, define and test a queue/generation barrier. The current
   runtime facade does not expose an integrated delete operation.
2. Age cleanup occurs on journal access, not by a background deadline. OFF forbids
   journal IO, so ciphertext can remain while OFF. Do not promise unconditional
   timed physical deletion. File deletion also cannot guarantee NAND erasure.
3. One process-wide lock does not protect another process; key creation and
   session ownership must have a single, explicit application owner. Shutdown
   drains accepted work best-effort; it is not durable delivery.
4. GCM authenticates ciphertext, not freshness; old valid snapshots can be replayed.
   The journal is history, never proof of current Android state or consent.
5. Jarvis already has ledger, trace, runtime diagnostics and temporary speech
   diagnostics. CELL is defensible as a small optional encrypted history sink;
   another planner or permission/state authority would duplicate existing logic
   and increase lifecycle coupling without evidence of benefit. Keep the seam
   narrow and outside action authorization.
6. Whole-file hash guards are useful review tripwires, not semantic proofs. Many
   research checkpoints and stale global handoffs create integration ambiguity.
   Preserve a single explicit Android-base/CELL-source pair for each experiment.

Next permitted gate: isolated real Android instrumentation for OFF/non-Lab,
AndroidKeyStore GCM/key loss/storage failure and lifecycle/erase semantics,
followed by an explicit review of one optional receipt seam. **Not** enabling
memory, adding retrieval to commands, changing the voice engine or shipping APK.
A52 evidence for 2731cb8 is recorded in the repository/user handoff; no new device
session occurred here. ASR quality and cloud SSE failures remain separate issues.

## Preserved artifact and access blocker

`/workspace/artifacts/JarvisLab-hearing-owner-2731cb8.apk` was rehashed without
rebuilding: `84795ce88d3b7399313508b556e35e512c491440bf012d7afe1f59fa6c377823`.
The APK was not overwritten. No new APK exists for CELL from this task.

Issue read and comments via `gh api`: **Forbidden**. `api.github.com` is absent
from the environment's restricted allowed destinations. Without GH_TOKEN and
GITHUB_TOKEN, gh reports no stored login. The private issue web page returns 404.
Git HTTPS read/push works independently; it does not grant issue API access.
No token was requested or exposed and no access restriction was bypassed.
The full issue and latest comments remain unread; publication requires authorized
GitHub API access in this environment. Do not claim this report was posted until
the API confirms creation. A compact comment is saved with the report artifacts.
