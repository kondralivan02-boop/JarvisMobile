"""Bounded, repeatable continual-learning experiment for Jarvis Weight Lab.

Isolated research only: offline, NumPy only, no Android, no execution of model output.
Uses the unmodified model/training code from continual_learning.py (features, train,
same learning rate) on a larger synthetic, human-defined label set (domain word lists
taken from VOCAB / safe_inference domains). Labels are fixed by construction, never by
the model.

Splits per seed (disjoint in feature space, phrases are bag-of-word sets):
  train  -> fitting
  val    -> epoch selection only
  test   -> accept/rollback gate only (mirrors continual_learning.main)
  holdout-> final reported metrics, never used for any decision
Conditions: (i) baseline (old task only, no finetune), (ii) finetune on new data without
replay, (iii) finetune with replay of old training data. (ii)/(iii) are reported raw and
after the accept/rollback gate.

Usage:  python cl_experiment.py [--seeds 20] [--out cl_experiment_results.json]
A tiny synthetic dataset proves nothing about real-world learning.
"""
import argparse
import itertools
import json
import tempfile
from pathlib import Path

import numpy as np

import continual_learning as m
import safe_inference as s
import weights_integrity as wi

OLD_DOMAINS = [('звук', 'громкость', 'тише', 'громче'), ('таймер', 'минут', 'отсчёт'),
               ('фонарик', 'свет', 'посвети')]
NEW_WORDS = [(), ('будильник', 'секунд'), ('лампа', 'ярче')]
OOD_PLAIN = ['привет', 'позвони маме', 'включи музыку', 'какая погода', 'открой камеру',
             'напиши сообщение', 'qwerty', 'turn on the light', '12345', 'сделай скриншот']
EPOCH_GRID = (10, 30, 90)
SPLIT_OLD = (12, 4, 6, 6)   # train, val, test, holdout  (28 total)
SPLIT_NEW = (14, 6, 8, 8)   # (36 total)


def subsets(words, kmax=3):
    for k in range(1, kmax + 1):
        yield from itertools.combinations(words, k)


def pools():
    old, new = [], []
    for y, words in enumerate(OLD_DOMAINS):
        old += [(' '.join(c), y) for c in subsets(words)]
        allw = words + NEW_WORDS[y]
        new += [(' '.join(c), y) for c in subsets(allw) if set(c) & set(NEW_WORDS[y])]
    return old, new


def ood_set():
    doms = [d + n for d, n in zip(OLD_DOMAINS, NEW_WORDS)]
    mixed = [f'{a} {b}' for i, j in itertools.combinations(range(3), 2)
             for a in doms[i] for b in doms[j]]
    return OOD_PLAIN, mixed


def split(data, sizes, rng):
    idx = rng.permutation(len(data))
    out, start = [], 0
    for n in sizes:
        out.append([data[int(i)] for i in idx[start:start + n]])
        start += n
    assert start == len(data)
    return out


def acc(W, b, data):
    return m.accuracy(W, b, data) / len(data)


def fit(W, b, train, val, seed):
    best = None
    for ep in EPOCH_GRID:
        Wc, bc = m.train(W, b, train, ep, seed)
        a = acc(Wc, bc, val)
        if best is None or a > best[0]:
            best = (a, ep, Wc, bc)
    return best[2], best[3], best[1]


def ood_rates(W, b, plain, mixed, tmpdir):
    path = wi.prepare_output_path(Path(tmpdir) / 'w.npz')
    np.savez(path, W=W, b=b, vocabulary=np.array(m.VOCAB), labels=np.array(m.LABELS))
    # Private manifest for this ephemeral file only. It is not the owner manifest.
    private = wi.prepare_output_path(Path(tmpdir) / 'ephemeral_manifest.json')
    private.write_text(json.dumps(
        {'schema_version': 1, 'entries': [wi.describe_trusted_entry(path)],
         'note': 'Ephemeral manifest for this measurement only. Does not update the owner manifest.'},
        ensure_ascii=False), encoding='utf-8')
    res = {}
    for name, data in (('ood_plain', plain), ('ood_mixed', mixed)):
        raw = gated = 0
        for t in data:
            z = m.features(t) @ W + b
            p = np.exp(z - z.max()); p /= p.sum()
            raw += p.max() >= 0.5           # raw model: confident label on unknown input
            gated += s.classify(t, path, private)['status'] != 'REJECT'
        res[f'{name}_fp_raw'] = raw / len(data)
        res[f'{name}_fp_safe_inference'] = gated / len(data)
    return res


def run_seed(seed, tmpdir):
    rng = np.random.default_rng(seed)
    old, new = pools()
    o_tr, o_va, o_te, o_ho = split(old, SPLIT_OLD, rng)
    n_tr, n_va, n_te, n_ho = split(new, SPLIT_NEW, rng)
    feats = lambda d: {tuple(m.features(t)) for t, _ in d}
    parts = [o_tr, o_va, o_te, o_ho, n_tr, n_va, n_te, n_ho]
    for a, c in itertools.combinations(parts, 2):
        assert not feats(a) & feats(c), 'split leakage'
    plain, mixed = ood_set()
    W0 = rng.normal(0, 0.01, (len(m.VOCAB), len(m.LABELS)))
    b0 = np.zeros(len(m.LABELS))
    W1, b1, ep1 = fit(W0, b0, o_tr, o_va, seed + 1)
    ob_te, nb_te = acc(W1, b1, o_te), acc(W1, b1, n_te)
    rows = {'baseline': (W1, b1, ep1, True)}
    for name, data in (('no_replay', n_tr), ('replay', o_tr + n_tr)):
        W2, b2, ep = fit(W1, b1, data, o_va + n_va, seed + 2)
        accepted = acc(W2, b2, o_te) >= ob_te and acc(W2, b2, n_te) > nb_te
        rows[name] = (W2, b2, ep, accepted)
        rows[name + '_gated'] = (W2, b2, ep, True) if accepted else (W1, b1, ep1, False)
    base_old = acc(W1, b1, o_ho)
    out = {}
    for name, (W, b, ep, accepted) in rows.items():
        r = {'epochs': ep, 'accepted': bool(accepted),
             'old_holdout': acc(W, b, o_ho), 'new_holdout': acc(W, b, n_ho),
             'forgetting': base_old - acc(W, b, o_ho),
             'weight_delta_l1': float(np.abs(W - W1).sum())}
        r.update(ood_rates(W, b, plain, mixed, tmpdir))
        out[name] = r
    return out


def ci_mean(x, rng, n=10000):
    x = np.asarray(x, float)
    bs = rng.choice(x, (n, len(x))).mean(1)
    return [float(np.percentile(bs, 2.5)), float(np.percentile(bs, 97.5))]


def sign_flip_p(d, rng, n=100000):
    d = np.asarray(d, float)
    if np.allclose(d, 0):
        return 1.0
    flips = rng.choice([-1.0, 1.0], (n, len(d)))
    null = np.abs((flips * d).mean(1))
    return float((np.sum(null >= abs(d.mean()) - 1e-12) + 1) / (n + 1))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--seeds', type=int, default=20)
    ap.add_argument('--seed0', type=int, default=m.SEED)
    ap.add_argument('--out', default='cl_experiment_results.json')
    a = ap.parse_args()
    seeds = [a.seed0 + i for i in range(a.seeds)]
    with tempfile.TemporaryDirectory() as tmp:
        per = {sd: run_seed(sd, tmp) for sd in seeds}
    conds = list(next(iter(per.values())).keys())
    metrics = ['old_holdout', 'new_holdout', 'forgetting', 'ood_plain_fp_raw',
               'ood_plain_fp_safe_inference', 'ood_mixed_fp_raw', 'ood_mixed_fp_safe_inference']
    rng = np.random.default_rng(0)
    summary = {}
    for c in conds:
        summary[c] = {k: {'mean': float(np.mean([per[s_][c][k] for s_ in seeds])),
                          'std': float(np.std([per[s_][c][k] for s_ in seeds], ddof=1)),
                          'ci95_bootstrap': ci_mean([per[s_][c][k] for s_ in seeds], rng)}
                      for k in metrics}
        summary[c]['accept_rate'] = float(np.mean([per[s_][c]['accepted'] for s_ in seeds]))
    paired = {}
    for x, y in (('replay', 'no_replay'), ('no_replay', 'baseline'), ('replay', 'baseline'),
                 ('replay_gated', 'no_replay_gated')):
        for k in ('old_holdout', 'new_holdout', 'ood_mixed_fp_raw'):
            d = [per[s_][x][k] - per[s_][y][k] for s_ in seeds]
            paired[f'{x}-{y}:{k}'] = {'mean_diff': float(np.mean(d)),
                                      'ci95_bootstrap': ci_mean(d, rng),
                                      'p_sign_flip': sign_flip_p(d, rng),
                                      'wins/ties/losses': [int(sum(v > 0 for v in d)),
                                                           int(sum(v == 0 for v in d)),
                                                           int(sum(v < 0 for v in d))]}
    result = {'seeds': seeds, 'splits': {'old': SPLIT_OLD, 'new': SPLIT_NEW},
              'epoch_grid': EPOCH_GRID, 'numpy': np.__version__,
              'per_seed': {str(k): v for k, v in per.items()},
              'summary': summary, 'paired': paired,
              'caveat': 'tiny synthetic bag-of-words toy data; proves nothing about real-world learning'}
    out = wi.prepare_output_path(a.out)
    out.write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding='utf-8')
    for c in conds:
        sm = summary[c]
        print(f"{c:16s} old {sm['old_holdout']['mean']:.3f}±{sm['old_holdout']['std']:.3f} "
              f"new {sm['new_holdout']['mean']:.3f}±{sm['new_holdout']['std']:.3f} "
              f"forget {sm['forgetting']['mean']:+.3f} oodFPraw {sm['ood_plain_fp_raw']['mean']:.2f} "
              f"mixFPraw {sm['ood_mixed_fp_raw']['mean']:.2f} accept {sm['accept_rate']:.2f}")
    for k, v in paired.items():
        print(f"{k:45s} d={v['mean_diff']:+.3f} CI{[round(c, 3) for c in v['ci95_bootstrap']]} "
              f"p={v['p_sign_flip']:.4f} w/t/l={v['wins/ties/losses']}")


if __name__ == '__main__':
    main()
