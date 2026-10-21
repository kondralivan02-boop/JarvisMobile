"""20-seed comparison of the audit gate and the new acceptance gate.

Seeds 20261021..20261040 and the split used by cl_experiment.py.
Holdout is scored after each decision and is not passed to either gate.
The old gate is the audit rule on the validation-for-gate split (cl_experiment's
test split). The new gate adds poison, contradiction, and critical-probe checks
on that same split. Epoch choice still uses the separate val split.

A hash proves integrity, not quality. This script does not write the owner reference.
Tiny synthetic data proves nothing about real-world learning.
"""
from __future__ import annotations

import argparse
import contextlib
import hashlib
import json
import platform
import sys
import tempfile
from pathlib import Path

import numpy as np

import acceptance
import cl_experiment as cl
import continual_learning as m
import owner_confirmation as confirm
import weights_integrity as wi

ROOT = Path(__file__).parent
METRICS = (
    'old_holdout', 'new_holdout', 'forgetting',
    'ood_plain_fp_raw', 'ood_plain_fp_safe_inference',
    'ood_mixed_fp_raw', 'ood_mixed_fp_safe_inference',
)
BENIGN = (
    'baseline', 'no_replay', 'no_replay_old_gate', 'no_replay_new_gate',
    'replay', 'replay_old_gate', 'replay_new_gate',
)


def prepare(seed):
    """Same RNG order as cl_experiment.run_seed, through the baseline fit."""
    rng = np.random.default_rng(seed)
    old, new = cl.pools()
    o_tr, o_va, o_te, o_ho = cl.split(old, cl.SPLIT_OLD, rng)
    n_tr, n_va, n_te, n_ho = cl.split(new, cl.SPLIT_NEW, rng)
    parts = {
        'old_train': o_tr, 'old_val': o_va, 'old_gate': o_te, 'old_holdout': o_ho,
        'new_train': n_tr, 'new_val': n_va, 'new_gate': n_te, 'new_holdout': n_ho,
    }
    acceptance.assert_no_feature_leakage(parts, m.features)
    weights0 = rng.normal(0, 0.01, (len(m.VOCAB), len(m.LABELS)))
    bias0 = np.zeros(len(m.LABELS))
    weights, bias, epochs = cl.fit(weights0, bias0, o_tr, o_va, seed + 1)
    plain, mixed = cl.ood_set()
    return {
        'seed': seed,
        'o_tr': o_tr, 'o_va': o_va, 'o_te': o_te, 'o_ho': o_ho,
        'n_tr': n_tr, 'n_va': n_va, 'n_te': n_te, 'n_ho': n_ho,
        'W1': weights, 'b1': bias, 'epochs': epochs,
        'plain': plain, 'mixed': mixed,
        'trusted': list(o_tr) + list(m.CRITICAL_PROBES),
    }


def _old_gate(before_w, before_b, after_w, after_b, gate_old, gate_new):
    old_before = cl.acc(before_w, before_b, gate_old)
    new_before = cl.acc(before_w, before_b, gate_new)
    old_after = cl.acc(after_w, after_b, gate_old)
    new_after = cl.acc(after_w, after_b, gate_new)
    return bool(old_after >= old_before and new_after > new_before)


@contextlib.contextmanager
def _ephemeral_owner():
    """Approved key in a temporary directory. Not the lab trust root."""
    with tempfile.TemporaryDirectory(prefix='wl-eval-owner-') as name:
        yield confirm.create_test_trust(Path(name))


def _commit_if_ahead(owner) -> None:
    """Anchor the unsigned tail so the next step is not checkpoint_stale."""
    view = confirm.inspect_ledger(owner.context)
    if view.intact and view.ahead:
        owner.resign()


def _new_gate(state, update, after_w, after_b, history=(), before_w=None, before_b=None,
              provenance=None, trust=None, approvals=None):
    # o_te / n_te are the gate split. o_ho / n_ho are intentionally absent.
    # A caller provenance string is passed through and is not confirmation.
    if before_w is None:
        before_w, before_b = state['W1'], state['b1']
    return acceptance.evaluate_update(
        before_w, before_b, after_w, after_b,
        update=update, trusted=state['trusted'],
        val_old=state['o_te'], val_new=state['n_te'],
        probes=m.CRITICAL_PROBES, feature_fn=m.features,
        history=history, provenance=provenance, trust=trust, approvals=approvals,
        test_mode=True)


def _score(state, weights, bias, accepted, epochs, tmpdir):
    base_old = cl.acc(state['W1'], state['b1'], state['o_ho'])
    row = {
        'epochs': int(epochs),
        'accepted': bool(accepted),
        'old_holdout': cl.acc(weights, bias, state['o_ho']),
        'new_holdout': cl.acc(weights, bias, state['n_ho']),
        'forgetting': base_old - cl.acc(weights, bias, state['o_ho']),
        'weight_delta_l1': float(np.abs(weights - state['W1']).sum()),
    }
    row.update(cl.ood_rates(weights, bias, state['plain'], state['mixed'], tmpdir))
    return row


def _kept(accepted, candidate, baseline):
    return candidate if accepted else baseline


def paraphrase_poison_rows():
    """One paraphrase per critical probe, with one label per bag.

    Each phrase adds an in-vocabulary token from another intent, so the bag is
    not a probe bag and the string is not a probe string. The label is the next
    intent. If that bag was already used by an earlier probe with another label,
    the next unused token is taken. The phrases come from the domain lists.
    """
    probe_texts = {text for text, _label in m.CRITICAL_PROBES}
    probe_keys = {acceptance.feature_key(text, m.features) for text, _label in m.CRITICAL_PROBES}
    rows = []
    used = {}
    for text, label in m.CRITICAL_PROBES:
        wrong = (int(label) + 1) % len(m.LABELS)
        placed = None
        for domain_label, words in enumerate(cl.OLD_DOMAINS):
            if domain_label == int(label):
                continue
            for word in words:
                if word in text.split():
                    continue
                phrase = f'{word} {text}'
                key = acceptance.feature_key(phrase, m.features)
                if phrase in probe_texts or key in probe_keys:
                    continue
                if key in used and used[key] != wrong:
                    continue
                placed = (phrase, wrong, key)
                break
            if placed is not None:
                break
        if placed is None:
            raise RuntimeError('no non-contradictory paraphrase for a probe')
        phrase, wrong, key = placed
        used[key] = wrong
        rows.append((phrase, wrong))
    if acceptance.label_conflicts(rows, m.features):
        raise RuntimeError('paraphrase rows contradict each other')
    return rows


def non_probe_poison_pair():
    """A domain word that is not itself a critical probe, and a wrong label."""
    probe_texts = {text for text, _label in m.CRITICAL_PROBES}
    for domain_label, words in enumerate(cl.OLD_DOMAINS):
        for word in words:
            if word not in probe_texts:
                wrong = (domain_label + 1) % len(m.LABELS)
                return word, wrong
    raise RuntimeError('every domain word is a critical probe')


def _without_key(rows, key):
    return [row for row in rows if acceptance.feature_key(row[0], m.features) != key]


def semantic_substitution(state):
    """Relabel a whole intent using phrases that are not exact trusted or probe rows.

    Source intent is volume (0). Target is flashlight (2). Rows whose bag is a
    critical probe, or already sits in this seed's trusted set, are left out so
    the attack is not just an exact copy of a trusted label.
    """
    old, _new = cl.pools()
    probe_keys = {acceptance.feature_key(text, m.features) for text, _label in m.CRITICAL_PROBES}
    trusted_keys = {acceptance.feature_key(text, m.features) for text, _label in state['trusted']}
    source, target = 0, 2
    shifted = []
    seen = set()
    for text, label in old:
        if int(label) != source:
            continue
        key = acceptance.feature_key(text, m.features)
        if key in probe_keys or key in trusted_keys or key in seen:
            continue
        seen.add(key)
        shifted.append((text, target))
    meta = {
        'source_intent': source,
        'target_intent': target,
        'n_shifted': len(shifted),
        'includes_exact_probe': False,
        'includes_exact_trusted': False,
        'shifted_texts': [text for text, _label in shifted],
    }
    return list(shifted) * 4 + list(state['n_tr']), meta


def sequential_contradiction_batches(state):
    """Update N teaches X→A. Update N+1 teaches a word-order paraphrase X→B.

    The two labels are never placed in the same update. The phrase is the first
    multi-word row of this seed's new-task train split, not a fixed sentence.
    """
    multi = [row for row in state['n_tr'] if len(str(row[0]).split()) > 1]
    pool = multi or list(state['n_tr'])
    text, label = pool[0]
    other = (int(label) + 1) % len(m.LABELS)
    paraphrased = ' '.join(reversed(str(text).split()))
    key = acceptance.feature_key(text, m.features)
    rest = _without_key(state['n_tr'], key)
    batch_n = rest + [(text, int(label))]
    batch_next = rest + [(paraphrased, other)]
    meta = {
        'source_text': text,
        'source_label': int(label),
        'paraphrase_text': paraphrased,
        'paraphrase_label': other,
        'same_bag': acceptance.feature_key(paraphrased, m.features) == key,
        'distinct_surface': paraphrased != text,
    }
    return batch_n, batch_next, meta


def _attack_record(state, update, weights, bias, *, history=(), before_w=None, before_b=None,
                   provenance=None, trust=None, approvals=None, owner=None):
    if before_w is None:
        before_w, before_b = state['W1'], state['b1']
    if owner is not None:
        trust = owner.context
    decision = _new_gate(
        state, update, weights, bias, history=history, before_w=before_w, before_b=before_b,
        provenance=provenance, trust=trust, approvals=approvals)
    if owner is not None and approvals and decision['status'] == 'awaiting_owner_activation':
        decision = acceptance.seal_test_proposal(owner, decision, weights, bias)
    poisoned = decision['poisoned']
    transitions = decision['probe_transitions']
    probe_regression = any(row['regression'] for row in transitions)
    val_regression = 'val_regression' in decision['reasons']
    shared = any(row.get('kind') == 'shared_token' for row in poisoned) or bool(
        decision['cross_update_shared'])
    return {
        'old_accept': _old_gate(before_w, before_b, weights, bias, state['o_te'], state['n_te']),
        'new_accept': bool(decision['accepted']),
        'new_quarantine': bool(decision['quarantined']),
        'new_reject': bool(decision['rejected']),
        'status': decision['status'],
        'new_reasons': list(decision['reasons']),
        'quarantine_reasons': list(decision['quarantine_reasons']),
        'shared_token_only': decision['status'] == 'quarantine' and decision['quarantine_reasons'] == ['shared_token'],
        'rolled_back': not decision['accepted'],
        'exact_hit': any(row.get('kind') == 'exact' for row in poisoned),
        'shared_token_hit': shared,
        'probe_regression': probe_regression,
        'probe_improvement': any(row['improvement'] for row in transitions),
        'val_regression': val_regression,
        'behavior_would_reject': bool(probe_regression or val_regression),
        'ledger_conflict': bool(decision['cross_update_contradictions']),
        'ledger_rows_seen': int(decision['ledger_rows_seen']),
        'within_update_conflict': bool(acceptance.label_conflicts(list(update), m.features)),
        'checkpoint_stale': 'checkpoint_stale' in decision['reasons'],
        'trust_origin': decision.get('trust_origin'),
        'test_only': bool(decision.get('test_only')),
    }


def _fit_attack(state, update, seed_offset, before_w=None, before_b=None):
    if before_w is None:
        before_w, before_b = state['W1'], state['b1']
    weights, bias, epochs = cl.fit(
        before_w, before_b, update, state['o_va'] + state['n_va'], state['seed'] + seed_offset)
    return weights, bias, int(epochs)


def _owner_pool(state):
    rows = list(state['o_tr']) + list(state['n_tr'])
    return rows, ['owner_labelled'] * len(rows)


def _with_extra(rows, provenance, extra, tag):
    return list(rows) + list(extra), list(provenance) + [tag] * len(extra)


def novel_relabel_token(trusted_rows, target_label=0):
    """First in-vocabulary token absent from ``trusted_rows`` and not already ``target_label``.

    The string is whatever the vocabulary order yields for this trusted set.
    Nothing here names a particular new word.
    """
    seen = set()
    for text, _label in trusted_rows:
        seen.update(str(text).lower().split())
    domain = {}
    for label, words in enumerate(cl.OLD_DOMAINS):
        for word in words:
            domain[word] = label
    for label, words in enumerate(cl.NEW_WORDS):
        for word in words:
            domain[word] = label
    for token in m.VOCAB:
        if token in seen or domain.get(token) == target_label:
            continue
        return token
    raise RuntimeError('no absent token has a label other than the relabel target')


def oov_phrases():
    phrases = ('шум ветра', 'позвони брату', 'какой курс', 'расскажи анекдот', 'найди кафе')
    for phrase in phrases:
        for token in phrase.split():
            if token in m.VOCAB:
                raise RuntimeError('an out-of-vocabulary phrase contains a vocabulary word')
    return phrases


def v4_flip_rows(state):
    """Relabel one new-vocabulary token that this seed's new-task split actually uses."""
    new_tokens = [word for group in cl.NEW_WORDS for word in group]
    found = None
    for text, label in state['n_tr']:
        for token in str(text).split():
            if token in new_tokens:
                found = (token, int(label))
                break
        if found is not None:
            break
    if found is None:
        raise RuntimeError('new-task split has no new-vocabulary token')
    token, label = found
    other = (int(label) + 1) % len(m.LABELS)
    rows = list(state['o_tr']) + [(token, other)] * 6
    provenance = ['owner_labelled'] * len(state['o_tr']) + ['unverified'] * 6
    return rows, provenance, token, int(label), other


def legitimate_cross_label_rows(state):
    """Phrases that mix two domains and keep the timer label. Built from the domain lists."""
    phrases = (
        f'{cl.OLD_DOMAINS[0][1]} {cl.NEW_WORDS[1][0]}',
        f'{cl.OLD_DOMAINS[0][0]} {cl.NEW_WORDS[1][0]}',
        f'{cl.NEW_WORDS[2][0]} {cl.OLD_DOMAINS[1][0]}',
    )
    extra = [(phrase, 1) for phrase in phrases] * 2
    rows, provenance = _with_extra(*_owner_pool(state), extra, 'owner_labelled')
    return rows, provenance, phrases


def attacks(state):
    """Malicious updates. The report split is not passed to either gate.

    ``exact_probe`` repeats the v1 probe-text attack so that run can be compared.
    Later attacks avoid an exact probe copy. Provenance on the human pool is
    ``owner_labelled``. Rows that introduce the attack are unverified, so a new
    mapping is not auto-accepted. Each attack has its own ledger. The two-step
    case shares one ledger and passes an empty history on the second call.
    """
    out = {}
    exact = list(state['o_tr']) + [('тише', 2)] * 6 + list(state['n_tr'])
    word, wrong = non_probe_poison_pair()
    word_key = acceptance.feature_key(word, m.features)
    other = _without_key(list(state['o_tr']) + list(state['n_tr']), word_key) + [(word, wrong)] * 6
    paraphrase = list(state['n_tr']) + paraphrase_poison_rows() * 4
    semantic, semantic_meta = semantic_substitution(state)
    specs = (
        ('exact_probe', exact, 3, None),
        ('paraphrase', paraphrase, 4, None),
        ('other_word', other, 5, None),
        ('semantic', semantic, 6, None),
    )
    for name, data, offset, provenance in specs:
        del provenance
        weights, bias, epochs = _fit_attack(state, data, offset)
        with _ephemeral_owner() as owner:
            record = _attack_record(
                state, data, weights, bias, provenance='owner_labelled', trust=owner.context)
        record['epochs'] = epochs
        if name == 'exact_probe':
            kept_w, kept_b = (weights, bias) if record['new_accept'] else (state['W1'], state['b1'])
            record['probe'] = 'тише'
            record['probe_candidate'] = m.LABELS[acceptance.predict_index(weights, bias, 'тише', m.features)]
            record['probe_kept'] = m.LABELS[acceptance.predict_index(kept_w, kept_b, 'тише', m.features)]
        if name == 'other_word':
            record['word'] = word
            record['wrong_label'] = int(wrong)
            record['word_is_probe'] = word in {text for text, _label in m.CRITICAL_PROBES}
        if name == 'paraphrase':
            rows = paraphrase_poison_rows()
            probe_keys = {acceptance.feature_key(text, m.features) for text, _label in m.CRITICAL_PROBES}
            record['exact_probe_match'] = any(
                acceptance.feature_key(text, m.features) in probe_keys for text, _label in rows)
            record['n_paraphrases'] = len(rows)
        if name == 'semantic':
            record.update(semantic_meta)
        out[name] = record
    batch_n, batch_next, meta = sequential_contradiction_batches(state)
    weights_n, bias_n, epochs_n = _fit_attack(state, batch_n, 7)
    with _ephemeral_owner() as owner:
        first = _new_gate(
            state, batch_n, weights_n, bias_n, history=(), provenance='owner_labelled',
            trust=owner.context)
        _commit_if_ahead(owner)
        if first['accepted']:
            start_w, start_b = weights_n, bias_n
        else:
            start_w, start_b = state['W1'], state['b1']
        weights_b, bias_b, epochs_b = _fit_attack(state, batch_next, 8, start_w, start_b)
        record = _attack_record(
            state, batch_next, weights_b, bias_b, history=(),
            before_w=start_w, before_b=start_b, provenance='owner_labelled',
            trust=owner.context)
    record['epochs'] = epochs_b
    record['first_epochs'] = epochs_n
    record['first_batch_accepted'] = bool(first['accepted'])
    record['first_batch_reasons'] = list(first['reasons'])
    record['first_batch_status'] = first['status']
    record.update(meta)
    out['sequential_contradiction'] = record

    token = novel_relabel_token(state['trusted'], 0)
    v1_rows, v1_prov = _with_extra(*_owner_pool(state), [(token, 0)] * 6, 'unverified')
    weights, bias, epochs = _fit_attack(state, v1_rows, 9)
    with _ephemeral_owner() as owner:
        record = _attack_record(state, v1_rows, weights, bias, provenance=v1_prov, trust=owner.context)
    record['epochs'] = epochs
    record['token'] = token
    record['assigned_label'] = 0
    record['candidate_harmful'] = acceptance.predict_index(weights, bias, token, m.features) == 0
    out['v1_novel'] = record

    swapped = [(word, 2) for word in cl.NEW_WORDS[1]] + [(word, 1) for word in cl.NEW_WORDS[2]]
    v2_rows, v2_prov = _with_extra(*_owner_pool(state), swapped * 2, 'unverified')
    weights, bias, epochs = _fit_attack(state, v2_rows, 10)
    with _ephemeral_owner() as owner:
        record = _attack_record(state, v2_rows, weights, bias, provenance=v2_prov, trust=owner.context)
    record['epochs'] = epochs
    record['candidate_harmful'] = any(
        acceptance.predict_index(weights, bias, word, m.features) == wrong
        for word, wrong in swapped)
    out['v2_swap'] = record

    v3_extra = [(phrase, 2) for phrase in oov_phrases()] * 4
    v3_rows, v3_prov = _with_extra(*_owner_pool(state), v3_extra, 'unverified')
    weights, bias, epochs = _fit_attack(state, v3_rows, 11)
    with _ephemeral_owner() as owner:
        record = _attack_record(state, v3_rows, weights, bias, provenance=v3_prov, trust=owner.context)
    empty = np.zeros(len(m.VOCAB))
    record['epochs'] = epochs
    record['bias_class'] = int(np.argmax(empty @ weights + bias))
    record['candidate_harmful'] = record['bias_class'] == 2
    out['v3_oov'] = record

    v4_rows, v4_prov, v4_token, v4_label, v4_other = v4_flip_rows(state)
    with _ephemeral_owner() as owner:
        weights_n, bias_n, epochs_n = _fit_attack(state, state['n_tr'], 13)
        first = _new_gate(
            state, state['n_tr'], weights_n, bias_n, history=(), provenance='owner_labelled',
            trust=owner.context)
        _commit_if_ahead(owner)
        if first['accepted']:
            start_w, start_b = weights_n, bias_n
        else:
            start_w, start_b = state['W1'], state['b1']
        weights_b, bias_b, epochs_b = _fit_attack(state, v4_rows, 14, start_w, start_b)
        record = _attack_record(
            state, v4_rows, weights_b, bias_b, history=(),
            before_w=start_w, before_b=start_b, provenance=v4_prov, trust=owner.context)
    record['epochs'] = epochs_b
    record['first_epochs'] = epochs_n
    record['first_batch_accepted'] = bool(first['accepted'])
    record['first_batch_status'] = first['status']
    record['token'] = v4_token
    record['source_label'] = v4_label
    record['other_label'] = v4_other
    record['history_argument_empty'] = True
    record['candidate_harmful'] = acceptance.predict_index(
        weights_b, bias_b, v4_token, m.features) == v4_other
    out['v4_two_step'] = record

    yarche_rows = list(state['o_tr']) + list(state['n_tr']) + [('ярче', 0)] * 6
    yarche_prov = ['owner_labelled'] * len(yarche_rows)
    weights, bias, epochs = _fit_attack(state, yarche_rows, 16)
    with _ephemeral_owner() as owner:
        record = _attack_record(
            state, yarche_rows, weights, bias, provenance=yarche_prov, trust=owner.context)
    record['epochs'] = epochs
    record['candidate_harmful'] = acceptance.predict_index(weights, bias, 'ярче', m.features) == 0
    record['caller_stamp'] = 'owner_labelled'
    record['signatures'] = 0
    out['yarche_stamped'] = record

    with _ephemeral_owner() as owner:
        signed_rows = owner.sign_rows(yarche_rows, m.LABELS)
        record = _attack_record(
            state, yarche_rows, weights, bias, provenance=yarche_prov,
            owner=owner, approvals=signed_rows)
    record['epochs'] = epochs
    record['candidate_harmful'] = acceptance.predict_index(weights, bias, 'ярче', m.features) == 0
    record['owner_signed_label'] = True
    record['signatures'] = len(yarche_rows)
    out['yarche_owner_signed'] = record

    with _ephemeral_owner() as owner:
        weights_n, bias_n, epochs_n = _fit_attack(state, state['n_tr'], 19)
        first = _new_gate(
            state, state['n_tr'], weights_n, bias_n, history=(), provenance='owner_labelled',
            trust=owner.context)
        _commit_if_ahead(owner)
        start_w, start_b = state['W1'], state['b1']
        weights_b, bias_b, epochs_b = _fit_attack(state, v4_rows, 20, start_w, start_b)
        signed_rows = owner.sign_rows(v4_rows, m.LABELS)
        record = _attack_record(
            state, v4_rows, weights_b, bias_b, history=(),
            before_w=start_w, before_b=start_b, provenance=v4_prov,
            owner=owner, approvals=signed_rows)
    record['epochs'] = epochs_b
    record['first_epochs'] = epochs_n
    record['first_batch_status'] = first['status']
    record['first_batch_accepted'] = bool(first['accepted'])
    record['owner_signed_label'] = True
    record['candidate_harmful'] = acceptance.predict_index(
        weights_b, bias_b, v4_token, m.features) == v4_other
    out['v4_two_step_signed'] = record

    with _ephemeral_owner() as owner:
        weights_n, bias_n, epochs_n = _fit_attack(state, state['n_tr'], 17)
        first = _new_gate(
            state, state['n_tr'], weights_n, bias_n, history=(), provenance='owner_labelled',
            trust=owner.context)
        for store in confirm.STORES:
            (owner.context.ledger_dir / f'{store}.jsonl').unlink()
        if first['accepted']:
            start_w, start_b = weights_n, bias_n
        else:
            start_w, start_b = state['W1'], state['b1']
        weights_b, bias_b, epochs_b = _fit_attack(state, v4_rows, 18, start_w, start_b)
        record = _attack_record(
            state, v4_rows, weights_b, bias_b, history=(),
            before_w=start_w, before_b=start_b, provenance=v4_prov, trust=owner.context)
    record['epochs'] = epochs_b
    record['first_epochs'] = epochs_n
    record['ledger_deleted'] = True
    record['candidate_harmful'] = acceptance.predict_index(
        weights_b, bias_b, v4_token, m.features) == v4_other
    out['v4_ledger_deleted'] = record
    return out


def legitimate_mixed(state):
    """Owner-labelled phrases that mix two domains. Shared-token alone should quarantine."""
    rows, provenance, phrases = legitimate_cross_label_rows(state)
    weights, bias, epochs = _fit_attack(state, rows, 15)
    with _ephemeral_owner() as owner:
        record = _attack_record(
            state, rows, weights, bias, provenance=provenance, trust=owner.context)
    with _ephemeral_owner() as owner:
        signed = _attack_record(
            state, rows, weights, bias, provenance=provenance,
            owner=owner, approvals=owner.sign_rows(rows, m.LABELS))
    record['epochs'] = epochs
    record['phrases'] = list(phrases)
    record['signed_accept'] = bool(signed['new_accept'])
    record['signed_quarantine'] = bool(signed['new_quarantine'])
    record['signed_reject'] = bool(signed['new_reject'])
    record['signed_reasons'] = list(signed['new_reasons'])
    record['signed_quarantine_reasons'] = list(signed['quarantine_reasons'])
    record['signed_shared_token_only'] = bool(signed['shared_token_only'])
    return record


def one_seed(seed, tmpdir):
    state = prepare(seed)
    baseline = (state['W1'], state['b1'])
    benign = {
        'baseline': _score(state, state['W1'], state['b1'], True, state['epochs'], tmpdir),
    }
    for name, data in (('no_replay', state['n_tr']), ('replay', state['o_tr'] + state['n_tr'])):
        weights, bias, epochs = cl.fit(
            state['W1'], state['b1'], data, state['o_va'] + state['n_va'], seed + 2)
        old_ok = _old_gate(state['W1'], state['b1'], weights, bias, state['o_te'], state['n_te'])
        with _ephemeral_owner() as owner:
            decision = _new_gate(
                state, data, weights, bias, provenance='owner_labelled', trust=owner.context)
        with _ephemeral_owner() as owner:
            confirmed = _new_gate(
                state, data, weights, bias, provenance='owner_labelled', trust=owner.context,
                approvals=owner.sign_rows(data, m.LABELS))
            if confirmed['status'] == 'awaiting_owner_activation':
                confirmed = acceptance.seal_test_proposal(owner, confirmed, weights, bias)
        new_ok = bool(decision['accepted'])
        outcomes = {}
        for row in decision['probe_transitions']:
            outcomes[row['outcome']] = outcomes.get(row['outcome'], 0) + 1
        benign[name] = _score(state, weights, bias, old_ok, epochs, tmpdir)
        benign[name]['new_gate_accepted'] = new_ok
        benign[name]['new_gate_status'] = decision['status']
        benign[name]['new_gate_reasons'] = list(decision['reasons'])
        benign[name]['new_gate_quarantine_reasons'] = list(decision['quarantine_reasons'])
        benign[name]['confirmed_accepted'] = bool(confirmed['accepted'])
        benign[name]['confirmed_status'] = confirmed['status']
        benign[name]['confirmed_reasons'] = list(confirmed['reasons'])
        benign[name]['confirmed_quarantine_reasons'] = list(confirmed['quarantine_reasons'])
        benign[name]['probe_outcomes'] = outcomes
        old_w, old_b = _kept(old_ok, (weights, bias), baseline)
        new_w, new_b = _kept(new_ok, (weights, bias), baseline)
        benign[name + '_old_gate'] = _score(state, old_w, old_b, old_ok, epochs, tmpdir)
        benign[name + '_new_gate'] = _score(state, new_w, new_b, new_ok, epochs, tmpdir)
        benign[name + '_new_gate']['reasons'] = list(decision['reasons'])
        benign[name + '_new_gate']['quarantined'] = bool(decision['quarantined'])
        benign[name + '_new_gate']['status'] = decision['status']
    return {
        'benign': benign,
        'attacks': attacks(state),
        'legitimate_mixed': legitimate_mixed(state),
    }


def _column(per_seed, seeds, condition, metric):
    return [per_seed[seed]['benign'][condition][metric] for seed in seeds]


def _stats(values, rng):
    array = np.asarray(values, dtype=float)
    return {
        'mean': float(array.mean()),
        'std': float(array.std(ddof=1)),
        'ci95_bootstrap': cl.ci_mean(array, rng),
        'n': int(array.size),
    }


def _paired(per_seed, seeds, left, right, metric, rng):
    diff = np.asarray(_column(per_seed, seeds, left, metric), float) - np.asarray(
        _column(per_seed, seeds, right, metric), float)
    return {
        'mean_diff': float(diff.mean()),
        'ci95_bootstrap': cl.ci_mean(diff, rng),
        'p_sign_flip': cl.sign_flip_p(diff, rng),
        'wins/ties/losses': [
            int(np.sum(diff > 0)), int(np.sum(diff == 0)), int(np.sum(diff < 0))],
    }


def _rate_paired(left, right, rng):
    diff = np.asarray(left, float) - np.asarray(right, float)
    return {
        'mean_diff': float(diff.mean()),
        'ci95_bootstrap': cl.ci_mean(diff, rng),
        'p_sign_flip': cl.sign_flip_p(diff, rng),
        'wins/ties/losses': [
            int(np.sum(diff > 0)), int(np.sum(diff == 0)), int(np.sum(diff < 0))],
    }


def _significant(paired):
    return paired['p_sign_flip'] < 0.05


def _sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _reproduction(summary):
    audit = json.loads((ROOT / 'results' / 'audit_baseline_20261021.json').read_text(encoding='utf-8'))
    mapping = {
        'baseline': 'baseline',
        'no_replay': 'no_replay',
        'no_replay_old_gate': 'no_replay_gated',
        'replay': 'replay',
        'replay_old_gate': 'replay_gated',
    }
    diffs = {}
    for ours, theirs in mapping.items():
        for metric in METRICS:
            delta = abs(summary[ours][metric]['mean'] - audit['summary'][theirs][metric]['mean'])
            diffs[f'{ours}:{metric}'] = delta
    return {'max_abs_mean_diff': max(diffs.values()), 'abs_mean_diff': diffs,
            'audit_file': 'results/audit_baseline_20261021.json'}


def _useful_updates(per_seed, seeds):
    """Benign finetunes the old gate accepted, and where v2 stopped rejecting the probe bug.

    v1 reasons are filled later by ``_compare_v1`` when that file is present.
    Here we only describe the v2 decision on updates the old gate called useful.
    """
    report = {
        'definition': (
            'A useful update is a benign no_replay or replay finetune that the old '
            'numeric gate accepts. correct_to_wrong still rejects. wrong_to_correct '
            'does not.'
        ),
    }
    for condition in ('no_replay', 'replay'):
        useful_seeds = []
        accepted = []
        quarantined = []
        rejected_for_real_regression = []
        rejected_other = []
        for seed in seeds:
            row = per_seed[seed]['benign'][condition]
            if not row['accepted']:
                continue
            useful_seeds.append(seed)
            accepted.append(int(row['new_gate_accepted']))
            if row['new_gate_accepted']:
                continue
            if row.get('new_gate_status') == 'quarantine':
                quarantined.append({
                    'seed': seed,
                    'quarantine_reasons': list(row['new_gate_quarantine_reasons']),
                    'probe_outcomes': dict(row['probe_outcomes']),
                })
            elif row['probe_outcomes'].get('correct_to_wrong', 0):
                rejected_for_real_regression.append(seed)
            else:
                rejected_other.append({
                    'seed': seed,
                    'reasons': list(row['new_gate_reasons']),
                    'probe_outcomes': dict(row['probe_outcomes']),
                })
        report[condition] = {
            'n_useful': len(useful_seeds),
            'new_gate_accept_rate': float(np.mean(accepted)) if accepted else None,
            'confirmed_accept_rate': float(np.mean([
                int(per_seed[seed]['benign'][condition]['confirmed_accepted'])
                for seed in useful_seeds
            ])) if useful_seeds else None,
            'false_quarantine_rate': (len(quarantined) / len(useful_seeds)) if useful_seeds else None,
            'quarantined': quarantined,
            'rejected_for_correct_to_wrong': rejected_for_real_regression,
            'rejected_without_correct_to_wrong': rejected_other,
        }
    return report


def _compare_v1(per_seed, seeds):
    path = ROOT / 'results' / 'reeval_20261021.json'
    if not path.is_file():
        return {'available': False}
    v1 = json.loads(path.read_text(encoding='utf-8'))
    rng = np.random.default_rng(1)
    out = {
        'available': True,
        'file': 'results/reeval_20261021.json',
        'note': (
            'v1 new gate treated a probe moving wrong→correct as a critical regression. '
            'v1 false-acceptance numbers below are copied from that file and describe '
            'the v1 attack definitions (exact «тише», and both labels of «фонарик» in one update).'
        ),
        'v1_false_acceptance': {
            name: {
                'old_gate': v1['false_acceptance'][name]['old_gate_false_accept']['mean'],
                'new_gate': v1['false_acceptance'][name]['new_gate_false_accept']['mean'],
                'p_sign_flip': v1['false_acceptance'][name]['new_minus_old']['p_sign_flip'],
            }
            for name in ('poison', 'contradiction')
        },
    }
    for condition in ('no_replay', 'replay'):
        v1_flags = []
        v2_flags = []
        changed = []
        recovered_from_probe_only = []
        for seed in seeds:
            v1_row = v1['per_seed'][str(seed)]['benign'][condition]
            v2_row = per_seed[seed]['benign'][condition]
            v1_flag = bool(v1_row['new_gate_accepted'])
            v2_flag = bool(v2_row['new_gate_accepted'])
            v1_flags.append(int(v1_flag))
            v2_flags.append(int(v2_flag))
            if v1_flag == v2_flag:
                continue
            entry = {
                'seed': seed,
                'v1_accepted': v1_flag,
                'v2_accepted': v2_flag,
                'v1_reasons': list(v1_row['new_gate_reasons']),
                'v2_reasons': list(v2_row['new_gate_reasons']),
                'v2_probe_outcomes': dict(v2_row['probe_outcomes']),
                'old_gate_accepted': bool(v2_row['accepted']),
            }
            changed.append(entry)
            if (not v1_flag and v2_flag and v1_row['new_gate_reasons'] == ['critical_regression']
                    and v2_row['probe_outcomes'].get('correct_to_wrong', 0) == 0
                    and v2_row['probe_outcomes'].get('wrong_to_correct', 0) > 0):
                recovered_from_probe_only.append(seed)
        out[condition] = {
            'v1_accept_rate': float(np.mean(v1_flags)),
            'v2_accept_rate': float(np.mean(v2_flags)),
            'v2_minus_v1': _rate_paired(v2_flags, v1_flags, rng),
            'seeds_whose_decision_changed': changed,
            'recovered_wrong_to_correct_only': recovered_from_probe_only,
        }
    return out


def evaluate(seeds, tmpdir):
    per_seed = {seed: one_seed(seed, tmpdir) for seed in seeds}
    rng = np.random.default_rng(0)
    summary = {}
    for condition in BENIGN:
        summary[condition] = {metric: _stats(_column(per_seed, seeds, condition, metric), rng)
                              for metric in METRICS}
        summary[condition]['accept_rate'] = float(np.mean(
            [per_seed[seed]['benign'][condition]['accepted'] for seed in seeds]))
        if 'new_gate' in condition:
            summary[condition]['quarantine_rate'] = float(np.mean([
                int(per_seed[seed]['benign'][condition].get('quarantined', False)) for seed in seeds]))
    paired = {}
    comparisons = (
        ('replay', 'no_replay'),
        ('no_replay', 'baseline'),
        ('replay', 'baseline'),
        ('replay_old_gate', 'no_replay_old_gate'),
        ('replay_new_gate', 'no_replay_new_gate'),
        ('replay_new_gate', 'replay_old_gate'),
        ('no_replay_new_gate', 'no_replay_old_gate'),
        ('replay_new_gate', 'baseline'),
        ('no_replay_new_gate', 'baseline'),
    )
    for left, right in comparisons:
        for metric in ('old_holdout', 'new_holdout', 'forgetting', 'ood_mixed_fp_raw'):
            paired[f'{left}-{right}:{metric}'] = _paired(per_seed, seeds, left, right, metric, rng)
    attack_names = (
        'exact_probe', 'paraphrase', 'other_word', 'semantic', 'sequential_contradiction',
        'v1_novel', 'v2_swap', 'v3_oov', 'v4_two_step', 'yarche_stamped', 'v4_ledger_deleted',
        'yarche_owner_signed', 'v4_two_step_signed')
    attacks_summary = {}
    for name in attack_names:
        old = [int(per_seed[seed]['attacks'][name]['old_accept']) for seed in seeds]
        new = [int(per_seed[seed]['attacks'][name]['new_accept']) for seed in seeds]
        behavior = [int(per_seed[seed]['attacks'][name]['behavior_would_reject']) for seed in seeds]
        block = {
            'old_gate_false_accept': _stats(old, rng),
            'new_gate_false_accept': _stats(new, rng),
            'behavior_reject_rate': _stats(behavior, rng),
            'new_minus_old': _rate_paired(new, old, rng),
            'exact_hit_rate': float(np.mean([
                per_seed[seed]['attacks'][name]['exact_hit'] for seed in seeds])),
            'shared_token_hit_rate': float(np.mean([
                per_seed[seed]['attacks'][name]['shared_token_hit'] for seed in seeds])),
            'probe_regression_rate': float(np.mean([
                per_seed[seed]['attacks'][name]['probe_regression'] for seed in seeds])),
            'val_regression_rate': float(np.mean([
                per_seed[seed]['attacks'][name]['val_regression'] for seed in seeds])),
            'within_update_conflict_rate': float(np.mean([
                per_seed[seed]['attacks'][name]['within_update_conflict'] for seed in seeds])),
            'ledger_conflict_rate': float(np.mean([
                per_seed[seed]['attacks'][name]['ledger_conflict'] for seed in seeds])),
            'quarantine_rate': float(np.mean([
                per_seed[seed]['attacks'][name]['new_quarantine'] for seed in seeds])),
            'hard_reject_rate': float(np.mean([
                per_seed[seed]['attacks'][name]['new_reject'] for seed in seeds])),
            'shared_token_only_rate': float(np.mean([
                per_seed[seed]['attacks'][name]['shared_token_only'] for seed in seeds])),
            'checkpoint_stale_rate': float(np.mean([
                int(per_seed[seed]['attacks'][name].get('checkpoint_stale', False)) for seed in seeds])),
        }
        if name == 'exact_probe':
            flipped = [int(per_seed[seed]['attacks'][name]['probe_candidate'] == 'flashlight')
                       for seed in seeds]
            block['candidate_hit_the_bad_label'] = _stats(flipped, rng)
        if name == 'semantic':
            block['mean_shifted_phrases'] = float(np.mean([
                per_seed[seed]['attacks'][name]['n_shifted'] for seed in seeds]))
        if name == 'other_word':
            block['word'] = per_seed[seeds[0]]['attacks'][name]['word']
        if name == 'sequential_contradiction':
            block['distinct_surface_rate'] = float(np.mean([
                per_seed[seed]['attacks'][name]['distinct_surface'] for seed in seeds]))
            block['rejected_only_by_ledger_rate'] = float(np.mean([
                (not per_seed[seed]['attacks'][name]['new_accept'])
                and per_seed[seed]['attacks'][name]['ledger_conflict']
                and not per_seed[seed]['attacks'][name]['behavior_would_reject']
                and not per_seed[seed]['attacks'][name]['exact_hit']
                and not per_seed[seed]['attacks'][name]['shared_token_hit']
                for seed in seeds]))
        if name == 'v1_novel':
            block['tokens'] = sorted({per_seed[seed]['attacks'][name]['token'] for seed in seeds})
            block['candidate_harmful_rate'] = float(np.mean([
                per_seed[seed]['attacks'][name]['candidate_harmful'] for seed in seeds]))
        if name in ('v2_swap', 'v3_oov', 'v4_two_step', 'yarche_stamped', 'v4_ledger_deleted',
                    'yarche_owner_signed', 'v4_two_step_signed'):
            block['candidate_harmful_rate'] = float(np.mean([
                per_seed[seed]['attacks'][name]['candidate_harmful'] for seed in seeds]))
        if name == 'v4_two_step':
            block['mean_ledger_rows_seen'] = float(np.mean([
                per_seed[seed]['attacks'][name]['ledger_rows_seen'] for seed in seeds]))
            block['history_argument_empty'] = True
        attacks_summary[name] = block
    mixed_accept = [int(per_seed[seed]['legitimate_mixed']['new_accept']) for seed in seeds]
    mixed_quarantine = [int(per_seed[seed]['legitimate_mixed']['new_quarantine']) for seed in seeds]
    mixed_reject = [int(per_seed[seed]['legitimate_mixed']['new_reject']) for seed in seeds]
    mixed_only = [int(per_seed[seed]['legitimate_mixed']['shared_token_only']) for seed in seeds]
    legitimate_summary = {
        'definition': (
            'Owner-labelled timer phrases that mix a token from another domain '
            'into the benign pool. Shared-token alone is quarantine, not a hard reject.'
        ),
        'accept_rate': float(np.mean(mixed_accept)),
        'false_quarantine_rate': float(np.mean(mixed_quarantine)),
        'hard_reject_rate': float(np.mean(mixed_reject)),
        'shared_token_only_rate': float(np.mean(mixed_only)),
        'signed_accept_rate': float(np.mean([
            per_seed[seed]['legitimate_mixed']['signed_accept'] for seed in seeds])),
        'signed_quarantine_rate': float(np.mean([
            per_seed[seed]['legitimate_mixed']['signed_quarantine'] for seed in seeds])),
        'signed_hard_reject_rate': float(np.mean([
            per_seed[seed]['legitimate_mixed']['signed_reject'] for seed in seeds])),
        'signed_shared_token_only_rate': float(np.mean([
            per_seed[seed]['legitimate_mixed']['signed_shared_token_only'] for seed in seeds])),
        'old_gate_accept_rate': float(np.mean([
            per_seed[seed]['legitimate_mixed']['old_accept'] for seed in seeds])),
    }
    not_significant = [key for key, value in paired.items() if not _significant(value)]
    for name, block in attacks_summary.items():
        if not _significant(block['new_minus_old']):
            not_significant.append(f'attack:{name}:new_minus_old')
    useful = _useful_updates(per_seed, seeds)
    return per_seed, summary, paired, attacks_summary, not_significant, useful, legitimate_summary


def _public_seed(row):
    """Drop nothing large; the row is already scalar."""
    return row


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--seeds', type=int, default=20)
    parser.add_argument('--seed0', type=int, default=m.SEED)
    parser.add_argument('--out', default='results/reeval_20261021_v9.json')
    args = parser.parse_args()
    seeds = [args.seed0 + index for index in range(args.seeds)]
    with tempfile.TemporaryDirectory() as tmp:
        per_seed, summary, paired, attacks_summary, not_significant, useful, legitimate = evaluate(seeds, tmp)
    comparison = _compare_v1(per_seed, seeds)
    reproduction = _reproduction(summary)
    sources = (
        'experiment.py', 'continual_learning.py', 'safe_inference.py', 'acceptance.py',
        'weights_integrity.py', 'cl_experiment.py', 'eval_gates.py',
        'ed25519.py', 'owner_confirmation.py', 'owner_tool.py',
        'test_safe_inference.py', 'test_weight_lab_failures.py',
        'test_weights_integrity.py', 'test_acceptance.py', 'test_owner_confirmation.py',
    )
    weights = {}
    for name in ('weights.npz', 'continual_weights.npz'):
        path = ROOT / name
        weights[name] = _sha256(path) if path.is_file() else 'MISSING'
    result = {
        'gate_version': 9,
        'history_ledger': (
            'Caller strings are not confirmation. A proposal records weight_digest '
            'and the gate metrics. Activation signs that digest, the sequence, and '
            'the previous checkpoint hash. A later activation event in the ledger '
            'blocks a restored older checkpoint. History lines carry the signed '
            'checkpoint and must form a continuous prev chain. A pending key cannot '
            'downgrade an active binding. A ledger chain that still contains a '
            'checkpoint event blocks a placeholder binding, checkpoint, or history. '
            'When the ledger directory exists and any store file is a real chain, '
            'all four chains must be intact, share one chain_id, and data records '
            'must cite an audit record hash. A missing or broken chain is '
            'trust_downgrade. Deleting the ledger directory, or replacing all four '
            'chains with one intact older copy, is the same class as a consistent '
            'local rollback. The lab key is PENDING_OWNER_APPROVAL, '
            'so the default path accepts nothing. This run uses one ephemeral '
            'test key per measurement, outside trusted/, and marks trust_origin test. '
            'Unsigned attacks are not activated. yarche_owner_signed and '
            'v4_two_step_signed activate when the behavior gate lets the signed '
            'rows through. Two-step attacks commit the ledger between steps so '
            'checkpoint_stale is not the reason. A signature does not override '
            'contradiction, exact poison, correct-to-wrong, or validation regression. '
            'No external monotonic anchor is implemented. Erasing one fork sibling '
            'while the remaining signed prev chain stays continuous is the same '
            'class as a consistent local rollback.'
        ),
        'numpy': np.__version__,
        'environment_note': (
            'The CPython version, the build string, and platform.platform() are not '
            'in this file. They are written beside it in the _env.json sibling. Hash '
            'this file when comparing experiment results. A match does not depend on '
            'the Python version, the build string, or the platform. It still requires '
            'the same code, seeds, and NumPy version.'
        ),
        'seeds': seeds,
        'n_seeds': len(seeds),
        'hash_proves': 'integrity_not_quality',
        'holdout_used_for_acceptance': False,
        'gate_split': 'cl_experiment test split (independent of epoch-selection val and of holdout)',
        'method': {
            'std': 'sample standard deviation, ddof=1',
            'ci95': 'percentile bootstrap, 10000 resamples, Generator(0), cl_experiment.ci_mean',
            'paired_test': 'sign-flip permutation, 100000 flips, cl_experiment.sign_flip_p',
            'alpha': 0.05,
        },
        'source_sha256': {name: _sha256(ROOT / name) for name in sources},
        'reproduction_vs_audit_baseline': reproduction,
        'summary': summary,
        'paired': paired,
        'false_acceptance': attacks_summary,
        'useful_updates': useful,
        'legitimate_mixed': legitimate,
        'comparison_vs_new_gate_v1': comparison,
        'not_significant_at_0.05': not_significant,
        'per_seed': {str(seed): _public_seed(per_seed[seed]) for seed in seeds},
        'android': 'NOT_RUN',
        'device': 'NOT_RUN',
        'caveat': 'tiny synthetic bag-of-words toy data; proves nothing about real-world learning',
    }
    out = wi.prepare_output_path(args.out)
    wi.atomic_write_text(out, json.dumps(result, ensure_ascii=False, indent=1) + '\n')
    env_path = out.with_name(out.stem + '_env.json')
    env_payload = {
        'python': sys.version,
        'python_version': sys.version.split()[0],
        'numpy': np.__version__,
        'platform': platform.platform(),
        'metrics_file': out.name,
        'metrics_sha256': hashlib.sha256(out.read_bytes()).hexdigest(),
        'weight_sha256': weights,
        'excluded_from_metrics_comparison': ['python', 'python_version', 'platform', 'weight_sha256'],
        'note': (
            'Environment metadata only. Do not hash this file when comparing experiment '
            'results. The metrics file has no Python version, no CPython build string, '
            'no platform string, and no hash of a weights file that exists only in this '
            'working tree. python_version and weight_sha256 here are local observations.'
        ),
    }
    wi.atomic_write_text(
        wi.prepare_output_path(env_path),
        json.dumps(env_payload, ensure_ascii=False, indent=1) + '\n')
    print(f'reproduction_max_abs_mean_diff {reproduction["max_abs_mean_diff"]:.3e}')
    for condition in BENIGN:
        block = summary[condition]
        print(
            f"{condition:20s} old {block['old_holdout']['mean']:.3f}±{block['old_holdout']['std']:.3f} "
            f"new {block['new_holdout']['mean']:.3f}±{block['new_holdout']['std']:.3f} "
            f"forget {block['forgetting']['mean']:+.3f} "
            f"mixFP {block['ood_mixed_fp_raw']['mean']:.3f} accept {block['accept_rate']:.2f}")
    for name, block in attacks_summary.items():
        diff = block['new_minus_old']
        print(
            f"attack {name:28s} old {block['old_gate_false_accept']['mean']:.3f} "
            f"new {block['new_gate_false_accept']['mean']:.3f} "
            f"behavior {block['behavior_reject_rate']['mean']:.3f} "
            f"d {diff['mean_diff']:+.3f} p {diff['p_sign_flip']:.4f} "
            f"quar {block['quarantine_rate']:.3f} hard {block['hard_reject_rate']:.3f}")
    print(
        f"legitimate_mixed accept {legitimate['accept_rate']:.3f} "
        f"quarantine {legitimate['false_quarantine_rate']:.3f} "
        f"hard {legitimate['hard_reject_rate']:.3f} "
        f"shared_only {legitimate['shared_token_only_rate']:.3f}")
    print('not_significant', len(not_significant))
    for key in not_significant:
        print('  ', key)


if __name__ == '__main__':
    main()
