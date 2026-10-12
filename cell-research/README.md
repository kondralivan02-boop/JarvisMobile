# «Клетка» — Memory Retrieval Firewall (experiment 01)

**Status: implemented and locally tested as an isolated research adapter; NOT integrated with JarvisMobile or live OpenAI model.**

This experiment extends the `SolExperienceLab v0.5` **research**, not the Android product. All added code resides under `cell-research/`, without changes to Android Java/Kotlin, OwnerGate, manifests, production app or APKs.

## 1. Motivation and actual historical baseline

The archived `SolExperienceLab v0.5` source used an SQLite `ExperienceStore` with evidence-backed episodes. Its `retrieve(query)` ranks by lexical overlap, but does not constrain retrieved records to an exact requested scope or reject old episodes.

This was **inspected in the real v0.5 source**, not inferred from an LLM description. The archive remains a separate historical research artifact; its full source is not duplicated in this Git branch.

The task distinction:

- Verified *historical experience* can inform a future plan.
- It cannot prove *current* Android or GitHub state without new evidence.
- A verified failed attempt is useful experience about a failure, **not** proof of success.

## 2. Experimental adapter

`memory_firewall.py` accepts raw v0.5 `ExperienceRecord` objects (or dictionaries) and returns only bounded historical hints.

It enforces:

- exact scope match;
- episode kind and evidence-backed status;
- `run:` source and `historical-only` / `verified-episode` markers;
- unambiguous success/failure outcome, both retained for learning;
- fixed v0.5 episode-ID shape;
- configurable maximum age, record count, scan count and context length;
- only four preapproved procedural lesson-code translations;
- no raw episode text, user statement, source/scope string, tool response or action arguments in model-facing output;
- explicit `HISTORICAL ONLY` label.

These are retrieval **filters**, not integrity signatures or a replacement for current-run `EvidenceGuard` and `CompletionVerifier`.

## 3. Reproducible execution and observed results

Python 3.13.5 was used locally on 2026-10-12.

Standard-library-only research tests:

```sh
python -m unittest discover -s cell-research/tests -v
python -m compileall -q cell-research
```

Result observed in the isolated workspace: **14 tests PASS**, including 2,000 seeded scope/staleness combinations. `compileall` passed.

The historical complete v0.5 suite, run separately against the actual extracted archive with pydantic 2.13.5 / pytest 9.0.2, returned **43 passed**. Its `ExperienceStore` subsystem's three existing tests also passed.

The comparison uses `ExperienceStore` from the historical v0.5 source and four **synthetic** SQLite episodes:

```sh
python cell-research/compare_with_v05.py /path/to/SolExperienceLab-v0.5/src
```

Results observed against the archived source:

```text
SolExperienceLab v0.5 SQLite retrieval: 4/4 candidate episodes
Cell memory firewall: 2/4 accepted, wrong_scope=1, stale=1
Filtered hints: 1 historical success, 1 historical failure
Raw text absent from planner context: PASS
Integration experiment: PASS (synthetic fixtures, not a live LLM)
```

The test does **not** access GitHub, OpenAI, Android or an actual private user's memory. The names in fixtures are illustrative labels. There is no live agent outcome measurement.

## 4. Negative results and deliberate limits

1. **Filtering can lose useful history.** A year-old procedural lesson can still be valid. Thirty days is an experimental policy, not a scientifically established optimal horizon.
2. **No original text forwarded** avoids text leakage in the tested output, but loses semantic details that a planning model might need. Only a small allow-list of procedural hint codes remains.
3. `source=run:...` and `status=evidence_backed` are ordinary fields, **not secure attestations**. If an attacker can inject records into SQLite, this adapter does not authenticate them. Trust must be established at ingestion; historical v0.5 does not provide strict per-user ownership partitioning here.
4. Filtering follows the existing top-N lexical retrieval, so relevant low-ranked records may never reach it. Better retrieval should constrain SQL scope/status **before** ranking.
5. The study did not benchmark memory footprint, latency, LLM accuracy, false-success rates, encryption, deletion, retention, or A52 device performance.
6. The study does not show that agent weights changed or that the agent developed consciousness. Programmatic recall is not model training.
7. The comparison script depends on the separate historical v0.5 source and `pydantic` 2.x. It must fail clearly if that archive is unavailable; the 14 firewall unit tests are independent.

## 5. Next falsifiable experiment

On a fixed dataset, compare **no memory**, **unfiltered historical recall**, and **scope-bounded recall** using the *same* model/version, action interface, prompts, tool outputs and evaluation protocol. Measure next-action accuracy, duplicate dispatch, false success, privacy disclosure, false rejection of valuable old experience, and token budget. Until results exist, improved real agent reliability remains a **hypothesis**.

## 6. Operational separation

This research branch references the source snapshot of `feature/embedded-blackbox-diagnostics-20261012` at `2258d206be8c2c315d0b966e3cd2517dc427c80b`.

Jarvis's parallel experimental code has already moved beyond that commit, including `VoiceDiagnosticSession`; do not overwrite it with this snapshot. No automatic merge from `cell-research` to Jarvis. No GitHub Actions. No Android APK build was attempted.

## 7. Source links

- Research branch root: https://github.com/kondralivan02-boop/JarvisMobile/tree/research/cell-jarvis-snapshot-20261012
- Original v0.5 source file in previously provided SolExperienceLab archive: `src/sol_experience_lab/experience_store.py`
- Original v0.5 tests: `tests/test_experience_store.py`
- Source baseline reference: `2258d206be8c2c315d0b966e3cd2517dc427c80b`
- This experiment: `cell-research/memory_firewall.py`, `tests/test_memory_firewall.py`, `compare_with_v05.py`.
