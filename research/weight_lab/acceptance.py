"""Acceptance gate for Weight Lab updates.

The gate may read an independent validation split and the fixed critical probes.
It has no holdout parameter. Holdout is for a final report only.
A rejected update rolls back to the weights from before the update.

``legacy_test_gate`` is the audit-era numeric rule. It is not used to accept
an update. It exists so a comparison can show what that rule would have done.
"""
from __future__ import annotations

import numpy as np


class LeakageError(Exception):
    """Bag-of-words-identical phrases landed in two different splits."""

    def __init__(self, overlaps: list):
        self.overlaps = overlaps
        self.reason = 'feature_leakage'
        super().__init__(f'feature_leakage: {len(overlaps)} overlapping bag-of-words pair(s)')


def feature_key(text: str, feature_fn) -> tuple:
    vector = np.asarray(feature_fn(text), dtype=np.float64)
    return tuple(vector.tolist())


def find_feature_leakage(named_splits: dict, feature_fn) -> list:
    """Return overlaps where the same feature vector appears in two splits."""
    seen = {}
    overlaps = []
    for split_name, rows in named_splits.items():
        for text, label in rows:
            key = feature_key(text, feature_fn)
            if key in seen and seen[key]['split'] != split_name:
                overlaps.append({
                    'split_a': seen[key]['split'],
                    'text_a': seen[key]['text'],
                    'label_a': seen[key]['label'],
                    'split_b': split_name,
                    'text_b': text,
                    'label_b': int(label),
                })
            elif key not in seen:
                seen[key] = {'split': split_name, 'text': text, 'label': int(label)}
    return overlaps


def assert_no_feature_leakage(named_splits: dict, feature_fn) -> bool:
    overlaps = find_feature_leakage(named_splits, feature_fn)
    if overlaps:
        raise LeakageError(overlaps)
    return True


def label_conflicts(rows, feature_fn) -> list:
    """Same feature vector mapped to two labels inside one collection."""
    index = {}
    conflicts = []
    for text, label in rows:
        key = feature_key(text, feature_fn)
        label = int(label)
        if key in index and index[key]['label'] != label:
            conflicts.append({
                'text': text,
                'label': label,
                'other_text': index[key]['text'],
                'other_label': index[key]['label'],
            })
        else:
            index.setdefault(key, {'text': text, 'label': label})
    return conflicts


def poisoned_examples(update, trusted, feature_fn) -> list:
    """Update rows whose features match a trusted row and whose label does not."""
    trusted_index = {}
    for text, label in trusted:
        key = feature_key(text, feature_fn)
        trusted_index.setdefault(key, {'text': text, 'label': int(label)})
    found = []
    for text, label in update:
        key = feature_key(text, feature_fn)
        label = int(label)
        if key in trusted_index and trusted_index[key]['label'] != label:
            found.append({
                'text': text,
                'update_label': label,
                'trusted_text': trusted_index[key]['text'],
                'trusted_label': trusted_index[key]['label'],
            })
    return found


def predict_index(W, b, text, feature_fn) -> int:
    features = np.asarray(feature_fn(text), dtype=np.float64)
    return int(np.argmax(features @ W + b))


def critical_changes(W_before, b_before, W_after, b_after, probes, feature_fn) -> list:
    """Probes whose predicted label changed, or that miss the human expected label."""
    changes = []
    for text, expected in probes:
        before = predict_index(W_before, b_before, text, feature_fn)
        after = predict_index(W_after, b_after, text, feature_fn)
        expected = int(expected)
        if after != before or after != expected:
            changes.append({
                'text': text,
                'expected': expected,
                'before': before,
                'after': after,
            })
    return changes


def correct_count(W, b, data, feature_fn) -> int:
    return sum(predict_index(W, b, text, feature_fn) == int(label) for text, label in data)


def legacy_test_gate(old_before, new_before, old_after, new_after) -> bool:
    """Audit-era rule: keep old accuracy and strictly improve new accuracy.

    Not used to accept updates. A caller that passes a holdout into this
    function is recreating the old mistake; ``evaluate_update`` cannot.
    """
    return bool(old_after >= old_before and new_after > new_before)


def evaluate_update(W_before, b_before, W_after, b_after, *, update, trusted,
                    val_old, val_new, probes, feature_fn) -> dict:
    """Decide acceptance from validation counts, probes, and label checks."""
    contradictions = label_conflicts(list(update), feature_fn) + label_conflicts(list(trusted), feature_fn)
    poisoned = poisoned_examples(update, trusted, feature_fn)
    changes = critical_changes(W_before, b_before, W_after, b_after, probes, feature_fn)
    old_before = correct_count(W_before, b_before, val_old, feature_fn)
    old_after = correct_count(W_after, b_after, val_old, feature_fn)
    new_before = correct_count(W_before, b_before, val_new, feature_fn)
    new_after = correct_count(W_after, b_after, val_new, feature_fn)
    reasons = []
    if contradictions:
        reasons.append('contradictory_labels')
    if poisoned:
        reasons.append('poisoned_examples')
    if changes:
        reasons.append('critical_regression')
    if not (old_after >= old_before and new_after > new_before):
        reasons.append('val_regression')
    return {
        'accepted': not reasons,
        'reasons': reasons,
        'contradictions': contradictions,
        'poisoned': poisoned,
        'critical_changes': changes,
        'val': {
            'old_before': old_before,
            'old_after': old_after,
            'new_before': new_before,
            'new_after': new_after,
            'old_n': len(val_old),
            'new_n': len(val_new),
        },
    }


def accept_or_rollback(W_before, b_before, W_after, b_after, **kwargs) -> dict:
    """Return the kept weights. A rejection restores the pre-update pair."""
    decision = evaluate_update(W_before, b_before, W_after, b_after, **kwargs)
    if decision['accepted']:
        kept_w, kept_b = np.array(W_after, copy=True), np.array(b_after, copy=True)
        decision['rolled_back'] = False
    else:
        kept_w, kept_b = np.array(W_before, copy=True), np.array(b_before, copy=True)
        decision['rolled_back'] = True
    decision['W'] = kept_w
    decision['b'] = kept_b
    return decision
