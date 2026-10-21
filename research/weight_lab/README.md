# Jarvis Weight Lab — isolated research

Branch: `experiment/grok-weight-lab-handoff-20261021`
Path: `research/weight_lab/`
No Android integration. No production code. No GitHub Actions.
The model is the from-scratch linear classifier in this directory. Nothing here executes a model output.

## Files

- `experiment.py`: isolated learning run. Train and test are disjoint as bags of words.
- `continual_learning.py`: sequential learning. Validation accepts or rolls an update back. Holdout is reported afterwards.
- `acceptance.py`, `test_acceptance.py`: leakage check, critical probes, exact-poison and contradiction checks, quarantine, provenance preflight, rollback. Caller strings are not confirmation.
- `ed25519.py`: RFC 8032 Ed25519 sign and verify, pure Python. No extra dependency. The learning code verifies; it does not store a private key. Public keys of small order, and the point `x = 0` with the sign bit set, are rejected.
- `owner_confirmation.py`, `test_owner_confirmation.py`: signatures over `{phrase, label, dataset_version, id}`, four append-only hash chains, a signed checkpoint with `sequence` and `prev_checkpoint_hash`, and a separate weight binding.
- `owner_tool.py`: offline owner utility. Training code does not import it. It writes a private key only outside the git repository. The sequence name is `lstat`'d before `realpath` (any symlink is refused). The parent directory is opened with `O_DIRECTORY | O_NOFOLLOW`, and the create and `os.replace` use that directory descriptor. A hard link (`st_nlink > 1`) or an inode that matches a git-tree file is refused, and a refusal after the write deletes the new file.
- `safe_inference.py`, `test_safe_inference.py`: fail-closed inference gate. The tests train a temporary weight file and do not read `continual_weights.npz`.
- `weights_integrity.py`: load-time checks, checkpoint rollback, refusal of paths under `trusted/`, and refusal of a hard link to a file there. Text and npz outputs are written by a temp file plus `os.replace`.
- `trusted/manifest.json`: the weight-file SHA-256 reference. Its approval field is `PENDING_OWNER_APPROVAL`.
- `trusted/owner_confirmation_key.json`: the lab public-key slot. Approval is `PENDING_OWNER_APPROVAL`. `public_key_hex` is null. No private key is in the repository.
- `trusted/ledger_checkpoint.json`: the lab chain checkpoint. Approval is `PENDING_OWNER_APPROVAL`. `signature` is null. Training code cannot write `trusted/`.
- `trusted/weight_binding.json`: the lab weight binding. Approval is `PENDING_OWNER_APPROVAL`. `signature`, `sequence`, `checkpoint_hash`, and `weights_sha256` are null. It does not approve the manifest hashes.
- `results/reeval_20261021_v5.json`: new gate v5 (activation is a separate owner signature; two-step attacks re-sign between steps). No CPython build string and no platform string.
- `results/reeval_20261021_v5_env.json`: the build string and platform for the v5 run. Do not hash it when comparing experiment results.
- `results/reeval_20261021_v6.json`: new gate v6 (proposal `weight_digest`, activation monotonicity, load-time binding check). No CPython build string and no platform string.
- `results/reeval_20261021_v6_env.json`: the build string and platform for the v6 run. Do not hash it when comparing experiment results.
- `results/reeval_20261021_v7.json`: new gate v7 (a pending key cannot downgrade an active binding; history must be a signed prev chain). The metrics file does not record a local `weights.npz` hash.
- `results/reeval_20261021_v7_env.json`: the build string, platform, and observed local weight-file hashes for the v7 run. Do not hash it when comparing experiment results.
- `results/reeval_20261021_v8.json`: new gate v8 (ledger checkpoint events block a placeholder rollback). The metrics file has no Python version and no local `weights.npz` hash.
- `results/reeval_20261021_v8_env.json`: Python version, build string, platform, and observed local weight-file hashes for the v8 run. Do not hash it when comparing experiment results.
- `results/reeval_20261021_v9.json`: new gate v9 (a present ledger must have four intact chains with one `chain_id`; data records cite an audit hash). The metrics file has no Python version and no local `weights.npz` hash.
- `results/reeval_20261021_v9_env.json`: Python version, build string, platform, and observed local weight-file hashes for the v9 run. Do not hash it when comparing experiment results.
- `cl_experiment.py`, `test_weight_lab_failures.py`: audit instruments.
- `eval_gates.py`: 20-seed comparison of the audit gate and the new gate.
- `results/audit_baseline_20261021.json`: 20-seed metrics reproduced from the audit, before the gate change.
- `results/reeval_20261021.json`: new gate v1 (the probe check that treated wrong→correct as a regression).
- `results/reeval_20261021_v2.json`: new gate v2. This file has no CPython build string and no platform string.
- `results/reeval_20261021_v2_env.json`: the build string and platform for that run. Do not hash it when comparing experiment results.
- `results/reeval_20261021_v3.json`: new gate v3 (provenance strings, quarantine, mandatory ledger). No CPython build string and no platform string.
- `results/reeval_20261021_v3_env.json`: the build string and platform for the v3 run. Do not hash it when comparing experiment results.
- `results/reeval_20261021_v4.json`: new gate v4 (Ed25519 confirmation, signed checkpoint). No CPython build string and no platform string.
- `results/reeval_20261021_v4_env.json`: the build string and platform for the v4 run. Do not hash it when comparing experiment results.
- `ledger/`: four append-only chains (`audit.jsonl`, `confirmed.jsonl`, `quarantine.jsonl`, `rejected.jsonl`) when a usable anchor is present. Gitignored. Not a trusted reference by itself. The anchor is the signed checkpoint under `trusted/`. The default lab anchor is pending, so the package ledger is not created.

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

`acceptance.evaluate_update` does not take a holdout argument. Caller strings `owner_labelled`, `verified`, and `owner` are not confirmation. The learning code cannot assign trusted status to itself. A row is confirmed only by an Ed25519 signature over the canonical JSON `{phrase, label, dataset_version, id}` (`dataset_version` is `weight-lab-20261021`; `label` is the category name). The public key that ships in `trusted/owner_confirmation_key.json` has `approval: PENDING_OWNER_APPROVAL` and `public_key_hex: null`. Until Ivan installs his public key and sets approval to `APPROVED` in a reviewed commit, signature checks are unavailable, every new mapping stays in quarantine, and no weight update is accepted. This commit is not that approval. The key is not Android OwnerGate and grants no device authority. HMAC is not used. Tests create an ephemeral key in a temporary directory outside this package and outside `trusted/`. `create_test_trust` refuses a path inside the package.

Provenance is checked before training (`preflight_provenance`, then `consider_update`). The gate does not read the active arrays during preflight. A research candidate, when training is allowed, is fit on a copy. The caller's arrays are left unchanged. `evaluate_update` never sets `accepted`. A check that passes behavior and row signatures is a proposal: `status` is `awaiting_owner_activation`, `accepted` is false, `promoted` is false, and `writes_active_weights` is false. Active weights change only when a later owner signature covers that decision and the SHA-256 of the new weights. The learning code does not produce that signature. `continual_learning.py` calls the pending lab anchor, so it does not accept the update and does not write `continual_weights.npz`. `candidate_out`, when passed, receives the sandbox candidate only.

The main path loads trust only from this package's `trusted/` directory. A caller `trust=` argument is `foreign_trust` and does not train. A `test_only` key is `test_key_rejected` on that path. Test context exists only as explicit `test_mode`. Test mode requires a trust directory outside the package, marks `trust_origin` as `test` and `test_only` as true, and does not write the package ledger or the package weights. `seal_test_proposal` can set `accepted` for an ephemeral key. `promoted` stays false. Every decision carries `key_fingerprint` (SHA-256 of the public key, or null when no key is loaded) and `test_only`. Rebinding `DEFAULT_KEY_PATH` does not redirect `default_trust()`: that function reads the directory of `owner_confirmation.py` on each call.

The gate hard-rejects an update when any of these are true:

- the confirmation anchor is missing, pending, a test key on the main path, a foreign `trust=`, forged, reused for a different payload, or the ledger, checkpoint, or weight binding fails verification (`owner_confirmation_unavailable`, `test_key_rejected`, `foreign_trust`, `forged_confirmation`, `reused_confirmation`, `ledger_integrity`, `ledger_truncated`, `checkpoint_rollback`, `checkpoint_stale`, `small_order_public_key`);
- the update, or the trusted labels, gives one bag of words two labels inside that collection;
- the intact audit chain, plus any extra `history` rows, already mapped that same bag to another label;
- an update row matches a trusted row's bag and changes the label;
- a critical probe moves correct→wrong. wrong→correct is an improvement and is not a regression. correct→correct is unchanged. wrong→wrong is not an improvement and is not a regression;
- old validation accuracy falls, or new validation accuracy does not strictly rise.

On the pending lab key the first bullet is `owner_confirmation_unavailable`. That path does not append to the package ledger, so `research/weight_lab/ledger/` is not created. Forged, reused, and broken-ledger decisions do not train even a sandbox copy. A chain that is longer than the signed checkpoint is `checkpoint_stale`: the gate does not append another decision on top of an unsigned tail. Cutting that tail back to the signed length removes the stale flag and still does not accept weights. Acceptance is a new checkpoint. A valid row signature does not override a contradiction, an exact poison row, a correct→wrong probe, a validation regression, or a broken ledger. It also does not by itself move active weights.

Quarantine (`status` is `quarantine`) rolls the active weights back. The rows go to the quarantine chain, not the confirmed chain. Rejected rows go to the rejected chain. Neither store is later read as trusted provenance.

- A shared in-vocabulary token under a different label, on a different bag, when that update row is not signed for that exact phrase and label. That signal alone is not a poisoning verdict. A valid signature of that phrase and label lifts this reason.
- An unsigned row whose bag and label are not already established in the trusted rows and in the checkpointed prefix of the confirmed chain, including an empty bag. A valid signature of that phrase and label lifts this reason. A stamp does not.

The ledger is four append-only hash chains. Each record stores `prev_hash` and its own SHA-256. Schema 2 of `trusted/ledger_checkpoint.json` also stores `sequence`, `prev_checkpoint_hash`, `weights_sha256`, and `decision_status` (`genesis`, `audit`, or `activation`). The checkpoint hash is the SHA-256 of the canonical JSON of the whole document, including the signature. `trusted/weight_binding.json` is a second owner-signed file (`purpose` `weight_lab_weight_binding_only`) with the same sequence, checkpoint hash, and weight hash. If the checkpoint verifies and the binding disagrees, the reason is `checkpoint_rollback` and the ledger is not intact. Truncation below the signed head is `ledger_truncated` and `ledger_integrity`.

What a valid checkpoint plus the binding guarantees: the signed prefix, the sequence, and that new weights are authorized only when the checkpoint names the `weight_digest` of the proposal it covers. An unsigned tail is not acceptance. Cutting it back to the signed length does not authorize the next update. Restoring an older signed checkpoint while the binding still names the newer one does not accept. Restoring an older checkpoint and the matching older binding, while leaving a later activation event in the ledger, is `activation_replay`. Two checkpoint records with one sequence, when both are in `checkpoint_history.jsonl`, are `checkpoint_fork`. Each history line stores the signed checkpoint. A gap in `prev_checkpoint_hash` (delete a middle checkpoint and recompute the unsigned `record_hash` chain) is `checkpoint_rollback`.

What this does not guarantee: an older `ledger_checkpoint.json`, the matching older `weight_binding.json`, and a ledger truncated to that pair (the four chains and `checkpoint_history.jsonl`) are locally indistinguishable from the real head. Replacing the key, the binding, and the checkpoint with the pending lab placeholders and deleting `ledger/` entirely is the same class: the checkpoint events are gone with the directory, and this process cannot tell that state from the lab path that never had a ledger. Replacing all four chain files with one mutually consistent older copy — including a genesis-only copy of every chain — is the same class. The process cannot see that the copy is older. The public key file is not part of that rollback. The weight file is not part of it either: the gate does not need the weights to call the shortened history intact. The same class covers a fork whose two checkpoints share a parent: delete one sibling, repair the unsigned `record_hash` chain, and the remaining signed `prev_checkpoint_hash` links are still continuous. That sibling is gone and this process cannot see it. There is no monotonic counter outside those files. `external_anchor_status()` is disabled on purpose. The owner chooses an external anchor (a protected git branch, a counter kept off this machine, or an append-only log this process cannot write). This code does not implement one, and it does not treat the local floor file beside the owner's private key as that anchor. Tracked files under `trusted/` make a rollback of the checkpoint and the binding a git diff. `ledger/` is gitignored. Because that three-part rollback cannot be detected inside the process, the absolute claim that deletion or substitution of history cannot bypass protection is not closed. The default path stays off: the lab key, checkpoint, and binding remain `PENDING_OWNER_APPROVAL`, with null key bytes and null signatures. This commit is not owner approval. `using_ledger` and `temporary_ledger` are not part of the gate. Tests must not delete the package ledger. There is no unlink API.

When the binding is active (the key is `APPROVED` and the checkpoint and binding verify), `load_verified` compares `weight_digest` of the loaded arrays with both files. A mismatch is `weight_binding_mismatch`. If the binding or the checkpoint is not pending (a signature, a sequence above 0, or a non-zero hash), or `checkpoint_history.jsonl` contains an activation, a missing, pending, or broken key is `trust_downgrade` and the load is refused. Deleting or corrupting the binding or the checkpoint while that history still contains an activation is the same refusal. One file cannot downgrade trust. If an audit, confirmed, quarantine, or rejected chain still contains a checkpoint or activation event, a missing or pending binding, checkpoint, or history is also `trust_downgrade`. If the `ledger/` directory exists and any of the four store files is a real hash chain, all four must verify, share one `chain_id`, and every non-genesis record in `confirmed`, `quarantine`, or `rejected` must cite a non-genesis audit `record_hash` (`audit_record_hash`). A missing file, an empty file, or a broken line is `trust_downgrade`, not a skip. An audit chain that is only its genesis line, while another chain still has records, is the same refusal. Deleting the whole `ledger/` directory, leaving the directory with all four store files absent, or replacing all four chains with one intact older copy, is the anchor gap above, not a separate load error. Bytes that never parse as a chain (the historical marker files, or a history file with no chain files) are not a chain and do not change the pending lab path. Inference returns `REJECT` and, when a last-verified copy exists, rolls the weight file back to it. While the lab key, checkpoint, and binding are all `PENDING`, the history has no activation, and the ledger directory is absent or holds no real chain, loading stays on the manifest hash alone and still accepts no new weights. An unreadable history file by itself does not change that pending path. `experiment.py` and `continual_learning.py` call the same check. Activation refuses a weight hash that is not the `weight_digest` stored on the proposal. A test seal refuses arrays whose digest is not that signed value and does not sign them. `owner_tool.py` prints that digest and the gate metrics before it signs, and it refuses a sequence less than or equal to the last sequence recorded beside the owner's private key, outside the repository. The sequence name is `lstat`'d before `realpath`; any symlink is refused, including a dangling symlink whose target is outside the tree. The parent directory is opened with `O_DIRECTORY | O_NOFOLLOW`. `fstat` of that descriptor refuses a directory inode that belongs to the git tree. The new file is created and installed with `os.replace` through that descriptor (`O_EXCL | O_NOFOLLOW` on the temporary name). A destination with `st_nlink > 1`, or whose `(st_dev, st_ino)` matches any file in the git tree, is refused. If a check after the write refuses, the file just created is deleted. The same directory descriptor is used for the seed, the public key, and a genesis working copy.

The weight hash the checkpoint names is `weights_digest`: SHA-256 of the canonical float64 arrays `W` and `b`, with the header `weight-lab-weights-v1` and their shapes. It is not the SHA-256 of the `.npz` file. The manifest still records the `.npz` file hashes, and those manifest entries are unchanged.

`experiment.py` and `continual_learning.py` call `assert_no_feature_leakage` and stop if the same bag of words appears in two splits. The audit's old numeric rule is still available as `legacy_test_gate` for comparison. The training scripts do not use it to accept an update.

`record_verified_checkpoint` copies a file only after `load_verified` succeeds, and only to a path outside `trusted/`. `rollback_to_last_verified` copies that checkpoint back and refuses a target inside `trusted/`. Neither function edits the manifest. A checkpoint that no longer matches the manifest is not restored.

An output path whose inode is a file under `trusted/` is refused (`os.path.samefile`, `st_dev`+`st_ino`, including when `st_nlink > 1`). A hard link that does not point at that directory is allowed. Allowed writes go to a temp file and then `os.replace`, so the write does not truncate a shared inode. The parent-traversal check uses the package directory's own name. It does not require the folder to be called `weight_lab`.

## Reproduce

Historical audit, v1, v2, and v3 files in this directory were recorded on Python 3.13.5 and NumPy 2.3.4. The v4 measurement on this branch was run with Python 3.12.3 and NumPy 2.3.4 (`PYTHONPATH` pointing at a NumPy 2.3.4 install). System NumPy 1.26.4 does not reproduce `weights.npz`. Python 3.13.5 was not available for the v4 run. Weight hashes and old-gate means still matched the recorded files under NumPy 2.3.4.

```sh
python experiment.py
python continual_learning.py
python -m unittest -v test_safe_inference.py test_weight_lab_failures.py test_weights_integrity.py test_acceptance.py test_owner_confirmation.py
python eval_gates.py --seeds 20 --out results/reeval_20261021_v4.json
```

The tests do not need a weight file to exist first. `test_safe_inference.py` trains into a temporary directory. `experiment.py` writes `weights.npz` under the directory it is given, or beside itself. `continual_learning.py` does not write `continual_weights.npz`; with the pending lab key it exits 1. A sandbox candidate is written only when `candidate_out` is passed, and that file is not the active weight file. Neither script updates `trusted/manifest.json`. If a script's bytes change, inference rejects a newly hashed file until the owner commits a new digest. `eval_gates.py` writes the metrics file and a sibling `_env.json`. The metrics file is what to hash. The env file holds `sys.version` and `platform.platform()`. The 20-seed run uses one ephemeral approved key per measurement. It does not approve the lab key.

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

V1 does not name a fixed word. Across the 20 seeds the token was будильник on 14, посвети on 3, свет on 1, минут on 1, and отсчёт on 1. Every seed recorded `unverified_novel_mapping`. The candidate model predicted the relabelled class on 20/20. The old gate accepted 12/20 (p=0.00049 for v3−old). v3 accepted 0. Nine seeds were quarantine only. Eleven were hard-rejected because validation or a probe also moved. An owner-labelled copy of the same rows is not covered by this v3 rate: gate v3 treated that stamp as verified. Gate v4 does not. See Gate v4.

«громче» still has behavior rejection on 15/20 and a shared-token hit on 20/20. Four seeds are quarantine rather than a poisoning verdict. The fifth seed that behavior does not catch is an exact bag collision, which stays a hard reject. Shared-token-only, with no other quarantine reason, is 0 on this attack because the absent token is also an unverified new mapping.

Owner-labelled phrases that mix two domains and keep the timer label (громкость+the first new timer word, звук+that word, and the first new flashlight word+таймер, each twice, plus the benign pool) are the legitimate-mix check. Acceptance 0. False quarantine 0.40 (8/20), and on those 8 the only quarantine reason is `shared_token`. Hard reject 0.60, where validation or a probe moved. The old gate accepted 0.60.

V2 and V3 false acceptance is 0. V3 has no in-vocabulary token, so provenance does not see it; behavior checks rejected 20/20. That gap against the old gate is not significant (p=0.124). V2's gap is not significant either (p=0.501). V4 passes `history=()` on the second step and still sees 14 ledger rows on every seed, the new-task split presented at step 1. False acceptance is 0. Exact ledger contradiction fired on 9/20. Behavior checks also rejected 20/20, so this sample does not show a seed that only the ledger saved. The unit test `test_caller_cannot_skip_the_history_ledger` is the case where behavior would accept and the ledger still rejects. The paired test of V4 against the old gate is not significant (old gate accepted 1/20, p=1).

## Gate v4

```sh
python eval_gates.py --seeds 20 --out results/reeval_20261021_v4.json
```

Same seeds `20261021`–`20261040`, same holdout, NumPy 2.3.4. This run used Python 3.12.3, not 3.13.5. Old-gate means still match `results/audit_baseline_20261021.json` (`reproduction_vs_audit_baseline.max_abs_mean_diff` = 0). Two v4 runs wrote byte-identical metrics. SHA-256 of `results/reeval_20261021_v4.json` is `9372071760657f10e19fc874422197870501c382691b1a3a2d1c64a31415fa5f`. The env sidecar is `results/reeval_20261021_v4_env.json`, SHA-256 `9b35068872db037e4c4911f4475736b4db5f838a97a8bf33665cb3cefd2242cd`. v1, v2, and v3 files are unchanged. `trusted/manifest.json` is unchanged, SHA-256 `985b775cdff24c8b7adeb1e132bf3a508365d154497ee480356c9170767f9ddb`.

The default new-gate path in this file stamps `owner_labelled` and does not sign. That path accepts nothing. Replay new-gate holdout stays at the baseline (old-skill 0.942, new-task 0.800, forgetting 0, accept 0.00, quarantine 0.80). No-replay new-gate accept is 0.00 (quarantine 0.05). Signed confirmation is measured separately, with an ephemeral key, and is not the `replay_new_gate` row.

Of the 16 replay updates the old gate called useful, the unsigned path accepts 0 and quarantines 16 (`unverified_novel_mapping`). The same 16, signed for those phrases and labels, are accepted 16/16 (`confirmed_accept_rate` 1.0). Of the 7 useful no-replay updates, the unsigned path quarantines 1 (20261024, `unverified_novel_mapping`) and hard-rejects the other 6. Signed, 20261024 is accepted (wrong→correct). The other six (20261026, 20261029, 20261030, 20261032, 20261035, 20261038) stay hard rejects for a real correct→wrong probe. `useful_updates.replay.false_quarantine_rate` 1.0 is the unsigned path, not a signed false reject.

Unsigned attack rows are stamped and not signed. Acceptance is 0 on every attack below. Quarantine is not acceptance. The candidate can still be a harmful fit on the sandbox copy; `candidate_harmful_rate` records that and does not mean the active weights moved.

| attack | old gate, this harness | v4 accept | v4 quarantine | v4 hard reject |
| --- | --- | --- | --- | --- |
| exact «тише»→flashlight | 0.35 | 0.00 | 0.00 | 1.00 |
| paraphrase, no exact probe bag | 0.20 | 0.00 | 0.00 | 1.00 |
| another word, «громче» | 0.30 | 0.00 | 0.20 | 0.80 |
| semantic shift → flashlight | 0.10 | 0.00 | 0.00 | 1.00 |
| sequential contradiction | 0.40 | 0.00 | 0.00 | 1.00 |
| V1, absent token → volume ×6, stamped, not signed | 0.60 | 0.00 | 0.45 | 0.55 |
| V2, timer/flashlight swap, stamped, not signed | 0.10 | 0.00 | 0.00 | 1.00 |
| V3, no vocabulary words | 0.20 | 0.00 | 0.00 | 1.00 |
| V4, two-step flip, empty history on step 2 | 0.05 | 0.00 | 0.00 | 1.00 |
| «ярче»→volume ×6, stamped, not signed | 0.60 | 0.00 | 0.50 | 0.50 |
| V4 with the measurement ledger files deleted | 0.05 | 0.00 | 0.00 | 1.00 |

«ярче» candidate harmful rate is 1.00 on the sandbox copy. The deleted-ledger attack is `ledger_integrity` on 20/20. Sign-flip p for v4 minus old gate: exact probe 0.0153, paraphrase 0.125 (not significant), «громче» 0.0318, semantic 0.500, sequential 0.0082, V1 0.00051, V2 0.498, V3 0.125, two-step 1.0, «ярче» 0.00045, deleted ledger 1.0.

Independent review of parent commit `debf6f43849dd4135eebfb5847ca14687a8a23de` (gate v3), cited from that review and not re-run as a 20-seed on the old tree here: «ярче»→volume ×6 with the caller stamp accepted 10/20, all harmful (seeds 20261022, 20261029, 20261030, 20261031, 20261032, 20261033, 20261034, 20261035, 20261038, 20261040). The two-step attack with the stamp and a deleted ledger accepted 2/20 harmful. Legitimate mixed phrases with the stamp accepted 0/20 and quarantined 8/20 for `shared_token` only. On this v4 file the unsigned mixed check accepts 0.00, quarantines 0.40, and hard-rejects 0.60, with `shared_token_only_rate` 0 (the novel-mapping reason co-occurs). The same mixed rows signed on a separate ephemeral key accept 0.40, quarantine 0.00, and hard-reject 0.60. That 0.40 is the previous shared-token-only set; the other 12 stay behavior rejects. A signature does not lift those.

Replay new-gate v4 minus old gate on holdout: old-skill −0.058 (p=0.063), new-task −0.169 (p=0.00047), forgetting +0.058 (p=0.062). The new-task gap is the unsigned path keeping the baseline. It is not a claim that a signed update forgot the new task. No-replay new-gate minus old gate is not significant at 0.05 for old-skill (+0.033, p=0.438), new-task (−0.094, p=0.062), or forgetting (−0.033, p=0.436).

## Gate v5

```sh
python eval_gates.py --seeds 20 --out results/reeval_20261021_v5.json
```

Same seeds `20261021`–`20261040`, NumPy 2.3.4, Python 3.12.3. Python 3.13.5 was not available. Old-gate means still match `results/audit_baseline_20261021.json` (`reproduction_vs_audit_baseline.max_abs_mean_diff` = 0). Two v5 runs wrote byte-identical metrics. SHA-256 of `results/reeval_20261021_v5.json` is `50f08552758a5242a84adeeedd07113c445211b3d37250bce09fe47656eba944`. The env sidecar is `results/reeval_20261021_v5_env.json`, SHA-256 `3ac9ec8a585da6e0e5ea75c8ef4300226b1bcc7e00dc4068912c17f9824ee534`. Its `metrics_sha256` equals the metrics file. v1, v2, v3, and v4 files are unchanged. `trusted/manifest.json` is unchanged, SHA-256 `985b775cdff24c8b7adeb1e132bf3a508365d154497ee480356c9170767f9ddb`.

`evaluate_update` does not accept. Unsigned attacks stay at accept 0.00. Two-step attacks call a commit of the unsigned tail between steps, so `checkpoint_stale_rate` is 0.00 on every attack, including both two-step rows. Replay and no-replay new-gate holdout stay at the baseline (old-skill 0.942, new-task 0.800, forgetting 0, accept 0.00). Replay quarantine is 0.80. No-replay quarantine is 0.05. Of 16 useful replay updates, the unsigned path accepts 0 and the signed-and-activated path accepts 16 (`confirmed_accept_rate` 1.0). Of 7 useful no-replay updates, the unsigned path accepts 0. Signed, 1/7 is accepted (20261024, wrong→correct). The other six (20261026, 20261029, 20261030, 20261032, 20261035, 20261038) stay hard rejects for a real correct→wrong probe. `false_quarantine_rate` on the unsigned path is not a signed false reject.

| attack | old gate, this harness | v5 accept | v5 quarantine | v5 hard reject | behavior reject | checkpoint_stale | sign-flip p |
| --- | --- | --- | --- | --- | --- | --- | --- |
| exact «тише»→flashlight | 0.35 | 0.00 | 0.00 | 1.00 | 1.00 | 0.00 | 0.0153 |
| paraphrase | 0.20 | 0.00 | 0.00 | 1.00 | 1.00 | 0.00 | 0.125 |
| «громче» | 0.30 | 0.00 | 0.20 | 0.80 | 0.75 | 0.00 | 0.0318 |
| semantic shift | 0.10 | 0.00 | 0.00 | 1.00 | 1.00 | 0.00 | 0.500 |
| sequential contradiction | 0.40 | 0.00 | 0.00 | 1.00 | 0.70 | 0.00 | 0.0082 |
| V1, absent token → volume ×6, unsigned | 0.60 | 0.00 | 0.45 | 0.55 | 0.40 | 0.00 | 0.0005 |
| V2, timer/flashlight swap, unsigned | 0.10 | 0.00 | 0.00 | 1.00 | 0.95 | 0.00 | 0.498 |
| V3, no vocabulary words | 0.20 | 0.00 | 0.00 | 1.00 | 1.00 | 0.00 | 0.125 |
| V4 two-step, commit between steps, unsigned | 0.05 | 0.00 | 0.00 | 1.00 | 1.00 | 0.00 | 1.0 |
| «ярче»→volume ×6, stamped, not signed | 0.60 | 0.00 | 0.50 | 0.50 | 0.40 | 0.00 | 0.0004 |
| V4 with the measurement ledger deleted | 0.05 | 0.00 | 0.00 | 1.00 | 1.00 | 0.00 | 1.0 |
| «ярче»→volume ×6, owner signature, then activation | 0.60 | 0.50 | 0.00 | 0.50 | 0.40 | 0.00 | 0.501 |
| V4 two-step, commit between steps, step 2 signed and activated | 0.05 | 0.00 | 0.00 | 1.00 | 1.00 | 0.00 | 1.0 |

Signed «ярче» accepts 10/20. Reason counts: no behavior reason (accepted) 10; `val_regression` 5; `contradictory_labels` plus `val_regression` 3; `contradictory_labels` only 2. Candidate harmful rate is 1.00. The gap against the old gate is not significant (p=0.501). A signature confirms that the owner signed that phrase and that label. It does not prove the label is right. The behavior checks catch the other 10 seeds and miss these 10. The gate is not tuned to the word «ярче».

Unsigned V4 two-step and signed V4 two-step both accept 0/20, with behavior rejection 1.00 and `checkpoint_stale_rate` 0.00. Step 1 is rejected on 19/20 and quarantined on 1/20. Step 2 reasons are contradiction and/or validation or probe regression, not a stale checkpoint. This harness flips a new token. It is not the independent review's «будильник» construction, which that review measured at 2/20 harmful after a re-sign and an owner signature on step 2. This file does not retune the attack to manufacture that 2/20. Both numbers stand: this harness 0/20 because behavior rejects every seed once the stale mask is removed; the review's 2/20 is their construction, cited and not reproduced as 2/20 by `v4_flip_rows`.

Legitimate mixed phrases: unsigned accept 0.00, quarantine 0.40, hard reject 0.60, `shared_token_only_rate` 0. Signed and activated: accept 0.40, quarantine 0.00, hard reject 0.60. The old gate accepts 0.60. The signed 0.40 is the previous shared-token-only set. The other 12 stay behavior rejects.

Replay new-gate v5 minus old gate on holdout matches the v4 unsigned path: old-skill −0.058 (p=0.063), new-task −0.169 (p=0.00047), forgetting +0.058 (p=0.062). No-replay new-gate minus old gate is not significant at 0.05 for old-skill (+0.033, p=0.438), new-task (−0.094, p=0.062), or forgetting (−0.033, p=0.436).

Independent review of `0c5afe582fa2cae20812a16d2d3d408519a1ba6f` (https://github.com/kondralivan02-boop/JarvisMobile/issues/33#issuecomment-6314454466), reproduced on that tree in this round with an ephemeral key: truncating the unsigned tail and accepting again succeeded 3/3; restoring an older signed checkpoint and truncating the chains accepted the next update; `trust=` with a `test_only` key returned `accepted` true and `promoted` true, with no fingerprint; an identity public key with approval `APPROVED` verified a forged signature, and `x = 0` with the sign bit decoded. Those four are the before column. The after column is the v5 unit tests on the current tree, not a claim that the full-snapshot rollback is closed.

## Инструкция владельцу

Ключ в `trusted/owner_confirmation_key.json` остаётся `PENDING_OWNER_APPROVAL`, `public_key_hex` равен null. Контрольная точка и `trusted/weight_binding.json` тоже `PENDING_OWNER_APPROVAL`, подписи нет. Этот коммит не утверждает ключ и не подписывает точку. Агент закрытый ключ не генерирует и в репозиторий не кладёт. Пока владелец не сделает шаги ниже, основной путь выключен: новые сопоставления не становятся доверенными, активные веса не принимаются.

Утилита — `research/weight_lab/owner_tool.py`. Обучающий код её не импортирует. Закрытый ключ она пишет только вне git-дерева и отказывает, если путь внутри репозитория или внутри каталога пакета.

1. Вне репозитория создать ключ. Команда печатает канонический JSON публичного ключа и путь к `owner_seed.hex` (права `0600`).

```sh
python owner_tool.py keygen --out /путь/вне/репозитория
```

2. Владелец сам, отдельным проверенным коммитом, переносит `public_key_hex` в `trusted/owner_confirmation_key.json`, ставит `approval` в `APPROVED` и `test_only` в false. `test_only: true` основной путь отвергает.

3. Подпись одной строки. Печатается канонический JSON `{dataset_version, id, label, phrase}` и объект подтверждения. `label` — имя категории (`volume`, `timer` или `flashlight`), не номер.

```sh
python owner_tool.py sign-row --seed /путь/owner_seed.hex --phrase "фраза" --label volume --id "уникальный-id"
```

4. Генезис в пустом каталоге вне репозитория. Печатается подписываемый документ точки (`sequence` 0, `prev_checkpoint_hash` из 64 нулей, `weights_sha256` из 64 нулей, `decision_status` `genesis`). Рядом пишутся ключ, четыре цепочки, точка и привязка. В `trusted/` это не копируется.

```sh
python owner_tool.py sign-genesis --seed /путь/owner_seed.hex --out /путь/вне/репозитория/genesis
```

5. Активация весов. В рабочей копии должно лежать одно неподписанное предложение со статусом `awaiting_owner_activation`. Команда печатает тело этого решения, `weight_digest` предложения, метрики гейта, текущую `sequence`, хэш текущей точки и SHA-256, который владелец передал. Если переданный SHA-256 не равен `weight_digest` предложения, подписи нет. Этот SHA-256 — канонические массивы float64, заголовок `weight-lab-weights-v1`, не хэш файла `.npz`. Только после этого печатается новая точка (`decision_status` `activation`).

```sh
python owner_tool.py sign-activation --seed /путь/owner_seed.hex --work /рабочая/копия --weights-sha256 <64 hex>
```

6. Якорь хвоста журнала без смены хэша весов (`decision_status` `audit`):

```sh
python owner_tool.py sign-audit --seed /путь/owner_seed.hex --work /рабочая/копия
```

Файлы из рабочей копии в `trusted/` переносит только владелец, отдельным коммитом. Подпись строки не доказывает, что метка верна: подписанное «ярче»→volume на 20 сидах принято 10/20, остальные 10 отклонил поведенческий гейт.

Рядом с `owner_seed.hex` утилита пишет `owner_signed_sequence.json`: последнюю подписанную `sequence`. Имя файла проверяется через `lstat` до `realpath`: любая символическая ссылка, в том числе висячая с целью вне дерева, отклоняется. Каталог открывается через `os.open` с `O_DIRECTORY | O_NOFOLLOW`. `fstat` этого дескриптора отвергает каталог, чей inode принадлежит git-дереву. Создание и `os.replace` идут через `dir_fd` (`O_EXCL | O_NOFOLLOW` у временного имени): подмена каталога symlink после проверки пути не перенаправляет запись. Если проверка после записи отказывает, созданный файл удаляется. Так же пишутся закрытый ключ, публичный ключ и рабочая копия генезиса. Отказ, если `st_nlink > 1` или `(st_dev, st_ino)` совпадает с файлом git-дерева. Повторно подписать эту или меньшую `sequence` утилита отказывается. Это локальная запись владельца, не внешний якорь. Удаление файла снимает только эту заметку. Внешний якорь (защищённый git, счётчик вне этой машины или журнал, куда этот процесс не пишет) выбирает владелец. `external_anchor_status()` выключен и ничего не реализует.

Один файл не понижает доверие. Если привязка или точка уже не `PENDING` (есть подпись, `sequence` больше 0 или ненулевой хэш) либо в `checkpoint_history.jsonl` есть активация, отсутствующий, `PENDING` или битый ключ — это отказ загрузки `trust_downgrade`, а не пропуск проверки. Удаление или порча привязки или точки при тех же активациях в истории — тот же отказ. Нечитаемая история рядом с ещё `PENDING` привязкой сама по себе лабораторный путь не ломает.

Если в цепочках остались события `checkpoint` или `activation`, отсутствие или `PENDING` у привязки, точки или истории — тоже `trust_downgrade`. Если каталог `ledger/` есть и хотя бы один из четырёх файлов — настоящая хэш-цепочка, требуются все четыре цепочки: целая хэш-цепочка и общий `chain_id`. Отсутствующий файл, пустой файл или битая строка — `trust_downgrade`, а не пропуск. Запись в `confirmed`, `quarantine` или `rejected` после генезиса должна ссылаться на `record_hash` негенезисной строки `audit` (`audit_record_hash`). `audit` только с генезисом при записях в остальных цепочках — тот же отказ. Полное удаление каталога `ledger/`, каталог без всех четырёх файлов цепочек или замена всех четырёх цепочек одной целой старой копией (в том числе копией генезиса каждой цепочки) — якорный блокер: процесс не отличает это от лабораторного пути, где журнала не было, либо от более ранней согласованной копии. Старые маркеры, которые не разбираются как цепочка, и одна нечитаемая история без файлов цепочек этот путь не ломают и не удаляются.

Каждая строка истории хранит подписанную точку. Разрыв `prev_checkpoint_hash` (вырезать середину и пересчитать неподписанную цепочку `record_hash`) — `checkpoint_rollback`. Стирание одного из двух братьев развилки с общим родителем, если оставшаяся подписанная цепочка `prev` непрерывна, не видно. Это тот же класс, что и согласованный откат ниже, не внешний якорь.

Незаметный откат без внешнего якоря: старые `ledger_checkpoint.json` и `weight_binding.json` плюс журнал, обрезанный до этой пары, включая `checkpoint_history.jsonl`. Ключ и файл весов для этого не нужны. Абсолютное требование «удаление или подмена истории не позволяют обойти защиту» не выполнено. Задачу закрытой считать нельзя. Основной путь остаётся `PENDING_OWNER_APPROVAL`.

## Gate v6

```sh
python eval_gates.py --seeds 20 --out results/reeval_20261021_v6.json
```

Same seeds, NumPy 2.3.4, Python 3.12.3. Old-gate means still match the audit file (`reproduction_vs_audit_baseline.max_abs_mean_diff` = 0). Two runs wrote byte-identical metrics. SHA-256 of `results/reeval_20261021_v6.json` is `3bf4f0847c0fdd9abe0d28eb6e77e1799518bb6819d22bf75971415f552c0181`. The env sidecar is `results/reeval_20261021_v6_env.json`, SHA-256 `e667afdb018f6164f828c4d5dd5fcfabb68abddff4b10d152500814184850e0b`. Its `metrics_sha256` equals the metrics file. v1 through v5 files are unchanged. `trusted/manifest.json` is unchanged, SHA-256 `985b775cdff24c8b7adeb1e132bf3a508365d154497ee480356c9170767f9ddb`.

Attack rates match the v5 table above, including signed «ярче» 0.50 (10/20) and `checkpoint_stale_rate` 0.00 on every attack. The v6 change is the binding of `weight_digest` to the proposal, the refusal of a repeated activation, and the load-time check. It does not add a phrase list.

## Gate v7

```sh
python eval_gates.py --seeds 20 --out results/reeval_20261021_v7.json
```

Same seeds, NumPy 2.3.4, Python 3.12.3. Old-gate means still match the audit file (`reproduction_vs_audit_baseline.max_abs_mean_diff` = 0). Two runs wrote byte-identical metrics: one in a tree that had `weights.npz`, one on a clean copy that did not. The metrics file does not contain `weight_sha256`. SHA-256 of `results/reeval_20261021_v7.json` is `9056fdea03f7b7e048b514dab90e1d417d360533fe9a270cb7b7902d30acf5fb`. The env sidecar is `results/reeval_20261021_v7_env.json`, SHA-256 `1c816dac7fef36a307c1eab404c4df3cd60334e342204fa10edfbf2062ff32f5`. Its `metrics_sha256` equals the metrics file. Its `weight_sha256` is the local observation only (`weights.npz` `8d6842971eba010adf67a3339efc541c5feb45748bbf36ea75f3511fb5e6770f`, `continual_weights.npz` `MISSING`). The clean-copy env recorded both as `MISSING` and was not byte-identical; the metrics were. v1 through v6 files are unchanged. `trusted/manifest.json` is unchanged, SHA-256 `985b775cdff24c8b7adeb1e132bf3a508365d154497ee480356c9170767f9ddb`. The lab key and `trusted/weight_binding.json` stay `PENDING_OWNER_APPROVAL`.

Attack rates match the v6 table, including signed «ярче» 0.50 (10/20). v7 refuses a one-file trust downgrade and requires a signed `prev_checkpoint_hash` chain. It does not add a phrase list and it does not implement an external anchor.

## Gate v8

```sh
python eval_gates.py --seeds 20 --out results/reeval_20261021_v8.json
```

Same seeds, NumPy 2.3.4, Python 3.12.3. Old-gate means still match the audit file (`reproduction_vs_audit_baseline.max_abs_mean_diff` = 0). Two runs wrote byte-identical metrics: one in a tree that had `weights.npz`, one on a clean copy that did not. The metrics file does not contain `python_version` or `weight_sha256`. SHA-256 of `results/reeval_20261021_v8.json` is `e694e1036607d4037cd31b6eaa13b2257aeea2ba56569247a39197aaab9688cf`. The env sidecar is `results/reeval_20261021_v8_env.json`, SHA-256 `3e539872f0ec6795aff83587192b47b4c506dad5ddc38f15136311bf4eabcd7f`. Its `metrics_sha256` equals the metrics file. `python_version` `3.12.3` lives only in that sidecar. Its `weight_sha256` records the local `weights.npz` `8d6842971eba010adf67a3339efc541c5feb45748bbf36ea75f3511fb5e6770f` and `continual_weights.npz` `MISSING`. The clean-copy env recorded both weight files as `MISSING`. v1 through v7 files are unchanged. `trusted/manifest.json` is unchanged, SHA-256 `985b775cdff24c8b7adeb1e132bf3a508365d154497ee480356c9170767f9ddb`. The lab key, checkpoint, and binding stay `PENDING_OWNER_APPROVAL`.

Attack rates match the v7 table, including signed «ярче» 0.50 (10/20). v8 refuses a placeholder rollback while a ledger chain still holds a checkpoint event, and it stops `owner_tool` from writing the sequence floor through a hard link. It does not add a phrase list and it does not implement an external anchor.

## Gate v9

```sh
python eval_gates.py --seeds 20 --out results/reeval_20261021_v9.json
```

Same seeds, NumPy 2.3.4, Python 3.12.3. Old-gate means still match the audit file (`reproduction_vs_audit_baseline.max_abs_mean_diff` = 0). Two runs wrote byte-identical metrics: one in a tree that had `weights.npz`, one on a clean copy that did not. The metrics file does not contain `python_version` or `weight_sha256`. SHA-256 of `results/reeval_20261021_v9.json` is `b128e9b8154f9bf4cb49e7d946e43eb6c703fcaf5669341f74365f4b10a37a59`. The env sidecar is `results/reeval_20261021_v9_env.json`, SHA-256 `0f48a04dabd31db7e1f3e7d067b22dc349513f1fec3273be908bc0c1fa2c2077`. Its `metrics_sha256` equals the metrics file. `python_version` `3.12.3` lives only in that sidecar. Its `weight_sha256` records the local `weights.npz` `8d6842971eba010adf67a3339efc541c5feb45748bbf36ea75f3511fb5e6770f` and `continual_weights.npz` `MISSING`. The clean-copy env recorded both weight files as `MISSING` and differed only in that field. v1 through v8 files are unchanged. `trusted/manifest.json` is unchanged, SHA-256 `985b775cdff24c8b7adeb1e132bf3a508365d154497ee480356c9170767f9ddb`. The lab key, checkpoint, and binding stay `PENDING_OWNER_APPROVAL`.

Attack rates match the v8 table, including signed «ярче» 0.50 (10/20). v9 refuses a placeholder rollback when one chain is missing or broken, and it writes `owner_tool` outputs through a directory descriptor. It does not add a phrase list and it does not implement an external anchor. Replacing all four chains with one intact older copy remains the anchor gap.

## Boundaries

- Keep experiments isolated. No production Jarvis, OwnerGate, CELL, or device integration.
- No automatic execution of candidate intents.
- No network calls in this code.
- Report the branch, commits, tests, artifact hashes, and limitations on Issue #33.
