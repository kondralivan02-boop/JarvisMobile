"""Isolated safety gate for the existing toy weights; never dispatches Android actions.

Weights are loaded only through ``weights_integrity``. A SHA-256 match against
the owner manifest proves the file bytes are unchanged. It does not prove
quality, accuracy, or safety. A bad file returns REJECT and does not raise.
"""
from pathlib import Path
import re
import numpy as np
import continual_learning as m
import weights_integrity as wi

NEGATIONS = frozenset({'не', 'нет', 'нельзя', 'отмена', 'отмени', 'без'})
ROOT = Path(__file__).parent
DEFAULT_WEIGHTS = ROOT / 'continual_weights.npz'
DEFAULT_MANIFEST = ROOT / 'trusted' / 'manifest.json'

def classify(text, weights_path=None, manifest_path=None, verified_checkpoint_dir=None):
    if weights_path is None:
        weights_path = DEFAULT_WEIGHTS
    if manifest_path is None:
        manifest_path = DEFAULT_MANIFEST
    loaded = wi.inspect_weights(
        weights_path, manifest_path,
        expected_vocabulary=m.VOCAB, expected_labels=m.LABELS,
        expected_shape=((len(m.VOCAB), len(m.LABELS)), (len(m.LABELS),)),
        rollback_checkpoint_dir=verified_checkpoint_dir,
        rollback_target=weights_path)
    if not loaded['ok']:
        return {
            'status': 'REJECT',
            'reason': loaded['reason'],
            'authorized': False,
            'rolled_back': bool(loaded.get('rolled_back')),
        }
    W, b = loaded['W'], loaded['b']
    tokens = re.findall(r'[^\W_]+', text.lower(), flags=re.UNICODE)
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
