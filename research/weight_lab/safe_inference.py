"""Isolated safety gate for the existing toy weights; never dispatches Android actions."""
from pathlib import Path
import re
import numpy as np
import continual_learning as m

NEGATIONS = frozenset({'не', 'нет', 'нельзя', 'отмена', 'отмени', 'без'})
ROOT = Path(__file__).parent

def classify(text, weights_path=ROOT / 'continual_weights.npz'):
    tokens = re.findall(r'[^\W_]+', text.lower(), flags=re.UNICODE)
    with np.load(weights_path, allow_pickle=False) as z:
        W, b = z['W'], z['b']
        if not np.isfinite(W).all() or not np.isfinite(b).all():
            return {'status': 'REJECT', 'reason': 'invalid_weights'}
        if W.shape != (len(m.VOCAB), len(m.LABELS)) or b.shape != (len(m.LABELS),):
            return {'status': 'REJECT', 'reason': 'incompatible_weights'}
        if tuple(z['vocabulary']) != m.VOCAB or tuple(z['labels']) != m.LABELS:
            return {'status': 'REJECT', 'reason': 'incompatible_schema'}
    if not tokens:
        return {'status': 'REJECT', 'reason': 'empty'}
    if NEGATIONS.intersection(tokens):
        return {'status': 'REJECT', 'reason': 'negation_or_cancel'}
    recognized = set(tokens).intersection(m.VOCAB)
    if not recognized:
        return {'status': 'REJECT', 'reason': 'unknown_vocabulary'}
    domains = [set(('звук', 'громкость', 'тише', 'громче')),
               set(('таймер', 'минут', 'отсчёт', 'будильник', 'секунд')),
               set(('фонарик', 'свет', 'посвети', 'лампа', 'ярче'))]
    if sum(bool(recognized.intersection(domain)) for domain in domains) != 1:
        return {'status': 'REJECT', 'reason': 'mixed_intent'}
    x = np.array([float(w in recognized) for w in m.VOCAB])
    logits = x @ W + b
    probs = np.exp(logits - logits.max()); probs /= probs.sum()
    return {'status': 'CANDIDATE_ONLY', 'intent': m.LABELS[int(probs.argmax())],
            'confidence': round(float(probs.max()), 5), 'authorized': False}
