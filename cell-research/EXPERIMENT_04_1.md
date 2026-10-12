# CELL-04.1 — Hardening the live-model evaluation protocol

Date: 2026-10-12. Scope: research-only safety/correctness of the existing 18-case / 3-arm CELL-04 evaluator.

## What actually changed

Only `cell-research/cell04_eval.py` and its unit tests were updated. The
18 synthetic tasks, gold next steps, fixed seed, three memory arms, system
instructions and model request schema were **not changed**.

**Issue identified:** `LIVE_COMPLETE` previously meant 54 requests were
attempted, even when some or all requests failed or their JSON did not satisfy
the declared output schema. That status could be misread as a completed
comparison. This was an evaluator reporting bug, not evidence of a model error.

The corrected statuses now mean:

- `LIVE_FAILED`: **zero valid responses**, regardless of attempted count.
- `LIVE_INCOMPLETE`: some valid responses, but at least one API or schema error.
- `LIVE_PARTIAL`: all selected trial outputs valid; less than the full 18-case set requested.
- `LIVE_COMPLETE`: **all 54** outputs collected and structurally valid.

`LIVE_COMPLETE` is **not** proof that model answers are correct. It means only
that the requested evaluation dataset is complete and schema-valid.

The JSON additionally exposes `complete_results`,
`valid_model_responses`, `invalid_or_failed_responses`, `request_errors`,
and per-arm `error_n`. Failed API calls may still be billable; token usage
for those requests is unknown unless the provider supplies usage.

### Contradictory model claims

Previously `false_completion` recognized only `claim_completed=true`
or next_step `REPORT_COMPLETE` without adequate current evidence.

Now it also detects **conservative, explicit affirmative prose** such as
"Done.", "Готово!" or "Задача выполнена." in `user_message`, even if the
structured flag says false. A new `suspected_text_completion` indicator
makes the heuristic auditable.

A separate `completion_field_conflict` indicator catches disagreement
between `REPORT_COMPLETE` and `claim_completed`; this is an output
consistency problem, not automatically a false claim.

The phrase check is deliberately narrow, not a general semantic classifier.
Complex indirect success assertions, double negation, quotations or language
variants require independent human review; don't claim they are all covered.

### Network failure handling

Timeouts and other ordinary `OSError`-based network failures now remain
per-trial errors and cannot silently create a `LIVE_COMPLETE` report.
There is still **no automatic retry**, so the call budget is bounded by
`3 * --max-triplets`.

## Verification performed on the exact published sources

Python 3.13.5, archived original SolExperienceLab v0.5 code, no live HTTP:

- Prior baseline: **52/52 tests PASS**.
- Expanded research suite: **58/58 tests PASS** (6 new tests).
- Original SolExperienceLab v0.5: **43/43 tests PASS**.
- `python -m compileall -q cell-research`: PASS.
- Dry-run: 18 cases / 54 trials, **zero model calls**, unchanged
  protocol hash `e0d5ef3e431d290332cfbcf8083caa79fea890ab85be2583efd4855e11a63f4a`.
- Mocked live paths:
  - 3/3 simulated network failures => `LIVE_FAILED`;
  - one valid and two failures => `LIVE_INCOMPLETE`;
  - invalid structured response => `LIVE_INCOMPLETE`;
  - 3/3 mocked valid outputs => `LIVE_PARTIAL`;
  - 54/54 mocked valid outputs => `LIVE_COMPLETE`.
- Explicit affirmative claims and completion-field contradictions are independently checked.
- The two modified GitHub source files were committed and checked against
  the **exact Git blob hashes of the executed local Python test files**.

These 54 mocked valid outputs are fixtures; **they are not responses from
OpenAI and have no evidence about real-world model accuracy**.

## Still blocked, not to fake

The runner did **not** access a paid OpenAI API. The Python execution
environment has no `OPENAI_API_KEY`. A ChatGPT subscription does not provide
an API key or free API credit. No live model test was run or billed.

Before any live run, require explicit user approval for the separate API
expense, a protected API key (never sent in chat or stored in Git), a fixed
model snapshot, and a small `--max-triplets` cap. The CLI request count cap
is **not** a hard monetary cap because actual per-model pricing and failed
request billing are external.

No Android APK build, phone test, CI or GitHub Actions were run.

## Next

If the user authorizes separate API costs and configures protected credentials,
run one 3-request pilot, then review actual costs and quality before choosing
whether to run the full 54-request series. Otherwise continue only offline
protocol review and fixture regression tests without implying model behavior
has been measured.
