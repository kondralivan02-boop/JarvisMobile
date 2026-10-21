# Jarvis Weight Lab — isolated research

Branch: `experiment/grok-weight-lab-handoff-20261021`
Path: `research/weight_lab/`
No Android integration. No production code. No GitHub Actions.
The model is the from-scratch linear classifier in this directory. Nothing here executes a model output.

## Files

- `experiment.py`: isolated learning run. Its original split still overlaps in bag-of-words features; that is recorded in the audit and fixed in a later commit on this branch.
- `continual_learning.py`: sequential learning with replay and rollback. The original gate still reads the reported test split.
- `safe_inference.py`, `test_safe_inference.py`: fail-closed inference gate and its original tests.
- `weights_integrity.py`: load-time checks and checkpoint rollback.
- `trusted/manifest.json`: the owner reference for weight-file SHA-256 values.
- `cl_experiment.py`, `test_weight_lab_failures.py`: audit instruments.
- `results/audit_baseline_20261021.json`: 20-seed metrics reproduced from the audit, before the gate change.

Generated `*.npz` files are not committed. Regenerate them with the scripts below and check them against the manifest.

## Trusted weight reference

The trusted reference is the committed file `research/weight_lab/trusted/manifest.json`.

Who may update it: only the owner (Ivan), by an explicit reviewed commit that changes that file. `experiment.py` and `continual_learning.py` do not write it. Training must not refresh a hash after a fit. `manifest_document` in `weights_integrity.py` returns a dictionary and does not write a path.

On load the checker:

- reads the SHA-256 of the weight file and requires that digest to be an entry in the manifest;
- rejects a missing, empty, truncated, or corrupt archive;
- requires the keys to be exactly `W`, `b`, `vocabulary`, and `labels` (a missing or extra key is rejected);
- requires `W` and `b` to be float64 and finite (NaN, Inf, integers, and text are rejected);
- rejects pickle and object arrays (`allow_pickle=False`, then a typed error);
- checks vocabulary and label names and their order against the manifest entry and, for inference, against the model.

`load_verified` raises `WeightsIntegrityError` with a stable `reason`. `safe_inference.classify` catches that error and returns `{'status': 'REJECT', 'reason': ...}` so those cases do not raise through the inference path.

A SHA-256 match proves integrity: the bytes are the ones the owner recorded. It does not prove quality, accuracy, or safety. A file can match the hash and still be a poor model. Quality is judged separately, by the acceptance gate and by a held-out set that the gate does not use.

`record_verified_checkpoint` copies a file only after `load_verified` succeeds. `rollback_to_last_verified` copies that checkpoint back over a rejected file. Neither function edits the manifest. A checkpoint that no longer matches the manifest is not restored.

## Reproduce

From `research/weight_lab`, with Python 3.13.5 and NumPy 2.3.4:

```sh
python experiment.py
python continual_learning.py
python -m unittest -v test_safe_inference.py test_weight_lab_failures.py test_weights_integrity.py
```

The first two scripts write `weights.npz` and `continual_weights.npz` beside themselves. They do not update `trusted/manifest.json`. If a script's bytes change, inference rejects the new file until the owner commits a new digest.

## Reference observations, not guaranteed outcomes

Audit reproduction on Python 3.13.5 and NumPy 2.3.4, before the later gate and split fixes, matched the earlier isolated run:

- `experiment.py`: 2/6 → 6/6 on the original split (4 of 6 test phrases were bag-of-words duplicates of training phrases).
- `continual_learning.py`: old 6/6 → 6/6; new 0/4 → 4/4; accepted true.
- `test_safe_inference.py`: 5 tests OK.
- `test_weight_lab_failures.py`: 24 tests OK against that original code.
- `weights.npz`: `8d6842971eba010adf67a3339efc541c5feb45748bbf36ea75f3511fb5e6770f`
- `continual_weights.npz`: `1b420b3ebc02b45b1ef8481938da22062d852a1fdfc54247b8845b8151062f95`
- `results/audit_baseline_20261021.json`: `3776610bf3d6d4d82d746ffcf30ddf99e80d9cab4814a3820277c352c1ca70f8`

Those figures describe the original split and the original gate. Tiny toy data is not evidence of autonomous learning or robust safety.

## Boundaries

- Keep experiments isolated. No production Jarvis, OwnerGate, CELL, or device integration.
- No automatic execution of candidate intents.
- No network calls in this code.
- Report the branch, commits, tests, artifact hashes, and limitations on Issue #33.
