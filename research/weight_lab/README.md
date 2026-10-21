# Jarvis Weight Lab — isolated research

Branch: `experiment/grok-weight-lab-handoff-20261021`
Path: `research/weight_lab/`
No Android integration. No production code. No GitHub Actions.
The model is the from-scratch linear classifier in this directory. Nothing here executes a model output.

## Files

- `experiment.py`: isolated learning run. Train and test are disjoint as bags of words.
- `continual_learning.py`: sequential learning. Validation accepts or rolls an update back. Holdout is reported afterwards.
- `acceptance.py`, `test_acceptance.py`: leakage check, critical probes, poison and contradiction checks, rollback.
- `safe_inference.py`, `test_safe_inference.py`: fail-closed inference gate and its original tests.
- `weights_integrity.py`: load-time checks and checkpoint rollback.
- `trusted/manifest.json`: the owner reference for weight-file SHA-256 values.
- `cl_experiment.py`, `test_weight_lab_failures.py`: audit instruments.
- `eval_gates.py`: 20-seed comparison of the audit gate and the new gate.
- `results/audit_baseline_20261021.json`: 20-seed metrics reproduced from the audit, before the gate change.
- `results/reeval_20261021.json`: the same seeds after the new gate, including bad-update false acceptance.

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

A SHA-256 match proves integrity: the bytes are the ones the owner recorded. It does not prove quality, accuracy, or safety. A file can match the hash and still be a poor model. Quality is judged separately, by the acceptance gate and by a held-out set that the gate does not read.

## Acceptance gate

`acceptance.evaluate_update` does not take a holdout argument. It rejects an update when any of these are true:

- the update, or the trusted labels, gives one bag of words two labels (contradiction);
- an update row matches a trusted row's features and changes the label (poison), including the fixed probe «тише» → volume being relabelled as flashlight;
- a fixed critical probe changes its predicted label or misses its human label;
- old validation accuracy falls, or new validation accuracy does not strictly rise.

A rejection restores the pre-update weights. `experiment.py` and `continual_learning.py` call `assert_no_feature_leakage` and stop if the same bag of words appears in two splits. The audit's old numeric rule is still available as `legacy_test_gate` for comparison. The training scripts do not use it to accept an update.

`record_verified_checkpoint` copies a file only after `load_verified` succeeds. `rollback_to_last_verified` copies that checkpoint back over a rejected file. Neither function edits the manifest. A checkpoint that no longer matches the manifest is not restored.

## Reproduce

From `research/weight_lab`, with Python 3.13.5 and NumPy 2.3.4:

```sh
python experiment.py
python continual_learning.py
python -m unittest -v test_safe_inference.py test_weight_lab_failures.py test_weights_integrity.py test_acceptance.py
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

Those figures describe the original split and the original gate.

On the leakage-free split, same Python and NumPy, seed 20261021:

- `experiment.py`: 5/9 → 9/9. The test list is not part of the training loop, so `weights.npz` stays `8d6842971eba010adf67a3339efc541c5feb45748bbf36ea75f3511fb5e6770f`.
- `continual_learning.py`: validation old 6/6 → 6/6, new 2/4 → 4/4, accepted. Holdout, printed only after that decision: old 6/6 → 6/6, new 2/4 → 4/4.
- `continual_weights.npz`: `11de9136e40165d5fdbe8fab6db189dcf979a39d881d788470a5fe1887985bde`. The owner manifest entry was updated in the commit that changed the split. The script did not write the manifest.

Tiny toy data is not evidence of autonomous learning or robust safety.

## 20-seed comparison

```sh
python eval_gates.py --seeds 20 --out results/reeval_20261021.json
```

Seeds `20261021`–`20261040`, Python 3.13.5, NumPy 2.3.4. The old-gate means match `results/audit_baseline_20261021.json` exactly (maximum absolute difference of means = 0). The JSON holds mean, sample std, 95% bootstrap CI, and sign-flip permutation tests. Its SHA-256 is `5ff51f5f4fb2074bfd6359ced26702eb399ffc965f84f0077f9363fcd7dc5bce`.

False acceptance of a bad update (fraction of 20 seeds). The new gate's difference from the old gate is significant at 0.05:

| attack | old gate | new gate | new − old | sign-flip p |
| --- | --- | --- | --- | --- |
| poison, and the candidate labelled «тише» as flashlight on 20/20 seeds | 0.35 (7/20) | 0.00 (0/20) | −0.35 | 0.0164 |
| contradictory labels (the «фонарик» probe stayed flashlight on 20/20; the rows still conflict) | 0.80 (16/20) | 0.00 (0/20) | −0.80 | 0.00003 |

Holdout after replay, new gate minus old gate: old-skill −0.042 (p=0.25), new-task −0.081 (p=0.25). Not significant at 0.05. Without replay the new gate accepted 0/20, because a critical probe or the validation check failed, and the kept weights match the no-finetune baseline on every seed (20 ties). Raw replay versus raw no-replay still retains more old-task holdout accuracy (+0.150, p=0.00009). Raw replay versus no finetune on that same metric is +0.050, p=0.19, not significant. `safe_inference` false positives on the unknown-input lists stayed 0; the raw model's false positives on mixed phrases did not.

## Boundaries

- Keep experiments isolated. No production Jarvis, OwnerGate, CELL, or device integration.
- No automatic execution of candidate intents.
- No network calls in this code.
- Report the branch, commits, tests, artifact hashes, and limitations on Issue #33.
