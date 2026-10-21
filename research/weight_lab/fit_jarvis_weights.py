"""Research-only tuning of EXISTING Weight Lab parameters; no production activation."""
import argparse
import json
from pathlib import Path
import numpy as np
import continual_learning as m
import acceptance

def train(data, lr, epochs, l2, seed):
    rng = np.random.default_rng(seed)
    w = rng.normal(0, 0.01, (len(m.VOCAB), len(m.LABELS)))
    b = np.zeros(len(m.LABELS))
    for _ in range(epochs):
        for idx in rng.permutation(len(data)):
            text, label = data[int(idx)]
            x = np.asarray(m.features(text), dtype=np.float64)
            z = x @ w + b
            p = np.exp(z - z.max()); p /= p.sum(); p[int(label)] -= 1
            w -= lr * (np.outer(x, p) + l2 * w)
            b -= lr * p
    return w, b

def score(w, b, data):
    return {'correct': sum(int(np.argmax(m.features(s) @ w + b) == y)
                           for s, y in data), 'total': len(data)}

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--out', required=True)
    args = parser.parse_args()
    splits = m.named_splits()
    acceptance.assert_no_feature_leakage(splits, m.features)
    old = splits['old_train']; new = splits['new_train']
    old_val = list(splits['old_val']) + list(splits['probes'])
    new_val = splits['new_val']
    choices = []
    for lr in (0.025, 0.05, 0.10, 0.12, 0.20):
        for epochs in (20, 50, 90, 140):
            for l2 in (0.0, 0.0001, 0.001, 0.01):
                w, b = train(old + new, lr, epochs, l2, m.SEED)
                a, c = score(w, b, old_val)['correct'], score(w, b, new_val)['correct']
                choices.append((a + c, a, c, -epochs, -lr, -l2, lr, epochs, l2))
    best = max(choices)
    lr, epochs, l2 = best[-3:]
    w, b = train(old + new, lr, epochs, l2, m.SEED)
    base_w, base_b = train(old, lr, epochs, l2, m.SEED)
    result = {
        'status': 'RESEARCH_ONLY_NOT_APPROVED',
        'model': 'bag_of_words_linear_softmax',
        'parameters': int(w.size + b.size), 'candidate_count': len(choices),
        'selection': {'learning_rate': lr, 'epochs': epochs, 'l2': l2},
        'baseline_old_only': {
            'old_holdout': score(base_w, base_b, splits['old_holdout']),
            'new_holdout': score(base_w, base_b, splits['new_holdout'])},
        'candidate_old_plus_new': {
            'old_validation': score(w, b, old_val),
            'new_validation': score(w, b, new_val),
            'old_holdout': score(w, b, splits['old_holdout']),
            'new_holdout': score(w, b, splits['new_holdout'])},
        'activation': False, 'android_test': 'NOT_RUN',
        'cell_integration': False, 'cognitive_core_integration': False,
        'limitations': ['toy dataset', 'small holdout', 'not owner-signed',
                        'no model weights promoted']
    }
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(result, ensure_ascii=False, indent=2))

if __name__ == '__main__':
    main()
