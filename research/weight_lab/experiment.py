"""Isolated toy experiment: trainable weights for selecting a Jarvis-style intent.
No Android integration, no privileges, no network and no code generation.
Train and test phrases are disjoint in bag-of-words feature space.
The previous test list repeated four training phrases with the words swapped;
that overlap is gone. The 2/6 to 6/6 figure belongs to that old list.
"""
import json
from pathlib import Path
import numpy as np
import acceptance
import weights_integrity as wi

SEED = 20261021
LABELS = ['volume', 'timer', 'flashlight']
VOCAB = ['звук', 'громкость', 'тише', 'громче', 'таймер', 'минут', 'отсчёт', 'фонарик', 'свет', 'посвети']
TRAIN = [
    ('звук громче', 0), ('громкость тише', 0), ('звук тише', 0),
    ('таймер минут', 1), ('отсчёт минут', 1), ('таймер отсчёт', 1),
    ('фонарик свет', 2), ('посвети фонарик', 2), ('свет посвети', 2),
]
TEST = [
    ('громкость громче', 0), ('звук громкость', 0), ('тише громче', 0),
    ('таймер', 1), ('минут', 1), ('отсчёт', 1),
    ('фонарик', 2), ('свет', 2), ('посвети', 2),
]

def features(text):
    words = set(text.lower().split())
    return np.array([float(w in words) for w in VOCAB], dtype=np.float64)

def score(W, b, dataset):
    return sum(int(np.argmax(features(t) @ W + b) == y) for t, y in dataset)

def main(output_dir=None):
    try:
        acceptance.assert_no_feature_leakage({'train': TRAIN, 'test': TEST}, features)
    except acceptance.LeakageError as exc:
        print(json.dumps({'status': 'REJECT', 'reason': exc.reason,
                          'overlaps': exc.overlaps}, ensure_ascii=False))
        raise SystemExit(2)
    rng = np.random.default_rng(SEED)
    W = rng.normal(0, .01, (len(VOCAB), len(LABELS)))
    b = np.zeros(len(LABELS))
    initial = score(W, b, TEST)
    for _ in range(100):
        for i in rng.permutation(len(TRAIN)):
            text, label = TRAIN[int(i)]
            x = features(text)
            z = x @ W + b
            p = np.exp(z - z.max()); p /= p.sum()
            grad = p.copy(); grad[label] -= 1
            W -= .15 * np.outer(x, grad)
            b -= .15 * grad
    final = score(W, b, TEST)
    assert final == len(TEST), f'Expected all held-out toy examples correct, got {final}'
    assert final > initial, f'No demonstrated improvement: {initial} -> {final}'
    directory = Path(output_dir) if output_dir is not None else Path(__file__).resolve().parent
    path = wi.prepare_output_path(Path(directory) / 'weights.npz')
    wi.atomic_savez(path, W=W, b=b, vocabulary=np.array(VOCAB), labels=np.array(LABELS))
    reloaded = np.load(path, allow_pickle=False)
    assert score(reloaded['W'], reloaded['b'], TEST) == final
    try:
        binding = wi.enforce_loaded_weights(
            reloaded['W'], reloaded['b'],
            target=path, checkpoint_dir=directory / 'verified_checkpoint')
    except wi.WeightsIntegrityError as exc:
        print(json.dumps({
            'status': 'REJECT', 'reason': exc.reason, 'authorized': False,
        }, ensure_ascii=False))
        raise SystemExit(1)
    result = {'seed': SEED, 'training_examples': len(TRAIN), 'held_out_examples': len(TEST),
              'correct_before': initial, 'correct_after': final, 'weights_saved': str(path),
              'weight_binding': binding['status'],
              'android_test': 'NOT_RUN', 'jarvis_integration': False}
    print(json.dumps(result, ensure_ascii=False, indent=2))

if __name__ == '__main__':
    main()
