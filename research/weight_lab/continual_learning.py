"""Jarvis-owned, from-scratch trainable linear intent model; isolated research only.
No pretrained weights, network, Android access, permissions, or autonomous code edits.
An explicit human-labelled dataset is the sole training authority.
"""
import json
from pathlib import Path
import numpy as np

LABELS = ('volume', 'timer', 'flashlight')
VOCAB = ('звук', 'громкость', 'тише', 'громче', 'таймер', 'минут', 'отсчёт',
         'фонарик', 'свет', 'посвети', 'будильник', 'секунд', 'лампа', 'ярче')
OLD_TRAIN = [('звук громче', 0), ('громкость тише', 0), ('звук тише', 0),
             ('таймер минут', 1), ('отсчёт минут', 1), ('таймер отсчёт', 1),
             ('фонарик свет', 2), ('посвети фонарик', 2), ('свет посвети', 2)]
OLD_TEST = [('громкость громче', 0), ('минут таймер', 1), ('посвети свет', 2),
            ('звук громкость', 0), ('отсчёт таймер', 1), ('фонарик посвети', 2)]
NEW_TRAIN = [('будильник секунд', 1), ('лампа ярче', 2), ('громче звук', 0),
             ('будильник минут', 1), ('лампа посвети', 2), ('ярче фонарик', 2)]
NEW_TEST = [('будильник', 1), ('секунд', 1), ('лампа', 2),
            ('ярче', 2)]
SEED = 20261021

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
    rng = np.random.default_rng(SEED)
    W0 = rng.normal(0, 0.01, (len(VOCAB), len(LABELS)))
    b0 = np.zeros(len(LABELS))
    W1, b1 = train(W0, b0, OLD_TRAIN, 90, SEED)
    old_before = accuracy(W1, b1, OLD_TEST)
    new_before = accuracy(W1, b1, NEW_TEST)
    W2, b2 = train(W1, b1, OLD_TRAIN + NEW_TRAIN, 90, SEED + 1)
    old_after = accuracy(W2, b2, OLD_TEST)
    new_after = accuracy(W2, b2, NEW_TEST)
    accepted = old_after >= old_before and new_after > new_before
    if not accepted:
        W2, b2 = W1, b1
    out = Path(__file__).with_name('continual_weights.npz')
    np.savez(out, W=W2, b=b2, vocabulary=np.array(VOCAB), labels=np.array(LABELS))
    with np.load(out, allow_pickle=False) as saved:
        assert np.array_equal(saved['W'], W2)
        assert np.array_equal(saved['b'], b2)
        assert accuracy(saved['W'], saved['b'], OLD_TEST) >= old_before
    assert accepted, 'Continual-learning update failed independent acceptance gate'
    print(json.dumps({'model': 'Jarvis-owned from-scratch linear classifier',
        'old_test_before': f'{old_before}/{len(OLD_TEST)}',
        'old_test_after': f'{old_after}/{len(OLD_TEST)}',
        'new_test_before': f'{new_before}/{len(NEW_TEST)}',
        'new_test_after': f'{new_after}/{len(NEW_TEST)}',
        'accepted': accepted, 'android': 'NOT_RUN', 'production': 'OFF',
        'weights': str(out)}, ensure_ascii=False, indent=2))

if __name__ == '__main__':
    main()
