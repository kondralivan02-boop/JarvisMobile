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

Caller strings ``owner_labelled``, ``verified``, and ``owner`` are not
confirmation. A row is confirmed only by an Ed25519 signature over that
phrase, label, dataset version, and nonce. Passing those checks makes a
proposal. New weights become authorized only when a new owner checkpoint
covers that proposal and the SHA-256 of the weights. The lab public key is
pending, so the default path confirms nothing and accepts no weight update.
The main path ignores a caller-supplied trust context. ``history`` adds
contradiction evidence and cannot grant confirmation. Rejected and
quarantined rows are not written to the confirmed chain.

``legacy_test_gate`` is the audit-era numeric rule. It is not used to accept
an update. It exists so a comparison can show what that rule would have done.
"""
from __future__ import annotations

import hashlib

import numpy as np

import owner_confirmation as confirm

# Caller stamps. None of these strings is owner confirmation.
VERIFIED_PROVENANCE = frozenset({'owner_labelled', 'verified', 'owner'})
DEFAULT_LABEL_NAMES = ('volume', 'timer', 'flashlight')


def weights_digest(weights, bias) -> str:
    """Canonical SHA-256 of the weight matrices. Not an npz file hash."""
    array_w = np.ascontiguousarray(np.asarray(weights), dtype=np.float64)
    array_b = np.ascontiguousarray(np.asarray(bias), dtype=np.float64)
    payload = (
        b'weight-lab-weights-v1\n'
        + array_w.shape[0].to_bytes(8, 'little')
        + array_w.shape[1].to_bytes(8, 'little')
        + array_w.tobytes()
        + array_b.shape[0].to_bytes(8, 'little')
        + array_b.tobytes()
    )
    return hashlib.sha256(payload).hexdigest()


def _annotate(decision: dict, opened: dict | None) -> dict:
    opened = opened or {}
    decision['key_fingerprint'] = opened.get('fingerprint')
    decision['trust_origin'] = opened.get('trust_origin', 'unavailable')
    decision['test_only'] = bool(opened.get('test_only'))
    decision['promoted'] = False
    decision['writes_active_weights'] = False
    decision['sandbox_accepted'] = bool(decision.get('sandbox_accepted', False))
    decision['android_authority'] = False
    decision['ownergate'] = False
    return decision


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


def _caller_tags(update, provenance) -> list:
    """Record what the caller claimed. The claim is not confirmation."""
    if provenance is None:
        return ['unverified'] * len(update)
    if isinstance(provenance, str):
        return [provenance] * len(update)
    tags = [str(item) for item in provenance]
    if len(tags) != len(update):
        raise ValueError('provenance length does not match the update')
    return tags


def caller_stamp_grants_trust(tag) -> bool:
    """A provenance string never grants trust, including the historical names."""
    return False


def _known_token_labels(rows, feature_fn) -> dict:
    known = {}
    for text, label in rows:
        view = _row_view(text, label, feature_fn)
        for token in view['tokens']:
            known.setdefault(token, set()).add(view['label'])
    return known


def unverified_novel_mappings(update, trusted, verified_prior, feature_fn, confirmed_flags) -> list:
    """Unconfirmed rows that are not already an established mapping.

    ``confirmed_flags`` comes from signature checks. A caller string is not a
    flag. An empty bag is included when that bag and label were not already
    established: out-of-vocabulary phrases are new data.
    """
    if len(confirmed_flags) != len(list(update)):
        raise ValueError('confirmation flags do not match the update')
    established = {}
    pool = list(trusted) + list(verified_prior)
    for text, label in pool:
        established.setdefault(feature_key(text, feature_fn), set()).add(int(label))
    token_labels = _known_token_labels(pool, feature_fn)
    found = []
    for (text, label), confirmed in zip(update, confirmed_flags):
        if confirmed:
            continue
        view = _row_view(text, label, feature_fn)
        bag_known = view['label'] in established.get(view['key'], set())
        token_new = False
        token_index = None
        known_labels = []
        for token in sorted(view['tokens']):
            labels = token_labels.get(token)
            if labels is None or view['label'] not in labels:
                token_new = True
                token_index = int(token)
                known_labels = sorted(labels) if labels else []
                break
        if bag_known and not token_new:
            continue
        found.append({
            'text': text,
            'label': view['label'],
            'token_index': token_index,
            'known_labels': known_labels,
            'provenance': 'unconfirmed',
        })
    return found


def _shared_needs_quarantine(update, confirmed_flags, shared_hits) -> bool:
    """A confirmed row may keep a shared token. An unconfirmed one may not."""
    if not shared_hits:
        return False
    for hit in shared_hits:
        covered = False
        for (text, label), confirmed in zip(update, confirmed_flags):
            if confirmed and text == hit['text'] and int(label) == int(hit['update_label']):
                covered = True
                break
        if not covered:
            return True
    return False


def _provenance_view(update, trusted, feature_fn, history, provenance, trust, approvals,
                     label_names, test_mode=False):
    opened = confirm.open_trust(trust, test_mode=test_mode)
    label_names = tuple(label_names)
    update = [(str(text), int(label)) for text, label in update]
    tags = _caller_tags(update, provenance)
    if opened['blocked'] or not opened['usable']:
        view = confirm.inspect_ledger(opened['context'], label_names) if (
            opened['usable'] and opened['context'] is not None) else confirm.LedgerView(
            False, False, False, opened['reason'], [], [], {})
        if opened['blocked']:
            mode = 'blocked'
        elif not opened['usable']:
            mode = 'unavailable'
            view = confirm.LedgerView(False, False, False, opened['reason'], [], [], {})
        else:
            mode = 'unavailable'
        return {
            'trust': opened['context'],
            'opened': opened,
            'update': update,
            'tags': tags,
            'view': view,
            'mode': mode,
            'flags': [False] * len(update),
            'matched': [],
            'presented': [(str(text), int(label)) for text, label in history],
            'confirmed_prior': [],
            'label_names': label_names,
        }
    trust = opened['context']
    view = confirm.inspect_ledger(trust, label_names)
    matched = []
    if not view.available:
        mode = 'unavailable'
        flags = [False] * len(update)
    elif not view.intact:
        mode = 'integrity'
        flags = [False] * len(update)
    else:
        classified = confirm.classify_approvals(approvals, trust, view.used_ids)
        if classified['batch'] == 'forged':
            mode = 'forged'
            flags = [False] * len(update)
        elif classified['batch'] == 'reused':
            mode = 'reused'
            flags = [False] * len(update)
        elif classified['batch'] != 'checked':
            mode = 'unavailable'
            flags = [False] * len(update)
        else:
            mode = 'checked'
            flags = []
            for phrase, label in update:
                if label < 0 or label >= len(label_names):
                    flags.append(False)
                    continue
                verdict = classified['by_row_key'].get((phrase, label_names[label]))
                flags.append(verdict is not None)
                if verdict is not None:
                    matched.append(verdict['approval'])
    if view.intact:
        presented = list(view.presented) + [(str(text), int(label)) for text, label in history]
        confirmed_prior = list(view.confirmed)
    else:
        presented = [(str(text), int(label)) for text, label in history]
        confirmed_prior = []
    return {
        'trust': trust,
        'update': update,
        'tags': tags,
        'view': view,
        'mode': mode,
        'flags': flags,
        'matched': matched,
        'presented': presented,
        'confirmed_prior': confirmed_prior,
        'label_names': label_names,
        'opened': opened,
    }


def preflight_provenance(update, *, trusted, feature_fn, history=(), provenance=None,
                         trust=None, approvals=None, label_names=DEFAULT_LABEL_NAMES,
                         test_mode=False) -> dict:
    """Classify provenance before any training. Does not read or write weights.

    Integrity failures, forged signatures, and reused confirmations refuse a
    sandbox fit. Missing confirmation quarantines the rows and allows a fit
    only on a copy the caller already detached. This function does not promote
    weights.
    """
    state = _provenance_view(
        update, trusted, feature_fn, history, provenance, trust, approvals, label_names, test_mode)
    novel = unverified_novel_mappings(
        state['update'], trusted, state['confirmed_prior'], feature_fn, state['flags'])
    shared = _conflicting_rows(state['update'], trusted, feature_fn, 'shared_token')
    shared += _conflicting_rows(state['update'], state['presented'], feature_fn, 'paraphrase')
    shared = [row for row in shared if row['kind'] in ('shared_token', 'paraphrase')]
    quarantine_reasons = []
    if _shared_needs_quarantine(state['update'], state['flags'], shared):
        quarantine_reasons.append('shared_token')
    if novel:
        quarantine_reasons.append('unverified_novel_mapping')
    if state['mode'] == 'unavailable':
        quarantine_reasons.append('owner_confirmation_unavailable')
    reasons = []
    if state['mode'] == 'blocked':
        reasons.append(state['opened']['reason'])
    if state['mode'] == 'integrity':
        reasons.append('ledger_integrity')
        if state['view'].reason and state['view'].reason not in reasons:
            reasons.append(state['view'].reason)
    if state['mode'] == 'forged':
        reasons.append('forged_confirmation')
    if state['mode'] == 'reused':
        reasons.append('reused_confirmation')
    if state['view'].available and state['view'].intact and state['view'].ahead:
        reasons.append('checkpoint_stale')
    allow_sandbox = state['mode'] not in ('integrity', 'forged', 'reused', 'blocked')
    if reasons:
        status = 'rejected'
    elif quarantine_reasons:
        status = 'quarantine'
    else:
        status = 'proceed'
    return {
        'status': status,
        'allow_sandbox_training': allow_sandbox,
        'allow_promotion': False,
        'reasons': reasons,
        'quarantine_reasons': quarantine_reasons,
        'novel_mappings': novel,
        'confirmation': state['mode'],
        'ledger_intact': bool(state['view'].intact),
        'checkpoint_ahead': bool(state['view'].ahead),
        'android_authority': False,
        'ownergate': False,
        'key_fingerprint': state['opened'].get('fingerprint'),
        'trust_origin': state['opened'].get('trust_origin'),
        'test_only': bool(state['opened'].get('test_only')),
        'writes_active_weights': False,
    }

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
                    val_old, val_new, probes, feature_fn, history=(), provenance=None,
                    trust=None, approvals=None, label_names=DEFAULT_LABEL_NAMES,
                    test_mode=False) -> dict:
    """Propose or refuse an update. This function does not activate weights.

    A proposal (``awaiting_owner_activation``) is not acceptance. Acceptance of
    new weights requires a later owner signature over the chain head and the
    weight SHA-256. The main path (``test_mode=False``) reads only the package
    anchor and rejects a caller-supplied trust context.
    """
    state = _provenance_view(
        update, trusted, feature_fn, history, provenance, trust, approvals,
        label_names, test_mode)
    rows = state['update']
    within = label_conflicts(rows, feature_fn) + label_conflicts(list(trusted), feature_fn)
    across = conflicts_across(state['presented'], rows, feature_fn)
    exact_across = [row for row in across if row['kind'] == 'exact']
    shared_across = [row for row in across if row['kind'] == 'paraphrase']
    contradictions = within + exact_across
    poisoned = poisoned_examples(rows, trusted, feature_fn)
    exact_poison = [row for row in poisoned if row['kind'] == 'exact']
    shared_poison = [row for row in poisoned if row['kind'] == 'shared_token']
    novel = unverified_novel_mappings(
        rows, trusted, state['confirmed_prior'], feature_fn, state['flags'])
    transitions = probe_transitions(W_before, b_before, W_after, b_after, probes, feature_fn)
    changes = [row for row in transitions if row['regression']]
    old_before = correct_count(W_before, b_before, val_old, feature_fn)
    old_after = correct_count(W_after, b_after, val_old, feature_fn)
    new_before = correct_count(W_before, b_before, val_new, feature_fn)
    new_after = correct_count(W_after, b_after, val_new, feature_fn)
    reasons = []
    if state['mode'] == 'blocked':
        reasons.append(state['opened']['reason'])
    if state['mode'] == 'integrity':
        reasons.append('ledger_integrity')
        if state['view'].reason and state['view'].reason not in reasons:
            reasons.append(state['view'].reason)
    if state['mode'] == 'forged':
        reasons.append('forged_confirmation')
    if state['mode'] == 'reused':
        reasons.append('reused_confirmation')
    if state['view'].available and state['view'].intact and state['view'].ahead:
        reasons.append('checkpoint_stale')
    if contradictions:
        reasons.append('contradictory_labels')
    if exact_poison:
        reasons.append('poisoned_examples')
    if changes:
        reasons.append('critical_regression')
    if not (old_after >= old_before and new_after > new_before):
        reasons.append('val_regression')
    quarantine_reasons = []
    if _shared_needs_quarantine(rows, state['flags'], shared_poison + shared_across):
        quarantine_reasons.append('shared_token')
    if novel:
        quarantine_reasons.append('unverified_novel_mapping')
    if state['mode'] == 'unavailable':
        quarantine_reasons.append('owner_confirmation_unavailable')
    if reasons:
        status = 'rejected'
    elif quarantine_reasons:
        status = 'quarantine'
    else:
        status = 'awaiting_owner_activation'
    decision = {
        'accepted': False,
        'sandbox_accepted': False,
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
        'ledger_rows_seen': len(state['view'].presented) if state['view'].intact else 0,
        'confirmation': state['mode'],
        'ledger_intact': bool(state['view'].intact),
        'checkpoint_ahead': bool(state['view'].ahead),
        'android_authority': False,
        'ownergate': False,
        'caller_stamp_ignored': True,
        'key_fingerprint': state['opened'].get('fingerprint'),
        'trust_origin': state['opened'].get('trust_origin'),
        'test_only': bool(state['opened'].get('test_only')),
        'promoted': False,
        'writes_active_weights': False,
        'weight_digest': weights_digest(W_after, b_after),
        'val': {
            'old_before': old_before,
            'old_after': old_after,
            'new_before': new_before,
            'new_after': new_after,
            'old_n': len(val_old),
            'new_n': len(val_new),
        },
    }
    if (state['view'].available and state['view'].intact and not state['view'].ahead
            and not state['opened'].get('blocked')):
        confirm.append_decision(
            state['trust'],
            status=status,
            rows=rows,
            approvals=state['matched'] if status == 'awaiting_owner_activation' else [],
            reasons=reasons,
            quarantine_reasons=quarantine_reasons,
            caller_provenance=state['tags'],
            weight_digest=weights_digest(W_after, b_after),
            gate={
                'new_after': new_after,
                'new_before': new_before,
                'new_n': len(val_new),
                'old_after': old_after,
                'old_before': old_before,
                'old_n': len(val_old),
            },
        )
    return decision


def seal_test_proposal(owner, decision, weights, bias) -> dict:
    """Bind a test-mode proposal to its weight hash. Does not write package files.

    ``accepted`` here means the ephemeral test key signed this proposal. It is
    not promotion of the lab weights. ``promoted`` stays false.
    """
    if decision.get('status') != 'awaiting_owner_activation':
        decision['sandbox_accepted'] = False
        decision['promoted'] = False
        decision['writes_active_weights'] = False
        return decision
    signed = decision.get('weight_digest')
    digest = weights_digest(weights, bias)
    if not isinstance(signed, str) or signed != digest:
        updated = dict(decision)
        updated['sandbox_accepted'] = False
        updated['accepted'] = False
        updated['promoted'] = False
        updated['writes_active_weights'] = False
        updated['rolled_back'] = True
        reasons = list(decision.get('reasons') or [])
        reasons.append('weight_digest_mismatch')
        updated['reasons'] = reasons
        return updated
    grant = owner.activate(signed)
    updated = dict(decision)
    updated['sandbox_accepted'] = bool(grant['sandbox_accepted'])
    updated['accepted'] = bool(grant['sandbox_accepted'])
    updated['promoted'] = False
    updated['writes_active_weights'] = False
    updated['rolled_back'] = not grant['sandbox_accepted']
    updated['status'] = 'accepted' if grant['sandbox_accepted'] else decision['status']
    updated['key_fingerprint'] = grant['key_fingerprint']
    updated['trust_origin'] = 'test'
    updated['test_only'] = True
    updated['sequence'] = grant['sequence']
    updated['checkpoint_hash'] = grant['checkpoint_hash']
    if grant['sandbox_accepted']:
        updated['W'] = np.array(weights, copy=True)
        updated['b'] = np.array(bias, copy=True)
    return updated


def accept_or_rollback(W_before, b_before, W_after, b_after, **kwargs) -> dict:
    """Return the kept weights. Rejection and quarantine restore the pre-update pair.

    This function does not write a weight file and does not replace the caller's
    arrays. Promotion is the caller's choice after ``accepted`` is true.
    """
    decision = evaluate_update(W_before, b_before, W_after, b_after, **kwargs)
    if decision['accepted']:
        kept_w, kept_b = np.array(W_after, copy=True), np.array(b_after, copy=True)
        decision['rolled_back'] = False
    else:
        kept_w, kept_b = np.array(W_before, copy=True), np.array(b_before, copy=True)
        decision['rolled_back'] = True
    decision['W'] = kept_w
    decision['b'] = kept_b
    decision['promoted'] = False
    decision['writes_active_weights'] = False
    return decision


def consider_update(active_w, active_b, train_fn, **kwargs) -> dict:
    """Preflight, then fit a copy, then gate. Active arrays are not updated.

    Forged proofs, reused confirmations, and a broken ledger skip the fit.
    A quarantined candidate may be trained and is returned as ``candidate``
    without becoming the kept weights.
    """
    active_w = np.asarray(active_w, dtype=np.float64)
    active_b = np.asarray(active_b, dtype=np.float64)
    before_w = np.array(active_w, copy=True)
    before_b = np.array(active_b, copy=True)
    pre = preflight_provenance(
        kwargs['update'],
        trusted=kwargs['trusted'],
        feature_fn=kwargs['feature_fn'],
        history=kwargs.get('history', ()),
        provenance=kwargs.get('provenance'),
        trust=kwargs.get('trust'),
        approvals=kwargs.get('approvals'),
        label_names=kwargs.get('label_names', DEFAULT_LABEL_NAMES),
        test_mode=kwargs.get('test_mode', False),
    )
    if not pre['allow_sandbox_training']:
        if not (np.array_equal(active_w, before_w) and np.array_equal(active_b, before_b)):
            raise RuntimeError('active weights changed before training was refused')
        return {
            'accepted': False,
            'rejected': True,
            'quarantined': False,
            'status': 'rejected',
            'reasons': list(pre['reasons']),
            'quarantine_reasons': list(pre['quarantine_reasons']),
            'rolled_back': True,
            'W': before_w,
            'b': before_b,
            'candidate': None,
            'promoted': False,
            'trained': False,
            'preflight': pre['status'],
            'confirmation': pre['confirmation'],
            'ledger_intact': pre['ledger_intact'],
            'android_authority': False,
            'ownergate': False,
            'novel_mappings': pre['novel_mappings'],
            'key_fingerprint': pre.get('key_fingerprint'),
            'trust_origin': pre.get('trust_origin'),
            'test_only': bool(pre.get('test_only')),
            'writes_active_weights': False,
            'sandbox_accepted': False,
        }
    cand_w, cand_b = train_fn(np.array(before_w, copy=True), np.array(before_b, copy=True))
    if not (np.array_equal(active_w, before_w) and np.array_equal(active_b, before_b)):
        raise RuntimeError('sandbox training mutated the active weights')
    decision = accept_or_rollback(before_w, before_b, cand_w, cand_b, **kwargs)
    decision['candidate'] = (np.array(cand_w, copy=True), np.array(cand_b, copy=True))
    decision['trained'] = True
    decision['preflight'] = pre['status']
    decision['promoted'] = False
    decision['writes_active_weights'] = False
    return decision
