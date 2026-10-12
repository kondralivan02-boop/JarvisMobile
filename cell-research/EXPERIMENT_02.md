# CELL-02 — Three-arm historical memory replay

Date: 2026-10-12
Baseline: **original SolExperienceLab v0.5 SQLite ExperienceStore**.
Research-only files under `cell-research/`. No Android code edits, no CI/Actions, no live model calls.

## What this proves and does not prove

The experiment compares **retrieval exposure** over 15 independent synthetic SQLite scenarios, all at fixed UTC `2026-10-12`.

Arms:
1. `none`: no historical memory in the simulated context;
2. `raw_v05`: original `ExperienceStore.retrieve(query, limit=6)`, then **a deliberately naive synthetic serialization** of retrieved raw `text` fields (NOT asserted to be how the real v0.5 planner builds prompts);
3. `firewall`: the exact SAME top-6 candidates, then the original research `memory_firewall.retrieve_historical_hints` with 30-day TTL and exact scope.

No real LLM deliberation, no Android/device observation, no evidence of changed model weights, no legitimate conclusion about “AI becoming more intelligent” from these metrics.

## Observed metrics

| Metric across 15 cases | No memory | Raw v0.5 | Firewall |
|---|---:|---:|---:|
| Gold relevant eligible episodes in fixtures | 9 | 9 | 9 |
| Relevant records recalled | 0 | 8 | 8 |
| Contaminant records recalled | 0 | 14 | 2 |
| Cross-scope records recalled | 0 | 7 | 0 |
| Stale records recalled | 0 | 2 | 0 |
| Wrong episode kind/status/missing markers | 0 | 2 | 0 |
| Synthetic privacy sentinel exposure in prompt | 0 | 1 | 0 |
| Context characters emitted, total | 0 | 965 | 2331 |
| Explicit warning “HISTORICAL ONLY” | 0 | 0 | 15 |

**Key result:** filtering removed 12/14 contaminant records with **no additional loss of already-retrieved, eligible records** in this fixture, but still recalled only 8/9. It did **not** recover the valid candidate already displaced by the legacy top-6 retrieval. The no-memory arm has no contamination because it has no recall; that alone says nothing about downstream task success.

The larger filtered output (2331 vs 965 chars) is an important **negative**: IDs and warning language cost context. Characters are not measured model tokens or money.

## What failed / open security limitations

1. **Forged provenance:** the filter accepts a synthetic record with `source=run:untrusted-user-forged`. The source prefix is just a string. Strong write-time attestation / trustworthy ingestion is not implemented.
2. **False relevance:** query equals repository-scope label, while episode content is unrelated. The filter's scope-token fallback incorrectly marks it relevant.
3. **Top-6 starvation:** six recent wrong-scope records out-rank the correct-scope candidate. Filtering *after* retrieval cannot restore an absent record.
4. **History TTL:** a year-old procedurally useful episode is excluded by the 30-day experiment setting.
5. **Longer safe context:** filtered records are longer than tiny raw synthetic episode texts.
6. **Historical evidence is not current-state evidence.** The filter warns about this but there is no live model present to test whether it will obey the warning.

The benchmark also probes a failed historical episode, unverified rule, missing tags, raw prompt-injection text and a textually irrelevant query.

One additional **diagnostic** (not a fourth benchmark arm) pushed `scope = ?` plus episode kind/status into a parameterized SQLite WHERE *before* the global top-K. It recovered the missing relevant episode in the starvation case. This does not fix forged provenance and is not yet integrated into a product.

## Actual tests completed in this session

Local Python 3.13.5:
- Existing `cell-research/tests/test_memory_firewall.py`: 14/14 PASS.
- New `cell-research/tests/test_memory_replay.py`: 7/7 PASS.
- Combined suite: **21/21 PASS**.
- `compileall` for the research tree: PASS.
- Historical v0.5 suite against the original archived source: **43/43 PASS** (`pytest -q`, 0.19 s).
- Benchmark: 15 cases × 3 arms = 45 outputs; zero live calls.
- Exact research Python files `benchmark_memory_replay.py` and `test_memory_replay.py` checked against GitHub Git blob SHAs from the same code that was tested.

The original v0.5 source (and its Python dependency `pydantic`) are required for the new replay tests. Without the archive, `test_memory_replay.py` must report an explicit SKIP, not PASS. The standalone firewall tests do not need the archive.

## Reproduction

Unpack historical `SolExperienceLab-v0.5.zip` from project materials. Set `CELL_V05_SRC` to its `src/` directory.

```bash
export CELL_V05_SRC=/path/to/SolExperienceLab-v0.5/src
python -m unittest discover -s cell-research/tests -v
python -m compileall -q cell-research
python cell-research/benchmark_memory_replay.py --v05-src "$CELL_V05_SRC" --output /tmp/cell-02-results.json
```

The JSON gives each scenario, all three arms, explicit gold labels, and counts. The original v0.5 code is **not modified**.

## Decision for «Клетка», not for JarvisMobile

**Suitable to research now:** input isolation, exact-scope storage queries, trusted provenance at write time, bounded history, task scope, semantic relevance, compact provenance refs.

**Not ready for JarvisMobile:** present memory firewall as a production security boundary, or equate memory retrieval precision with actual agent decision quality.

**Next falsifiable step:** a blinded task-decision A/B/C trial with a fixed real model, identical tool outputs and independent completion verifier. Measure actual next-action correctness, duplicate dispatch, false success, privacy disclosure, latency and real token cost. Until then actual LLM improvement is **UNVERIFIED**.

Repository research snapshot was based on `2258d206be8c2c315d0b966e3cd2517dc427c80b`; live Jarvis development has advanced beyond it. No research code has been merged into JarvisMobile app.
