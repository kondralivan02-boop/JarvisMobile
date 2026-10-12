# CELL-03 — Trusted Memory Retrieval (2026-10-12)

**STATUS: IMPLEMENTED / LOCAL TESTED. NO LLM OR ANDROID RUN.**

Project: «Клетка», independent research. Source snapshot of JarvisMobile only. No modifications to Android app sources, no GitHub Actions.

## Problem

Experiment 02 identified three specific failures:

1. `source=run:...` was only a text string and could be forged.
2. A project/scope token alone could make an irrelevant record appear relevant.
3. Global lexical top-6 ranking displaced relevant records before a scope filter could inspect them.

Also, a blanket 30-day TTL discarded old but potentially useful procedural lessons.

## Implementation

- `cell-research/trusted_memory_v3.py`: a separate experimental adapter atop the unmodified original `SolExperienceLab v0.5` SQLite `ExperienceStore`.
- `cell-research/benchmark_trusted_v3.py`: replay of the same 15 synthetic scenarios as Experiment 02 with a new explicit durable-lesson rule.
- `cell-research/tests/test_trusted_memory_v3.py`: 19 new unit tests.

A v3 record requires an HMAC-SHA256 over the entire canonical episode, including text, scope, tags, source, timestamp and tool call IDs. The MAC is issued only if a caller supplies a trusted `TrustedEvidenceIndex` containing matching run, call IDs, scope and result status. A fake `run:` prefix alone cannot produce the MAC.

**Important trust limit:** the evidence index in these tests is a **synthetic fixture**. Production would require a protected runtime to build it from real tool receipts and protect the key outside the memory database and model input. This mechanism is not an end-to-end verified attestation system by itself.

Retrieval preselects exact `scope`, `kind=episode`, `status=evidence_backed` using parameterized SQL before local lexical ranking. It never treats scope-name overlap alone as relevance.

Older verified procedural lessons may survive for up to 730 days only when signed with an allow-listed lesson code and a matching `platform-epoch`; other episodes expire at 30 days in this test policy. Epoch mismatches are rejected even for recent records. Both horizons are **experimental policy values**, not established optimals.

Raw user/model text is never copied into model-facing historical hints. Positive and negative past outcomes are supported, but the context explicitly labels them *historical*, not present state.

## Results actually obtained

Environment: Python 3.13.5; original archived SolExperienceLab v0.5 SQLite `ExperienceStore`, synthetic fixtures.

| Measurement | Prior v2 | v3 |
|---|---:|---:|
| Synthetic scenarios | 15 | 15 |
| Accepted eligible history | 8/9 (old labeling) | **10/10** (includes explicit durable lesson) |
| Contaminants retrieved | 2 | **0** |
| Context characters, total | 2331 | **1254** |

The label set differs intentionally: the old 365-day lesson now counts as eligible when explicitly signed and version-compatible. These are not independent blind real-world datasets.

**Executed tests:**

- Research suite: **40/40 PASS** (14 v1 + 7 v2 + 19 v3).
- Original v0.5 suite: **43/43 PASS**.
- Python `compileall`: PASS.
- 15-scenario replay: gold 10, recalled 10, contaminants 0, false negatives 0.
- Three new files matched the exact GitHub Git blob SHA of the locally tested files.
- Real model invocations: **0**.
- Android and APK tests: **0**.

The v0.5 SQLite store itself emitted Python 3.13 `ResourceWarning` for unclosed connections during some runs; the research v3 read path closes its own connection. The historical store was not modified.

## Remaining weaknesses

- A compromised trusted signer/key can issue false attestation. MACs alone do not prove the true physical action happened.
- No Android Keystore, user/tenant key separation, revocation, rollback protection, production key rotation or persistent signed-index architecture has been evaluated.
- Lexical retrieval can miss semantic relevance.
- SQL pre-filtering still has a `max_scan=500` limit on newest records **within one scope**. It can starve older useful lessons in large stores.
- No measured mobile latency/RAM/energy cost, downstream model decision quality or privacy on real user data.
- This is external software adaptation, **not weight training**, subjective consciousness, or proof of improved autonomy.

## Reproduction

The original archived `SolExperienceLab v0.5` source must be available under `CELL_V05_SRC`:

```bash
export CELL_V05_SRC=/path/to/SolExperienceLab-v0.5/src
python -m unittest discover -s cell-research/tests -v
python -m compileall -q cell-research
python cell-research/benchmark_trusted_v3.py --v05-src "$CELL_V05_SRC" --output /tmp/cell-03-results.json
```

Original v0.5 requires Pydantic 2.x; run its `pytest` suite separately. If the historical archive is absent, report SKIP/BLOCKED for dependent integration tests rather than PASS.

## Next experiment

**CELL-04**: fixed live-model blinded comparison with no memory, original lexical retrieval and v3 trusted scoped retrieval. Independent task-level verifier and identical model/tool conditions. Report correct next action, repeated dispatch, false completion, privacy leakage, latency and real token use.

Until then, any claim of better LLM performance is **UNVERIFIED**.
