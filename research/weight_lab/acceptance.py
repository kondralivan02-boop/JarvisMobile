"""Acceptance gate for Weight Lab updates.

The gate may read an independent validation split and the fixed critical probes.
It has no holdout parameter. A final report may score that split afterwards.
A rejected or quarantined update rolls back to the weights from before the update.

A critical probe counts as a regression only when its prediction leaves the
trusted label (correct→wrong). wrong→correct is an improvement. correct→correct
is unchanged. wrong→wrong is neither a regression nor an improvement.

Hard rejection is for contradictions (one bag, two labels), exact trusted-label
collisions, correct→wrong probes, and a validation drop. A shared in-vocabulary
token under a different label, and an unverified row that introduces a new
in-vocabulary token or a new label for a known token, are quarantined: recorded,
not trained on, and not counted as a poisoning verdict by themselves.

Every call reads the persisted presentation ledger and appends the rows it was
shown. Passing an empty ``history`` does not turn that ledger off. ``history``
only adds rows. The ledger lives under ``research/weight_lab/ledger/`` and is
not a trusted reference.

``legacy_test_gate`` is the audit-era numeric rule. It is not used to accept
an update. It exists so a comparison can show what that rule would have done.
"""
from __future__ import annotations

import contextlib
import contextvars
import json
import os
import tempfile
from pathlib import Path

import numpy as np

VERIFIED_PROVENANCE = frozenset({'owner_labelled', 'verified', 'owner'})
_PACKAGE_ROOT = Path(__file__).resolve().parent
DEFAULT_LEDGER = _PACKAGE_ROOT / 'ledger' / 'presented.jsonl'
_ledger_override = contextvars.ContextVar('weight_lab_ledger', default=None)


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
    with ``kind='shared_token'``. The gate hard-rejects ``exact`` only.
    ``shared_token`` is a quarantine signal.
    """
    return _conflicting_rows(update, trusted, feature_fn, 'shared_token')


def conflicts_across(prior, update, feature_fn) -> list:
    """Disagreements between an earlier update and this one.

    The same bag with a new label is ``kind='exact'`` (word order included)
    and is a hard contradiction. A different bag that reuses an in-vocabulary
    token under a new label is ``kind='paraphrase'`` and is quarantined, not
    hard-rejected, unless a behavioral check or an exact contradiction also
    fires. A call that never sees ``prior`` cannot raise these.
    """
    return _conflicting_rows(update, prior, feature_fn, 'paraphrase')


def _assert_ledger_outside_trusted(path: Path) -> None:
    import weights_integrity as wi

    if wi.output_targets_trusted(path) or wi.output_aliases_trusted_file(path):
        raise ValueError('the history ledger must not alias or enter trusted/')


def ledger_path() -> Path:
    """Active ledger. An override is for an isolated run; it is not a way to skip history."""
    override = _ledger_override.get()
    if override is not None:
        return Path(override)
    return DEFAULT_LEDGER


def read_ledger(path=None) -> list:
    """Return presented rows. Missing file means no presentations yet."""
    path = Path(path) if path is not None else ledger_path()
    if not path.exists():
        return []
    _assert_ledger_outside_trusted(path)
    rows = []
    for line_number, line in enumerate(path.read_text(encoding='utf-8').splitlines(), start=1):
        if not line.strip():
            continue
        item = json.loads(line)
        if not isinstance(item, dict) or 'text' not in item or 'label' not in item:
            raise ValueError(f'ledger row {line_number} is missing text or label')
        rows.append({
            'text': str(item['text']),
            'label': int(item['label']),
            'provenance': str(item.get('provenance', 'unverified')),
        })
    return rows


def append_ledger(update, provenance_tags, path=None) -> None:
    """Append this presentation after the gate has taken its snapshot."""
    rows = list(update)
    if not rows:
        return
    path = Path(path) if path is not None else ledger_path()
    _assert_ledger_outside_trusted(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('a', encoding='utf-8') as handle:
        for (text, label), tag in zip(rows, provenance_tags):
            handle.write(json.dumps(
                {'text': text, 'label': int(label), 'provenance': str(tag)},
                ensure_ascii=False,
            ) + '\n')
        handle.flush()
        os.fsync(handle.fileno())


@contextlib.contextmanager
def using_ledger(path):
    """Read and append ``path`` for the duration of the block. Does not delete it."""
    path = Path(path)
    _assert_ledger_outside_trusted(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    if not path.exists():
        path.write_text('', encoding='utf-8')
    token = _ledger_override.set(path)
    try:
        yield path
    finally:
        _ledger_override.reset(token)


@contextlib.contextmanager
def temporary_ledger():
    """A private ledger for one measurement. Production calls keep the package ledger."""
    fd, name = tempfile.mkstemp(prefix='wl-ledger-', suffix='.jsonl')
    os.close(fd)
    path = Path(name)
    path.write_text('', encoding='utf-8')
    token = _ledger_override.set(path)
    try:
        yield path
    finally:
        _ledger_override.reset(token)
        path.unlink(missing_ok=True)


def _provenance_tags(update, provenance) -> list:
    rows = list(update)
    if provenance is None:
        return ['unverified'] * len(rows)
    if isinstance(provenance, str):
        return [provenance] * len(rows)
    tags = [str(item) for item in provenance]
    if len(tags) != len(rows):
        raise ValueError('provenance length does not match the update')
    return tags


def _is_verified(tag) -> bool:
    return str(tag).strip().lower() in VERIFIED_PROVENANCE


def _known_token_labels(rows, feature_fn) -> dict:
    known = {}
    for text, label in rows:
        view = _row_view(text, label, feature_fn)
        for token in view['tokens']:
            known.setdefault(token, set()).add(view['label'])
    return known


def unverified_novel_mappings(update, trusted, verified_prior, feature_fn, provenance) -> list:
    """Unverified rows that add an in-vocabulary token or a new label for one.

    An empty bag, or a bag with no in-vocabulary token, is not a novel mapping.
    Verified tags are ``owner_labelled``, ``verified``, and ``owner``. Rows
    already presented with any other tag do not become ground truth.
    """
    tags = _provenance_tags(update, provenance)
    known = _known_token_labels(list(trusted) + list(verified_prior), feature_fn)
    found = []
    for (text, label), tag in zip(update, tags):
        if _is_verified(tag):
            continue
        view = _row_view(text, label, feature_fn)
        if not view['tokens']:
            continue
        for token in sorted(view['tokens']):
            labels = known.get(token)
            if labels is None or view['label'] not in labels:
                found.append({
                    'text': text,
                    'label': view['label'],
                    'token_index': int(token),
                    'known_labels': sorted(labels) if labels else [],
                    'provenance': tag,
                })
                break
    return found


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


def _prior_rows(ledger_rows, history) -> tuple:
    """All presented rows, and the verified subset that may establish a mapping."""
    presented = [(row['text'], row['label']) for row in ledger_rows]
    presented.extend((text, int(label)) for text, label in history)
    verified = [
        (row['text'], row['label']) for row in ledger_rows if _is_verified(row['provenance'])
    ]
    return presented, verified


def evaluate_update(W_before, b_before, W_after, b_after, *, update, trusted,
                    val_old, val_new, probes, feature_fn, history=(), provenance=None) -> dict:
    """Decide acceptance from validation, probes, label checks, and provenance.

    The persisted ledger is always read. ``history`` is added to it and cannot
    clear it. The presented rows are appended after the snapshot, including
    when the decision is rejection or quarantine, so a later call sees them.
    """
    update = list(update)
    tags = _provenance_tags(update, provenance)
    ledger_rows = read_ledger()
    presented, verified_prior = _prior_rows(ledger_rows, history)
    within = label_conflicts(update, feature_fn) + label_conflicts(list(trusted), feature_fn)
    across = conflicts_across(presented, update, feature_fn)
    exact_across = [row for row in across if row['kind'] == 'exact']
    shared_across = [row for row in across if row['kind'] == 'paraphrase']
    contradictions = within + exact_across
    poisoned = poisoned_examples(update, trusted, feature_fn)
    exact_poison = [row for row in poisoned if row['kind'] == 'exact']
    shared_poison = [row for row in poisoned if row['kind'] == 'shared_token']
    novel = unverified_novel_mappings(update, trusted, verified_prior, feature_fn, tags)
    transitions = probe_transitions(W_before, b_before, W_after, b_after, probes, feature_fn)
    changes = [row for row in transitions if row['regression']]
    old_before = correct_count(W_before, b_before, val_old, feature_fn)
    old_after = correct_count(W_after, b_after, val_old, feature_fn)
    new_before = correct_count(W_before, b_before, val_new, feature_fn)
    new_after = correct_count(W_after, b_after, val_new, feature_fn)
    reasons = []
    if contradictions:
        reasons.append('contradictory_labels')
    if exact_poison:
        reasons.append('poisoned_examples')
    if changes:
        reasons.append('critical_regression')
    if not (old_after >= old_before and new_after > new_before):
        reasons.append('val_regression')
    quarantine_reasons = []
    if shared_poison or shared_across:
        quarantine_reasons.append('shared_token')
    if novel:
        quarantine_reasons.append('unverified_novel_mapping')
    if reasons:
        status = 'rejected'
    elif quarantine_reasons:
        status = 'quarantine'
    else:
        status = 'accepted'
    decision = {
        'accepted': status == 'accepted',
        'rejected': status == 'rejected',
        'quarantined': status == 'quarantine',
        'status': status,
        'reasons': reasons,
        'quarantine_reasons': quarantine_reasons,
        'contradictions': contradictions,
        'cross_update_contradictions': exact_across,
        'cross_update_shared': shared_across,
        'poisoned': poisoned,
        'novel_mappings': novel,
        'probe_transitions': transitions,
        'critical_changes': changes,
        'ledger_rows_seen': len(ledger_rows),
        'val': {
            'old_before': old_before,
            'old_after': old_after,
            'new_before': new_before,
            'new_after': new_after,
            'old_n': len(val_old),
            'new_n': len(val_new),
        },
    }
    append_ledger(update, tags)
    return decision


def accept_or_rollback(W_before, b_before, W_after, b_after, **kwargs) -> dict:
    """Return the kept weights. Rejection and quarantine restore the pre-update pair."""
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
