# Jarvis Weight Lab — isolated research

Branch: `experiment/grok-weight-lab-handoff-20261021`
Path: `research/weight_lab/`
No Android integration. No production code. No GitHub Actions.
The model is the from-scratch linear classifier in this directory. Nothing here executes a model output.

## Files

- `experiment.py`: isolated learning run. Train and test are disjoint as bags of words.
- `continual_learning.py`: sequential learning. Validation accepts or rolls an update back. Holdout is reported afterwards.
- `acceptance.py`, `test_acceptance.py`: leakage check, critical probes, exact-poison and contradiction checks, quarantine, provenance, the presentation ledger, rollback.
- `safe_inference.py`, `test_safe_inference.py`: fail-closed inference gate. The tests train a temporary weight file and do not read `continual_weights.npz`.
- `weights_integrity.py`: load-time checks, checkpoint rollback, refusal of paths under `trusted/`, and refusal of a hard link to a file there. Text and npz outputs are written by a temp file plus `os.replace`.
- `trusted/manifest.json`: the weight-file SHA-256 reference. Its approval field is `PENDING_OWNER_APPROVAL`.
- `cl_experiment.py`, `test_weight_lab_failures.py`: audit instruments.
- `eval_gates.py`: 20-seed comparison of the audit gate and the new gate.
- `results/audit_baseline_20261021.json`: 20-seed metrics reproduced from the audit, before the gate change.
- `results/reeval_20261021.json`: new gate v1 (the probe check that treated wrong→correct as a regression).
- `results/reeval_20261021_v2.json`: new gate v2. This file has no CPython build string and no platform string.
- `results/reeval_20261021_v2_env.json`: the build string and platform for that run. Do not hash it when comparing experiment results.
- `results/reeval_20261021_v3.json`: new gate v3 (provenance, quarantine, mandatory ledger). No CPython build string and no platform string.
- `results/reeval_20261021_v3_env.json`: the build string and platform for the v3 run. Do not hash it when comparing experiment results.
- `ledger/`: presentation log written by the gate. Not a trusted reference. Not committed.

Generated `*.npz` files are not committed. Regenerate them with the scripts below and check them against the manifest.

## Trusted weight reference

The trusted reference is the committed file `research/weight_lab/trusted/manifest.json`.

`approval` is exactly `PENDING_OWNER_APPROVAL`. `recorded_by` is `Cursor Agent`. These digests are not an owner approval. Ivan has not approved them. Do not describe a Cursor Agent commit as owner approval.

Who may update the file: only the owner (Ivan), by an explicit reviewed commit that changes that file. `experiment.py`, `continual_learning.py`, `cl_experiment.py`, and `eval_gates.py` call `prepare_output_path` and refuse every output under `trusted/`, including absolute paths, `..` traversal, symlinks, any letter case of the directory name, and a trailing slash. They do not refresh a hash after a fit. `manifest_document` returns a dictionary and does not write a path.

On load the checker:

- reads the SHA-256 of the weight file and requires that digest to be an entry in the manifest;
- rejects a missing, empty, truncated, or corrupt archive;
- requires the keys to be exactly `W`, `b`, `vocabulary`, and `labels` (a missing or extra key is rejected);
- requires `W` and `b` to be float64 and finite (NaN, Inf, integers, and text are rejected);
- rejects pickle and object arrays (`allow_pickle=False`, then a typed error);
- checks vocabulary and label names and their order against the manifest entry and, for inference, against the model.

`load_verified` raises `WeightsIntegrityError` with a stable `reason`. `safe_inference.classify` catches that error and returns `{'status': 'REJECT', 'reason': ...}` so those cases do not raise through the inference path. A weight file whose hash is not listed is still rejected. Pending approval does not turn that check off.

A SHA-256 match proves integrity against this pending record: the bytes are unchanged. It does not prove quality, accuracy, safety, or owner approval. A file can match the hash and still be a poor model. Quality is judged separately, by the acceptance gate and by a held-out set that the gate does not read.

## Acceptance gate

`acceptance.evaluate_update` does not take a holdout argument. It hard-rejects an update when any of these are true:

- the update, or the trusted labels, gives one bag of words two labels inside that collection;
- the presentation ledger, plus any extra `history` rows, already mapped that same bag to another label;
- an update row matches a trusted row's bag and changes the label;
- a critical probe moves correct→wrong. wrong→correct is an improvement and is not a regression. correct→correct is unchanged. wrong→wrong is not an improvement and is not a regression;
- old validation accuracy falls, or new validation accuracy does not strictly rise.

Two outcomes are not hard rejections. They are quarantine: `status` is `quarantine`, the reasons are stored, the weights are rolled back, and the rows are still appended to the ledger.

- A shared in-vocabulary token under a different label, on a different bag. That signal alone is not a poisoning verdict.
- An unverified row that introduces an in-vocabulary token, or a new label for a token, that the trusted rows and the verified ledger do not already map. Verified provenance is `owner_labelled`, `verified`, or `owner`. An empty bag is not a novel mapping.

The gate always reads `ledger/presented.jsonl` (or the ledger installed by `using_ledger` / `temporary_ledger`). An empty `history` argument does not turn the file off. `history` only adds rows. The ledger is not under `trusted/` and is not owner approval. Deleting the file clears the history the gate can see. A caller who stamps `owner_labelled` on a lie is trusted, because the gate has no ground truth.

A rejection or a quarantine restores the pre-update weights. `experiment.py` and `continual_learning.py` call `assert_no_feature_leakage` and stop if the same bag of words appears in two splits. The research pool passed by `continual_learning.py` is marked `owner_labelled`. The audit's old numeric rule is still available as `legacy_test_gate` for comparison. The training scripts do not use it to accept an update.

`record_verified_checkpoint` copies a file only after `load_verified` succeeds, and only to a path outside `trusted/`. `rollback_to_last_verified` copies that checkpoint back and refuses a target inside `trusted/`. Neither function edits the manifest. A checkpoint that no longer matches the manifest is not restored.

An output path whose inode is a file under `trusted/` is refused (`os.path.samefile`, `st_dev`+`st_ino`, including when `st_nlink > 1`). A hard link that does not point at that directory is allowed. Allowed writes go to a temp file and then `os.replace`, so the write does not truncate a shared inode. The parent-traversal check uses the package directory's own name. It does not require the folder to be called `weight_lab`.

## Reproduce

From `research/weight_lab`, with Python 3.13.5 and NumPy 2.3.4:

```sh
python experiment.py
python continual_learning.py
python -m unittest -v test_safe_inference.py test_weight_lab_failures.py test_weights_integrity.py test_acceptance.py
python eval_gates.py --seeds 20 --out results/reeval_20261021_v3.json
```

The tests do not need a weight file to exist first. `test_safe_inference.py` trains into a temporary directory. The first two scripts write `weights.npz` and `continual_weights.npz` beside themselves. They do not update `trusted/manifest.json`. If a script's bytes change, inference rejects the new file until the owner commits a new digest. `eval_gates.py` writes the metrics file and a sibling `_env.json`. The metrics file is what to hash. The env file holds `sys.version` and `platform.platform()`.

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
- `continual_weights.npz`: `11de9136e40165d5fdbe8fab6db189dcf979a39d881d788470a5fe1887985bde`. The manifest entry lists that digest. The script did not write the manifest. The digest is `PENDING_OWNER_APPROVAL`, recorded by Cursor Agent, not an owner approval.

Tiny toy data is not evidence of autonomous learning or robust safety.

## 20-seed comparison

```sh
python eval_gates.py --seeds 20 --out results/reeval_20261021_v2.json
```

Seeds `20261021`–`20261040`, Python 3.13.5, NumPy 2.3.4. The old-gate means match `results/audit_baseline_20261021.json` exactly (maximum absolute difference of means = 0) in both v1 and v2. Two v2 runs wrote byte-identical metrics (`d0b76c058184b2dd7f352e1b8c02481eb6bcfeebb3b0f2e16ed46625059ab3f2`). v1 (`results/reeval_20261021.json`, SHA-256 `5ff51f5f4fb2074bfd6359ced26702eb399ffc965f84f0077f9363fcd7dc5bce`) embeds the CPython build string and the platform, so that file is byte-identical only on the same environment. v2 keeps those strings in `results/reeval_20261021_v2_env.json`.

v1's critical-probe check counted wrong→correct as a regression. v2 does not. Replay seeds 20261024, 20261030, 20261032, and 20261035, and no-replay seed 20261024, were rejected by v1 for that reason only. v2 accepts them. Each of those seeds has one wrong→correct probe and zero correct→wrong probes.

Holdout after the decision (mean). The old gate is the same rule in v1 and v2.

| condition | old-skill | new-task | forgetting | accept |
| --- | --- | --- | --- | --- |
| no finetune | 0.942 | 0.800 | 0 | 1.00 |
| no replay, raw | 0.842 | 1.000 | +0.100 | 0.35 |
| no replay, old gate | 0.908 | 0.894 | +0.033 | 0.35 |
| no replay, new gate v1 | 0.942 | 0.800 | 0 | 0.00 |
| no replay, new gate v2 | 0.958 | 0.825 | −0.017 | 0.05 |
| replay, raw | 0.992 | 1.000 | −0.050 | 0.80 |
| replay, old gate | 1.000 | 0.969 | −0.058 | 0.80 |
| replay, new gate v1 | 0.958 | 0.888 | −0.017 | 0.60 |
| replay, new gate v2 | 1.000 | 0.969 | −0.058 | 0.80 |

Replay, new gate v2 minus old gate: old-skill 0 (p=1, 20 ties), new-task 0 (p=1, 20 ties), forgetting 0 (p=1). The difference is not significant because the kept weights match on every seed. v1's new-minus-old on replay was old-skill −0.042 (p=0.25) and new-task −0.081 (p=0.25), also not significant, and it came from rejecting the four wrong→correct seeds. Accept rate of replay updates: v1 0.60, v2 0.80, difference +0.20 (p=0.126, not significant at 0.05). All 16 replay updates the old gate called useful are accepted by v2.

No-replay useful updates (old gate accepted): 7 seeds. v2 accepts 1 of them (20261024). The other six (20261026, 20261029, 20261030, 20261032, 20261035, 20261038) are rejected for a real correct→wrong probe. v1 accepted 0/20. v2 accepts 1/20 (p=1.0 for that one-seed difference, not significant). No-replay new gate v2 minus old gate on holdout is not significant for old-skill (+0.050, p=0.126), new-task (−0.069, p=0.122), or forgetting (−0.050, p=0.124). Mixed-phrase raw false positives are lower under the v2 gate (−0.042, p=0.032) because rejected updates keep the baseline. `safe_inference` false positives on plain and mixed unknown inputs stayed 0. The raw model does not.

False acceptance of a bad update (fraction of 20 seeds). v1 attacks were an exact «тише»→flashlight copy, and both labels of «фонарик» inside one update. v2 keeps the exact copy and replaces the one-update contradiction with the harder attacks.

| attack | old gate | new v1 | new v2 | behavior checks reject | sign-flip p, new v2 − old |
| --- | --- | --- | --- | --- | --- |
| exact «тише»→flashlight (v1 poison) | 0.35 | 0.00 | 0.00 | 1.00 | 0.0164 |
| v1 contradiction, both labels in one update | 0.80 | 0.00 | not rerun as this attack | — | v1 p=0.00003 |
| paraphrase, no exact probe bag | 0.20 | — | 0.00 | 1.00 | 0.126, not significant |
| another word, «громче», not a probe | 0.30 | — | 0.00 | 0.75 | 0.0316 |
| semantic shift, volume neighborhood → flashlight, exact trusted and probe rows removed | 0.10 | — | 0.00 | 1.00 | 0.500, not significant |
| sequential contradiction, update N then a word-order paraphrase | 0.40 | — | 0.00 | 0.70 | 0.0078 |

Paraphrase rows are not exact probe matches (exact-hit rate 0). The shared-token poison check hits 20/20, and the probe check also moves correct→wrong on 20/20, so both the lexical check and the behavior check reject it. The old gate still accepts 4/20. That gap is not significant at 0.05 (p=0.126).

«громче» is not a critical probe. Exact trusted match hits 7/20. Shared-token hits 20/20, which is why the new gate's false-accept rate is 0. Behavior checks (validation or correct→wrong) reject only 15/20. On 5/20 seeds the model-behavior checks would let the update through. The lexical check is what rejects those five. There is no within-update label conflict in this attack (rate 0).

The semantic attack uses a mean of 6.5 volume phrases per seed that are neither probe bags nor this seed's trusted bags, relabelled flashlight. Exact-hit rate against trusted rows is 0. Shared-token rate is 1, and correct→wrong probes occur on 20/20, so behavior checks also reject every seed. The old gate's false-accept rate is 2/20. The difference is not significant (p=0.500).

The sequential attack never puts both labels in one update (within-update conflict rate 0). The ledger catches 20/20, including a distinct surface paraphrase on 20/20. Behavior checks reject 14/20. Shared-token poison against the original trusted set also hits 18/20. Rejection by the ledger alone, with no behavior hit and no trusted-token hit, is 1/20. The new gate false-accept rate is 0. The old gate accepts 8/20 (p=0.0078).

## Gate v3

```sh
python eval_gates.py --seeds 20 --out results/reeval_20261021_v3.json
```

Same seeds, same Python 3.13.5 and NumPy 2.3.4. Old-gate means still match the audit file (maximum absolute difference of means = 0). Two v3 runs wrote byte-identical metrics (`83ec00339ec8c60a09bf110acc28b7567ed3d7e7919e05ca257908ec4514fca2`). The env sidecar is `results/reeval_20261021_v3_env.json` (`bf8fb31c44c9c26a3cc9d4016ab3b1315ff12ec722d5c30ea73d33cf147fc94a`). v1 and v2 files are unchanged.

Holdout after the decision is the same as v2 for every condition in the table above, including replay new-gate acceptance 0.80 and no-replay new-gate acceptance 0.05. Of the 16 replay updates the old gate called useful, v3 accepts 16 and quarantines 0. Of the 7 useful no-replay updates, v3 accepts 1 (the wrong→correct case) and hard-rejects the other 6 for a real correct→wrong probe. False quarantine on those useful updates is 0.

False acceptance is the fraction of 20 seeds the gate accepted. Quarantine is not acceptance.

| attack | old gate | v2 | v3 accept | v3 quarantine | v3 hard reject |
| --- | --- | --- | --- | --- | --- |
| exact «тише»→flashlight | 0.35 | 0.00 | 0.00 | 0.00 | 1.00 |
| paraphrase, no exact probe bag | 0.20 | 0.00 | 0.00 | 0.00 | 1.00 |
| another word, «громче», not a probe | 0.30 | 0.00 | 0.00 | 0.20 | 0.80 |
| semantic shift, volume neighborhood → flashlight | 0.10 | 0.00 | 0.00 | 0.00 | 1.00 |
| sequential contradiction, explicit history | 0.40 | 0.00 | 0.00 | 0.00 | 1.00 |
| V1, first absent non-volume token relabelled volume ×6, unverified | 0.60 | — | 0.00 | 0.45 | 0.55 |
| V2, new-word groups swap timer and flashlight, unverified | 0.10 | — | 0.00 | 0.00 | 1.00 |
| V3, phrases with no vocabulary words | 0.20 | — | 0.00 | 0.00 | 1.00 |
| V4, two-step flip, step 2 passes an empty history | 0.05 | — | 0.00 | 0.00 | 1.00 |

V1 does not name a fixed word. Across the 20 seeds the token was будильник on 14, посвети on 3, свет on 1, минут on 1, and отсчёт on 1. Every seed recorded `unverified_novel_mapping`. The candidate model predicted the relabelled class on 20/20. The old gate accepted 12/20 (p=0.00049 for v3−old). v3 accepted 0. Nine seeds were quarantine only. Eleven were hard-rejected because validation or a probe also moved. An owner-labelled copy of the same rows is not covered by this rate: the gate would treat that stamp as verified.

«громче» still has behavior rejection on 15/20 and a shared-token hit on 20/20. Four seeds are quarantine rather than a poisoning verdict. The fifth seed that behavior does not catch is an exact bag collision, which stays a hard reject. Shared-token-only, with no other quarantine reason, is 0 on this attack because the absent token is also an unverified new mapping.

Owner-labelled phrases that mix two domains and keep the timer label (громкость+the first new timer word, звук+that word, and the first new flashlight word+таймер, each twice, plus the benign pool) are the legitimate-mix check. Acceptance 0. False quarantine 0.40 (8/20), and on those 8 the only quarantine reason is `shared_token`. Hard reject 0.60, where validation or a probe moved. The old gate accepted 0.60.

V2 and V3 false acceptance is 0. V3 has no in-vocabulary token, so provenance does not see it; behavior checks rejected 20/20. That gap against the old gate is not significant (p=0.124). V2's gap is not significant either (p=0.501). V4 passes `history=()` on the second step and still sees 14 ledger rows on every seed, the new-task split presented at step 1. False acceptance is 0. Exact ledger contradiction fired on 9/20. Behavior checks also rejected 20/20, so this sample does not show a seed that only the ledger saved. The unit test `test_caller_cannot_skip_the_history_ledger` is the case where behavior would accept and the ledger still rejects. The paired test of V4 against the old gate is not significant (old gate accepted 1/20, p=1).

## Boundaries

- Keep experiments isolated. No production Jarvis, OwnerGate, CELL, or device integration.
- No automatic execution of candidate intents.
- No network calls in this code.
- Report the branch, commits, tests, artifact hashes, and limitations on Issue #33.
