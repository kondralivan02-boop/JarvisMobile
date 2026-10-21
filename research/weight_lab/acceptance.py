"""Acceptance gate for Weight Lab updates.

The gate may read an independent validation split and the fixed critical probes.
It has no holdout parameter. Holdout is for a final report only.
A rejected update rolls back to the weights from before the update.

A critical probe counts as a regression only when its prediction leaves the
trusted label (correct→wrong). wrong→correct is an improvement. correct→correct
is unchanged. wrong→wrong is neither a regression nor an improvement.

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


def _row_view(text, label, feature_fn) -> dict:
    vector = np.asarray(feature_fn(text), dtype=np.float64)
    return {
        'text': text,
        'label': int(label),
        'key': tuple(vector.tolist()),
        'tokens': frozenset(index for index, value in enumerate(vector.tolist()) if value != 0.0),
    }


def _conflicting_rows(update, reference, feature_fn, partial_kind: str) -> list:
    """Rows in ``update`` that disagree with ``reference``.

    ``exact`` is the same bag of words. ``partial_kind`` is a non-identical bag
    that still shares an in-vocabulary token (a paraphrase / near copy).
    Same-label overlaps are not conflicts. An empty bag shares no token.
    """
    reference_rows = [_row_view(text, label, feature_fn) for text, label in reference]
    found = []
    seen = set()
    for text, label in update:
        current = _row_view(text, label, feature_fn)
        for row in reference_rows:
            if row['label'] == current['label']:
                continue
            if row['key'] == current['key']:
                kind = 'exact'
            elif current['tokens'] and (current['tokens'] & row['tokens']):
                kind = partial_kind
            else:
                continue
            marker = (current['text'], current['label'], row['text'], row['label'], kind)
            if marker in seen:
                continue
            seen.add(marker)
            found.append({
                'text': current['text'],
                'update_label': current['label'],
                'trusted_text': row['text'],
                'trusted_label': row['label'],
                'kind': kind,
            })
    return found


def poisoned_examples(update, trusted, feature_fn) -> list:
    """Trusted-label conflicts: exact bag, or a shared token with a different label.

    Exact text lookup of a probe is not the only signal. A paraphrase that
    keeps one trusted in-vocabulary token and changes the label is included
    with ``kind='shared_token'``.
    """
    return _conflicting_rows(update, trusted, feature_fn, 'shared_token')


def conflicts_across(prior, update, feature_fn) -> list:
    """Contradictions between an earlier update and this one.

    The same bag with a new label is ``kind='exact'`` (word order included).
    A different bag that reuses an in-vocabulary token under a new label is
    ``kind='paraphrase'``. A single update that never sees ``prior`` cannot
    raise these.
    """
    return _conflicting_rows(update, prior, feature_fn, 'paraphrase')


def predict_index(W, b, text, feature_fn) -> int:
    features = np.asarray(feature_fn(text), dtype=np.float64)
    return int(np.argmax(features @ W + b))


def probe_outcome(before: int, after: int, expected: int) -> str:
    """One of correct_to_wrong, wrong_to_correct, correct_to_correct, wrong_to_wrong."""
    before, after, expected = int(before), int(after), int(expected)
    if before == expected and after == expected:
        return 'correct_to_correct'
    if before == expected and after != expected:
        return 'correct_to_wrong'
    if before != expected and after == expected:
        return 'wrong_to_correct'
    return 'wrong_to_wrong'


def is_critical_regression(before: int, after: int, expected: int) -> bool:
    """True only when a correct trusted label becomes a different label."""
    return probe_outcome(before, after, expected) == 'correct_to_wrong'


def is_probe_improvement(before: int, after: int, expected: int) -> bool:
    """True only for wrong→correct. wrong→wrong is not an improvement."""
    return probe_outcome(before, after, expected) == 'wrong_to_correct'


def probe_transitions(W_before, b_before, W_after, b_after, probes, feature_fn) -> list:
    """Classify every probe. Improvements are recorded and are not regressions."""
    rows = []
    for text, expected in probes:
        before = predict_index(W_before, b_before, text, feature_fn)
        after = predict_index(W_after, b_after, text, feature_fn)
        expected = int(expected)
        outcome = probe_outcome(before, after, expected)
        rows.append({
            'text': text,
            'expected': expected,
            'before': before,
            'after': after,
            'outcome': outcome,
            'regression': outcome == 'correct_to_wrong',
            'improvement': outcome == 'wrong_to_correct',
        })
    return rows


def critical_changes(W_before, b_before, W_after, b_after, probes, feature_fn) -> list:
    """Probes that moved correct→wrong. wrong→correct and wrong→wrong are omitted."""
    return [row for row in probe_transitions(
        W_before, b_before, W_after, b_after, probes, feature_fn) if row['regression']]


def correct_count(W, b, data, feature_fn) -> int:
    return sum(predict_index(W, b, text, feature_fn) == int(label) for text, label in data)


def legacy_test_gate(old_before, new_before, old_after, new_after) -> bool:
    """Audit-era rule: keep old accuracy and strictly improve new accuracy.

    Not used to accept updates. A caller that passes a holdout into this
    function is recreating the old mistake; ``evaluate_update`` cannot.
    """
    return bool(old_after >= old_before and new_after > new_before)


def evaluate_update(W_before, b_before, W_after, b_after, *, update, trusted,
                    val_old, val_new, probes, feature_fn, history=()) -> dict:
    """Decide acceptance from validation counts, probes, and label checks.

    ``history`` is labels presented by earlier updates. A contradiction across
    updates is visible only through that ledger. Holdout is not an argument.
    """
    within = label_conflicts(list(update), feature_fn) + label_conflicts(list(trusted), feature_fn)
    across = conflicts_across(history, update, feature_fn)
    contradictions = within + across
    poisoned = poisoned_examples(update, trusted, feature_fn)
    transitions = probe_transitions(W_before, b_before, W_after, b_after, probes, feature_fn)
    changes = [row for row in transitions if row['regression']]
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
        'cross_update_contradictions': across,
        'poisoned': poisoned,
        'probe_transitions': transitions,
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
