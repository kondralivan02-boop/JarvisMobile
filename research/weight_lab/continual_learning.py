"""Jarvis-owned, from-scratch trainable linear intent model; isolated research only.
No pretrained weights, network, Android access, permissions, or autonomous code edits.
An explicit human-labelled dataset is the sole training authority.
Splits are disjoint in bag-of-words features. Validation accepts or rolls back
an update. Holdout is printed after that decision and is not an input to it.
This script does not write the owner weight reference.
"""
import hashlib
import json
from pathlib import Path
import numpy as np
import acceptance
import weights_integrity as wi

LABELS = ('volume', 'timer', 'flashlight')
VOCAB = ('звук', 'громкость', 'тише', 'громче', 'таймер', 'минут', 'отсчёт',
         'фонарик', 'свет', 'посвети', 'будильник', 'секунд', 'лампа', 'ярче')
OLD_TRAIN = [('звук громче', 0), ('громкость тише', 0), ('звук тише', 0),
             ('таймер минут', 1), ('отсчёт минут', 1), ('таймер отсчёт', 1),
             ('фонарик свет', 2), ('посвети фонарик', 2), ('свет посвети', 2)]
# Validation is the only split the acceptance gate scores. It is not the report.
OLD_VAL = [('громкость громче', 0), ('тише громче', 0), ('звук громкость тише', 0),
           ('минут', 1), ('свет', 2), ('фонарик свет посвети', 2)]
# Holdout is reported after the decision. The gate function cannot see it.
OLD_HOLDOUT = [('звук громкость', 0), ('громче', 0), ('громкость громче тише', 0),
               ('отсчёт', 1), ('посвети', 2), ('звук громче громкость', 0)]
NEW_TRAIN = [('будильник секунд', 1), ('будильник минут', 1), ('будильник таймер', 1),
             ('лампа ярче', 2), ('лампа посвети', 2), ('ярче фонарик', 2)]
NEW_VAL = [('будильник', 1), ('лампа', 2), ('секунд таймер', 1), ('ярче свет', 2)]
NEW_HOLDOUT = [('секунд', 1), ('ярче', 2), ('будильник отсчёт', 1), ('лампа фонарик', 2)]
# Human labels. A probe that is already correct must not become wrong.
# 'тише' stays volume when the current model already says volume.
CRITICAL_PROBES = (('тише', 0), ('громкость', 0), ('звук', 0), ('таймер', 1), ('фонарик', 2))
SEED = 20261021

def named_splits():
    return {
        'old_train': OLD_TRAIN,
        'old_val': OLD_VAL,
        'old_holdout': OLD_HOLDOUT,
        'new_train': NEW_TRAIN,
        'new_val': NEW_VAL,
        'new_holdout': NEW_HOLDOUT,
        'probes': list(CRITICAL_PROBES),
    }

def features(s):
    words = set(s.lower().split())
    return np.array([float(w in words) for w in VOCAB])

def accuracy(W, b, data):
    return sum(int(np.argmax(features(t) @ W + b) == y) for t, y in data)

def train(W, b, data, epochs, seed):
    rng = np.random.default_rng(seed)
    W, b = W.copy(), b.copy()
    for _ in range(epochs):
        for idx in rng.permutation(len(data)):
            text, label = data[int(idx)]
            x = features(text)
            z = x @ W + b
            p = np.exp(z - z.max()); p /= p.sum()
            p[label] -= 1
            W -= 0.12 * np.outer(x, p)
            b -= 0.12 * p
    return W, b

def main():
    try:
        acceptance.assert_no_feature_leakage(named_splits(), features)
    except acceptance.LeakageError as exc:
        print(json.dumps({'status': 'REJECT', 'reason': exc.reason,
                          'overlaps': exc.overlaps}, ensure_ascii=False))
        raise SystemExit(2)
    rng = np.random.default_rng(SEED)
    W0 = rng.normal(0, 0.01, (len(VOCAB), len(LABELS)))
    b0 = np.zeros(len(LABELS))
    W1, b1 = train(W0, b0, OLD_TRAIN, 90, SEED)
    W2, b2 = train(W1, b1, OLD_TRAIN + NEW_TRAIN, 90, SEED + 1)
    trusted = list(OLD_TRAIN) + list(CRITICAL_PROBES)
    decision = acceptance.accept_or_rollback(
        W1, b1, W2, b2,
        update=NEW_TRAIN, trusted=trusted,
        val_old=OLD_VAL, val_new=NEW_VAL,
        probes=CRITICAL_PROBES, feature_fn=features,
        provenance='owner_labelled')
    # Holdout is computed only after the decision and is not passed into it.
    kept_w, kept_b = decision['W'], decision['b']
    old_holdout_before = accuracy(W1, b1, OLD_HOLDOUT)
    new_holdout_before = accuracy(W1, b1, NEW_HOLDOUT)
    old_holdout = accuracy(kept_w, kept_b, OLD_HOLDOUT)
    new_holdout = accuracy(kept_w, kept_b, NEW_HOLDOUT)
    out = wi.prepare_output_path(Path(__file__).with_name('continual_weights.npz'))
    wi.atomic_savez(out, W=kept_w, b=kept_b, vocabulary=np.array(VOCAB), labels=np.array(LABELS))
    with np.load(out, allow_pickle=False) as saved:
        assert np.array_equal(saved['W'], kept_w)
        assert np.array_equal(saved['b'], kept_b)
    digest = hashlib.sha256(out.read_bytes()).hexdigest()
    report = {
        'model': 'Jarvis-owned from-scratch linear classifier',
        'accepted': decision['accepted'],
        'rolled_back': decision['rolled_back'],
        'reasons': decision['reasons'],
        'val': decision['val'],
        'old_holdout_before': f'{old_holdout_before}/{len(OLD_HOLDOUT)}',
        'old_holdout': f'{old_holdout}/{len(OLD_HOLDOUT)}',
        'new_holdout_before': f'{new_holdout_before}/{len(NEW_HOLDOUT)}',
        'new_holdout': f'{new_holdout}/{len(NEW_HOLDOUT)}',
        'holdout_used_for_acceptance': False,
        'update_provenance': 'owner_labelled',
        'owner_reference_updated_by_training': False,
        'weights_sha256': digest,
        'android': 'NOT_RUN',
        'production': 'OFF',
        'weights': str(out),
    }
    print(json.dumps(report, ensure_ascii=False, indent=2))
    if not decision['accepted']:
        raise SystemExit(1)

if __name__ == '__main__':
    main()
