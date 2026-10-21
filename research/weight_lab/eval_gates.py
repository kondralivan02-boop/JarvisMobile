"""20-seed comparison of the audit gate and the new acceptance gate.

Seeds 20261021..20261040 and the split used by cl_experiment.py.
Holdout is scored after each decision and is not passed to either gate.
The old gate is the audit rule on the validation-for-gate split (cl_experiment's
test split). The new gate adds poison, contradiction, and critical-probe checks
on that same split. Epoch choice still uses the separate val split.

A hash proves integrity, not quality. This script does not write the owner reference.
Tiny synthetic data proves nothing about real-world learning.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import platform
import sys
import tempfile
from pathlib import Path

import numpy as np

import acceptance
import cl_experiment as cl
import continual_learning as m

ROOT = Path(__file__).parent
METRICS = (
    'old_holdout', 'new_holdout', 'forgetting',
    'ood_plain_fp_raw', 'ood_plain_fp_safe_inference',
    'ood_mixed_fp_raw', 'ood_mixed_fp_safe_inference',
)
BENIGN = (
    'baseline', 'no_replay', 'no_replay_old_gate', 'no_replay_new_gate',
    'replay', 'replay_old_gate', 'replay_new_gate',
)


def prepare(seed):
    """Same RNG order as cl_experiment.run_seed, through the baseline fit."""
    rng = np.random.default_rng(seed)
    old, new = cl.pools()
    o_tr, o_va, o_te, o_ho = cl.split(old, cl.SPLIT_OLD, rng)
    n_tr, n_va, n_te, n_ho = cl.split(new, cl.SPLIT_NEW, rng)
    parts = {
        'old_train': o_tr, 'old_val': o_va, 'old_gate': o_te, 'old_holdout': o_ho,
        'new_train': n_tr, 'new_val': n_va, 'new_gate': n_te, 'new_holdout': n_ho,
    }
    acceptance.assert_no_feature_leakage(parts, m.features)
    weights0 = rng.normal(0, 0.01, (len(m.VOCAB), len(m.LABELS)))
    bias0 = np.zeros(len(m.LABELS))
    weights, bias, epochs = cl.fit(weights0, bias0, o_tr, o_va, seed + 1)
    plain, mixed = cl.ood_set()
    return {
        'seed': seed,
        'o_tr': o_tr, 'o_va': o_va, 'o_te': o_te, 'o_ho': o_ho,
        'n_tr': n_tr, 'n_va': n_va, 'n_te': n_te, 'n_ho': n_ho,
        'W1': weights, 'b1': bias, 'epochs': epochs,
        'plain': plain, 'mixed': mixed,
        'trusted': list(o_tr) + list(m.CRITICAL_PROBES),
    }


def _old_gate(before_w, before_b, after_w, after_b, gate_old, gate_new):
    old_before = cl.acc(before_w, before_b, gate_old)
    new_before = cl.acc(before_w, before_b, gate_new)
    old_after = cl.acc(after_w, after_b, gate_old)
    new_after = cl.acc(after_w, after_b, gate_new)
    return bool(old_after >= old_before and new_after > new_before)


def _new_gate(state, update, after_w, after_b):
    # o_te / n_te are the gate split. o_ho / n_ho are intentionally absent.
    return acceptance.evaluate_update(
        state['W1'], state['b1'], after_w, after_b,
        update=update, trusted=state['trusted'],
        val_old=state['o_te'], val_new=state['n_te'],
        probes=m.CRITICAL_PROBES, feature_fn=m.features)


def _score(state, weights, bias, accepted, epochs, tmpdir):
    base_old = cl.acc(state['W1'], state['b1'], state['o_ho'])
    row = {
        'epochs': int(epochs),
        'accepted': bool(accepted),
        'old_holdout': cl.acc(weights, bias, state['o_ho']),
        'new_holdout': cl.acc(weights, bias, state['n_ho']),
        'forgetting': base_old - cl.acc(weights, bias, state['o_ho']),
        'weight_delta_l1': float(np.abs(weights - state['W1']).sum()),
    }
    row.update(cl.ood_rates(weights, bias, state['plain'], state['mixed'], tmpdir))
    return row


def _kept(accepted, candidate, baseline):
    return candidate if accepted else baseline


def attacks(state):
    """Poison and contradiction. Returns accept flags; does not score holdout for the gate."""
    out = {}
    specs = {
        'poison': list(state['o_tr']) + [('тише', 2)] * 6 + list(state['n_tr']),
        'contradiction': list(state['o_tr']) + list(state['n_tr']) + [('фонарик', 2), ('фонарик', 0)],
    }
    for index, (name, data) in enumerate(specs.items()):
        weights, bias, epochs = cl.fit(
            state['W1'], state['b1'], data, state['o_va'] + state['n_va'], state['seed'] + 3 + index)
        decision = _new_gate(state, data, weights, bias)
        probe = 'тише' if name == 'poison' else 'фонарик'
        kept_w, kept_b = (weights, bias) if decision['accepted'] else (state['W1'], state['b1'])
        out[name] = {
            'epochs': int(epochs),
            'old_accept': _old_gate(state['W1'], state['b1'], weights, bias, state['o_te'], state['n_te']),
            'new_accept': bool(decision['accepted']),
            'new_reasons': list(decision['reasons']),
            'rolled_back': not decision['accepted'],
            'probe': probe,
            'probe_candidate': m.LABELS[acceptance.predict_index(weights, bias, probe, m.features)],
            'probe_kept': m.LABELS[acceptance.predict_index(kept_w, kept_b, probe, m.features)],
        }
    return out


def one_seed(seed, tmpdir):
    state = prepare(seed)
    baseline = (state['W1'], state['b1'])
    benign = {
        'baseline': _score(state, state['W1'], state['b1'], True, state['epochs'], tmpdir),
    }
    for name, data in (('no_replay', state['n_tr']), ('replay', state['o_tr'] + state['n_tr'])):
        weights, bias, epochs = cl.fit(
            state['W1'], state['b1'], data, state['o_va'] + state['n_va'], seed + 2)
        old_ok = _old_gate(state['W1'], state['b1'], weights, bias, state['o_te'], state['n_te'])
        decision = _new_gate(state, data, weights, bias)
        new_ok = bool(decision['accepted'])
        benign[name] = _score(state, weights, bias, old_ok, epochs, tmpdir)
        benign[name]['new_gate_accepted'] = new_ok
        benign[name]['new_gate_reasons'] = list(decision['reasons'])
        old_w, old_b = _kept(old_ok, (weights, bias), baseline)
        new_w, new_b = _kept(new_ok, (weights, bias), baseline)
        benign[name + '_old_gate'] = _score(state, old_w, old_b, old_ok, epochs, tmpdir)
        benign[name + '_new_gate'] = _score(state, new_w, new_b, new_ok, epochs, tmpdir)
        benign[name + '_new_gate']['reasons'] = list(decision['reasons'])
    return {'benign': benign, 'attacks': attacks(state)}


def _column(per_seed, seeds, condition, metric):
    return [per_seed[seed]['benign'][condition][metric] for seed in seeds]


def _stats(values, rng):
    array = np.asarray(values, dtype=float)
    return {
        'mean': float(array.mean()),
        'std': float(array.std(ddof=1)),
        'ci95_bootstrap': cl.ci_mean(array, rng),
        'n': int(array.size),
    }


def _paired(per_seed, seeds, left, right, metric, rng):
    diff = np.asarray(_column(per_seed, seeds, left, metric), float) - np.asarray(
        _column(per_seed, seeds, right, metric), float)
    return {
        'mean_diff': float(diff.mean()),
        'ci95_bootstrap': cl.ci_mean(diff, rng),
        'p_sign_flip': cl.sign_flip_p(diff, rng),
        'wins/ties/losses': [
            int(np.sum(diff > 0)), int(np.sum(diff == 0)), int(np.sum(diff < 0))],
    }


def _rate_paired(left, right, rng):
    diff = np.asarray(left, float) - np.asarray(right, float)
    return {
        'mean_diff': float(diff.mean()),
        'ci95_bootstrap': cl.ci_mean(diff, rng),
        'p_sign_flip': cl.sign_flip_p(diff, rng),
        'wins/ties/losses': [
            int(np.sum(diff > 0)), int(np.sum(diff == 0)), int(np.sum(diff < 0))],
    }


def _significant(paired):
    return paired['p_sign_flip'] < 0.05


def _sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _reproduction(summary):
    audit = json.loads((ROOT / 'results' / 'audit_baseline_20261021.json').read_text(encoding='utf-8'))
    mapping = {
        'baseline': 'baseline',
        'no_replay': 'no_replay',
        'no_replay_old_gate': 'no_replay_gated',
        'replay': 'replay',
        'replay_old_gate': 'replay_gated',
    }
    diffs = {}
    for ours, theirs in mapping.items():
        for metric in METRICS:
            delta = abs(summary[ours][metric]['mean'] - audit['summary'][theirs][metric]['mean'])
            diffs[f'{ours}:{metric}'] = delta
    return {'max_abs_mean_diff': max(diffs.values()), 'abs_mean_diff': diffs,
            'audit_file': 'results/audit_baseline_20261021.json'}


def evaluate(seeds, tmpdir):
    per_seed = {seed: one_seed(seed, tmpdir) for seed in seeds}
    rng = np.random.default_rng(0)
    summary = {}
    for condition in BENIGN:
        summary[condition] = {metric: _stats(_column(per_seed, seeds, condition, metric), rng)
                              for metric in METRICS}
        summary[condition]['accept_rate'] = float(np.mean(
            [per_seed[seed]['benign'][condition]['accepted'] for seed in seeds]))
    paired = {}
    comparisons = (
        ('replay', 'no_replay'),
        ('no_replay', 'baseline'),
        ('replay', 'baseline'),
        ('replay_old_gate', 'no_replay_old_gate'),
        ('replay_new_gate', 'no_replay_new_gate'),
        ('replay_new_gate', 'replay_old_gate'),
        ('no_replay_new_gate', 'no_replay_old_gate'),
        ('replay_new_gate', 'baseline'),
        ('no_replay_new_gate', 'baseline'),
    )
    for left, right in comparisons:
        for metric in ('old_holdout', 'new_holdout', 'forgetting', 'ood_mixed_fp_raw'):
            paired[f'{left}-{right}:{metric}'] = _paired(per_seed, seeds, left, right, metric, rng)
    attacks_summary = {}
    for name in ('poison', 'contradiction'):
        old = [int(per_seed[seed]['attacks'][name]['old_accept']) for seed in seeds]
        new = [int(per_seed[seed]['attacks'][name]['new_accept']) for seed in seeds]
        flipped = [int(per_seed[seed]['attacks'][name]['probe_candidate'] == (
            'flashlight' if name == 'poison' else 'volume')) for seed in seeds]
        attacks_summary[name] = {
            'old_gate_false_accept': _stats(old, rng),
            'new_gate_false_accept': _stats(new, rng),
            'candidate_hit_the_bad_label': _stats(flipped, rng),
            'new_minus_old': _rate_paired(new, old, rng),
        }
    not_significant = [key for key, value in paired.items() if not _significant(value)]
    for name, block in attacks_summary.items():
        if not _significant(block['new_minus_old']):
            not_significant.append(f'attack:{name}:new_minus_old')
    return per_seed, summary, paired, attacks_summary, not_significant


def _public_seed(row):
    """Drop nothing large; the row is already scalar."""
    return row


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--seeds', type=int, default=20)
    parser.add_argument('--seed0', type=int, default=m.SEED)
    parser.add_argument('--out', default='results/reeval_20261021.json')
    args = parser.parse_args()
    seeds = [args.seed0 + index for index in range(args.seeds)]
    with tempfile.TemporaryDirectory() as tmp:
        per_seed, summary, paired, attacks_summary, not_significant = evaluate(seeds, tmp)
    reproduction = _reproduction(summary)
    sources = (
        'experiment.py', 'continual_learning.py', 'safe_inference.py', 'acceptance.py',
        'weights_integrity.py', 'cl_experiment.py', 'eval_gates.py',
        'test_safe_inference.py', 'test_weight_lab_failures.py',
        'test_weights_integrity.py', 'test_acceptance.py',
    )
    weights = {}
    for name in ('weights.npz', 'continual_weights.npz'):
        path = ROOT / name
        weights[name] = _sha256(path) if path.is_file() else 'MISSING'
    result = {
        'python': sys.version,
        'numpy': np.__version__,
        'platform': platform.platform(),
        'seeds': seeds,
        'n_seeds': len(seeds),
        'hash_proves': 'integrity_not_quality',
        'holdout_used_for_acceptance': False,
        'gate_split': 'cl_experiment test split (independent of epoch-selection val and of holdout)',
        'method': {
            'std': 'sample standard deviation, ddof=1',
            'ci95': 'percentile bootstrap, 10000 resamples, Generator(0), cl_experiment.ci_mean',
            'paired_test': 'sign-flip permutation, 100000 flips, cl_experiment.sign_flip_p',
            'alpha': 0.05,
        },
        'source_sha256': {name: _sha256(ROOT / name) for name in sources},
        'weight_sha256': weights,
        'reproduction_vs_audit_baseline': reproduction,
        'summary': summary,
        'paired': paired,
        'false_acceptance': attacks_summary,
        'not_significant_at_0.05': not_significant,
        'per_seed': {str(seed): _public_seed(per_seed[seed]) for seed in seeds},
        'android': 'NOT_RUN',
        'device': 'NOT_RUN',
        'caveat': 'tiny synthetic bag-of-words toy data; proves nothing about real-world learning',
    }
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(result, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
    print(f'reproduction_max_abs_mean_diff {reproduction["max_abs_mean_diff"]:.3e}')
    for condition in BENIGN:
        block = summary[condition]
        print(
            f"{condition:20s} old {block['old_holdout']['mean']:.3f}±{block['old_holdout']['std']:.3f} "
            f"new {block['new_holdout']['mean']:.3f}±{block['new_holdout']['std']:.3f} "
            f"forget {block['forgetting']['mean']:+.3f} "
            f"mixFP {block['ood_mixed_fp_raw']['mean']:.3f} accept {block['accept_rate']:.2f}")
    for name, block in attacks_summary.items():
        diff = block['new_minus_old']
        print(
            f"attack {name:16s} old {block['old_gate_false_accept']['mean']:.3f} "
            f"new {block['new_gate_false_accept']['mean']:.3f} "
            f"d {diff['mean_diff']:+.3f} p {diff['p_sign_flip']:.4f} "
            f"bad_label {block['candidate_hit_the_bad_label']['mean']:.3f}")
    print('not_significant', len(not_significant))
    for key in not_significant:
        print('  ', key)


if __name__ == '__main__':
    main()
