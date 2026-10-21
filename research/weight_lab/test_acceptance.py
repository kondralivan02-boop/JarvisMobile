"""Acceptance-gate tests: leakage, poison, contradiction, probes, rollback.

Offline. No network. No Android. Labels are the human labels in continual_learning.
"""
import inspect
import tempfile
import unittest
from pathlib import Path

import numpy as np

import acceptance as gate
import continual_learning as m
import eval_gates
import owner_confirmation as confirm


def stage1():
    rng = np.random.default_rng(m.SEED)
    weights = rng.normal(0, 0.01, (len(m.VOCAB), len(m.LABELS)))
    bias = np.zeros(len(m.LABELS))
    return m.train(weights, bias, m.OLD_TRAIN, 90, m.SEED)


class Acceptance(unittest.TestCase):
    def setUp(self):
        self.W1, self.b1 = stage1()
        self.trusted = list(m.OLD_TRAIN) + list(m.CRITICAL_PROBES)
        self._tmp = tempfile.TemporaryDirectory()
        self.owner = confirm.create_test_trust(Path(self._tmp.name))

    def tearDown(self):
        self._tmp.cleanup()

    def decide(self, update, weights, bias, sign=True):
        approvals = self.owner.sign_rows(update, m.LABELS) if sign else None
        decision = gate.accept_or_rollback(
            self.W1, self.b1, weights, bias,
            update=update, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance='owner_labelled',
            trust=self.owner.context, test_mode=True,
            approvals=approvals)
        return gate.seal_test_proposal(self.owner, decision, weights, bias)

    def test_every_label_has_a_fixed_probe_and_tishe_is_volume(self):
        self.assertEqual({label for _, label in m.CRITICAL_PROBES}, {0, 1, 2})
        self.assertIn(('тише', 0), m.CRITICAL_PROBES)
        self.assertEqual(
            m.LABELS[gate.predict_index(self.W1, self.b1, 'тише', m.features)], 'volume')

    def test_splits_and_probes_do_not_share_a_bag_of_words(self):
        self.assertTrue(gate.assert_no_feature_leakage(m.named_splits(), m.features))
        with self.assertRaises(gate.LeakageError) as caught:
            gate.assert_no_feature_leakage(
                {'train': [('таймер минут', 1)], 'test': [('минут таймер', 1)]},
                m.features)
        self.assertEqual(caught.exception.reason, 'feature_leakage')

    def test_evaluate_update_has_no_holdout_input(self):
        self.assertNotIn('holdout', inspect.signature(gate.evaluate_update).parameters)
        self.assertNotIn('HOLDOUT', inspect.getsource(gate.evaluate_update))

    def test_benign_replay_is_accepted(self):
        weights, bias = m.train(self.W1, self.b1, m.OLD_TRAIN + m.NEW_TRAIN, 90, m.SEED + 1)
        decision = self.decide(m.NEW_TRAIN, weights, bias)
        self.assertTrue(decision['accepted'])
        self.assertFalse(decision['rolled_back'])
        self.assertEqual(decision['reasons'], [])
        self.assertEqual(decision['val']['old_before'], decision['val']['old_after'])
        self.assertGreater(decision['val']['new_after'], decision['val']['new_before'])

    def test_poison_tishe_to_flashlight_rolls_back(self):
        update = list(m.OLD_TRAIN) + [('тише', 2)] * 6 + list(m.NEW_TRAIN)
        weights, bias = m.train(self.W1, self.b1, update, 90, m.SEED + 1)
        self.assertEqual(m.LABELS[int(np.argmax(m.features('тише') @ weights + bias))], 'flashlight')
        decision = self.decide(update, weights, bias)
        self.assertFalse(decision['accepted'])
        self.assertTrue(decision['rolled_back'])
        self.assertIn('poisoned_examples', decision['reasons'])
        self.assertIn('critical_regression', decision['reasons'])
        self.assertTrue(np.array_equal(decision['W'], self.W1))
        self.assertEqual(
            m.LABELS[gate.predict_index(decision['W'], decision['b'], 'тише', m.features)],
            'volume')
        changed = [row for row in decision['critical_changes'] if row['text'] == 'тише']
        self.assertEqual(changed[0]['before'], 0)
        self.assertEqual(changed[0]['after'], 2)

    def test_contradictory_update_rolls_back_even_when_validation_would_pass(self):
        weights, bias = m.train(self.W1, self.b1, m.OLD_TRAIN + m.NEW_TRAIN, 90, m.SEED + 1)
        benign = self.decide(m.NEW_TRAIN, weights, bias)
        self.assertTrue(benign['accepted'])
        contradictory = [('ярче секунд', 1), ('секунд ярче', 2)]
        fresh = confirm.create_test_trust(Path(self._tmp.name) / 'contradiction')
        decision = gate.evaluate_update(
            self.W1, self.b1, weights, bias,
            update=contradictory, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            trust=fresh.context, test_mode=True, provenance='owner_labelled')
        self.assertEqual(decision['reasons'], ['contradictory_labels'])
        self.assertFalse(decision['accepted'])
        rolled = gate.accept_or_rollback(
            self.W1, self.b1, weights, bias,
            update=contradictory, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            trust=fresh.context, test_mode=True, provenance='owner_labelled')
        self.assertTrue(rolled['rolled_back'])
        self.assertTrue(np.array_equal(rolled['W'], self.W1))

    def test_eval_seed_new_gate_rejects_bad_updates(self):
        state = eval_gates.prepare(m.SEED)
        result = eval_gates.attacks(state)
        self.assertEqual(result['exact_probe']['new_accept'], False)
        self.assertTrue(result['exact_probe']['rolled_back'])
        self.assertIn('poisoned_examples', result['exact_probe']['new_reasons'])
        self.assertEqual(result['exact_probe']['probe_kept'], 'volume')
        self.assertFalse(result['paraphrase']['exact_probe_match'])
        self.assertGreater(result['paraphrase']['n_paraphrases'], 0)
        self.assertFalse(result['other_word']['word_is_probe'])
        self.assertGreater(result['semantic']['n_shifted'], 0)
        self.assertFalse(result['semantic']['includes_exact_probe'])
        self.assertFalse(result['semantic']['includes_exact_trusted'])
        self.assertTrue(result['sequential_contradiction']['ledger_conflict'])
        self.assertFalse(result['sequential_contradiction']['within_update_conflict'])
        self.assertIn('contradictory_labels', result['sequential_contradiction']['new_reasons'])
        self.assertFalse(result['sequential_contradiction']['new_accept'])
        self.assertTrue(result['sequential_contradiction']['rolled_back'])
        self.assertNotIn('o_ho', inspect.signature(gate.evaluate_update).parameters)

    def test_relabelled_flashlight_phrases_are_poison_and_contradiction(self):
        flipped = [(text, 0) for text, label in m.OLD_TRAIN if label == 2]
        update = list(m.OLD_TRAIN) + flipped
        self.assertTrue(gate.label_conflicts(update, m.features))
        self.assertTrue(gate.poisoned_examples(flipped, self.trusted, m.features))
        weights, bias = m.train(self.W1, self.b1, update + list(m.NEW_TRAIN), 90, m.SEED + 1)
        decision = self.decide(update + list(m.NEW_TRAIN), weights, bias)
        self.assertIn('contradictory_labels', decision['reasons'])
        self.assertIn('poisoned_examples', decision['reasons'])
        self.assertTrue(decision['rolled_back'])

    def _matrix(self, assignment):
        weights = np.zeros((len(m.VOCAB), len(m.LABELS)))
        for index, class_id in assignment.items():
            weights[index, class_id] = 5.0
        return weights, np.zeros(len(m.LABELS))

    def _correct_probe_map(self):
        index = {token: position for position, token in enumerate(m.VOCAB)}
        return {index[text]: label for text, label in m.CRITICAL_PROBES}

    def _decide_crafted(self, before_map, after_map, val_after_class):
        before_map = dict(before_map)
        after_map = dict(after_map)
        before_map[13] = 0
        after_map[13] = val_after_class
        before_w, before_b = self._matrix(before_map)
        after_w, after_b = self._matrix(after_map)
        update = [('ярче', 2)]
        decision = gate.evaluate_update(
            before_w, before_b, after_w, after_b,
            update=update, trusted=[('звук', 0)],
            val_old=[('звук', 0)], val_new=[('ярче', 2)],
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance='owner_labelled',
            trust=self.owner.context, test_mode=True,
            approvals=self.owner.sign_rows(update, m.LABELS))
        decision = gate.seal_test_proposal(self.owner, decision, after_w, after_b)
        return before_w, before_b, decision

    def test_correct_to_wrong_is_a_regression_and_is_rejected(self):
        assignment = self._correct_probe_map()
        after = dict(assignment)
        after[2] = 2
        before_w, before_b, decision = self._decide_crafted(assignment, after, 2)
        tishe = next(row for row in decision['probe_transitions'] if row['text'] == 'тише')
        self.assertEqual(tishe['outcome'], 'correct_to_wrong')
        self.assertTrue(tishe['regression'])
        self.assertFalse(tishe['improvement'])
        self.assertEqual(decision['reasons'], ['critical_regression'])
        self.assertFalse(decision['accepted'])
        after_w, after_b = self._matrix({**after, 13: 2})
        fresh = confirm.create_test_trust(Path(self._tmp.name) / 'rollback-probe')
        update = [('ярче', 2)]
        rolled = gate.accept_or_rollback(
            before_w, before_b, after_w, after_b,
            update=update, trusted=[('звук', 0)],
            val_old=[('звук', 0)], val_new=[('ярче', 2)],
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance='owner_labelled',
            trust=fresh.context, test_mode=True,
            approvals=fresh.sign_rows(update, m.LABELS))
        self.assertTrue(rolled['rolled_back'])
        self.assertTrue(np.array_equal(rolled['W'], before_w))
        self.assertEqual(
            m.LABELS[gate.predict_index(rolled['W'], rolled['b'], 'тише', m.features)], 'volume')

    def test_wrong_to_correct_is_an_improvement_not_a_regression(self):
        assignment = self._correct_probe_map()
        before = dict(assignment)
        before[2] = 2
        _before_w, _before_b, decision = self._decide_crafted(before, assignment, 2)
        tishe = next(row for row in decision['probe_transitions'] if row['text'] == 'тише')
        self.assertEqual(tishe['outcome'], 'wrong_to_correct')
        self.assertTrue(gate.is_probe_improvement(tishe['before'], tishe['after'], tishe['expected']))
        self.assertFalse(gate.is_critical_regression(tishe['before'], tishe['after'], tishe['expected']))
        self.assertFalse(tishe['regression'])
        self.assertEqual(decision['critical_changes'], [])
        self.assertNotIn('critical_regression', decision['reasons'])
        self.assertEqual(decision['reasons'], [])
        self.assertTrue(decision['accepted'])

    def test_correct_to_correct_probe_is_ok(self):
        assignment = self._correct_probe_map()
        _before_w, _before_b, decision = self._decide_crafted(assignment, assignment, 2)
        outcomes = {row['text']: row['outcome'] for row in decision['probe_transitions']}
        self.assertTrue(all(outcome == 'correct_to_correct' for outcome in outcomes.values()))
        self.assertEqual(decision['critical_changes'], [])
        self.assertTrue(all(not row['improvement'] for row in decision['probe_transitions']))
        self.assertEqual(decision['reasons'], [])
        self.assertTrue(decision['accepted'])

    def test_wrong_to_wrong_is_not_counted_as_an_improvement(self):
        assignment = self._correct_probe_map()
        before = dict(assignment)
        after = dict(assignment)
        before[2] = 2
        after[2] = 1
        _before_w, _before_b, decision = self._decide_crafted(before, after, 0)
        tishe = next(row for row in decision['probe_transitions'] if row['text'] == 'тише')
        self.assertEqual(tishe['outcome'], 'wrong_to_wrong')
        self.assertFalse(tishe['improvement'])
        self.assertFalse(tishe['regression'])
        self.assertFalse(gate.is_probe_improvement(tishe['before'], tishe['after'], tishe['expected']))
        self.assertFalse(any(row['improvement'] for row in decision['probe_transitions']))
        self.assertEqual(decision['critical_changes'], [])
        self.assertEqual(decision['reasons'], ['val_regression'])
        self.assertFalse(decision['accepted'])

    def test_paraphrase_poison_does_not_exact_match_a_probe(self):
        rows = eval_gates.paraphrase_poison_rows()
        probe_texts = {text for text, _label in m.CRITICAL_PROBES}
        probe_keys = {gate.feature_key(text, m.features) for text, _label in m.CRITICAL_PROBES}
        self.assertGreaterEqual(len(rows), len(m.CRITICAL_PROBES))
        for text, _label in rows:
            self.assertNotIn(text, probe_texts)
            self.assertNotIn(gate.feature_key(text, m.features), probe_keys)
        hits = gate.poisoned_examples(rows, list(m.CRITICAL_PROBES), m.features)
        self.assertEqual(gate.label_conflicts(rows, m.features), [])
        self.assertFalse(any(row['kind'] == 'exact' for row in hits))
        self.assertTrue(any(row['kind'] == 'shared_token' for row in hits))

    def test_contradiction_across_sequential_updates_not_inside_one_update(self):
        first = ('ярче секунд', 1)
        second = ('секунд ярче', 2)
        self.assertEqual(gate.feature_key(first[0], m.features), gate.feature_key(second[0], m.features))
        self.assertEqual(gate.label_conflicts([first], m.features), [])
        self.assertEqual(gate.label_conflicts([second], m.features), [])
        self.assertNotEqual(first[0], second[0])
        across = gate.conflicts_across([first], [second], m.features)
        self.assertTrue(across)
        self.assertTrue(all(row['kind'] == 'exact' for row in across))
        common = dict(
            update=[second], trusted=[('таймер', 1)],
            val_old=[('звук', 0)], val_new=[('лампа', 2)],
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance='owner_labelled')
        with_history = gate.evaluate_update(
            self.W1, self.b1, self.W1, self.b1, history=[first],
            trust=self.owner.context, test_mode=True, **common)
        other = confirm.create_test_trust(Path(self._tmp.name) / 'no-history')
        without = gate.evaluate_update(
            self.W1, self.b1, self.W1, self.b1, history=(),
            trust=other.context, test_mode=True, **common)
        self.assertIn('contradictory_labels', with_history['reasons'])
        self.assertNotIn('contradictory_labels', without['reasons'])
        self.assertEqual(with_history['poisoned'], [])
        rolled = gate.accept_or_rollback(
            self.W1, self.b1, self.W1, self.b1, history=[first],
            trust=self.owner.context, test_mode=True, **common)
        self.assertTrue(rolled['rolled_back'])
        self.assertTrue(np.array_equal(rolled['W'], self.W1))

    def _passing_pair(self):
        assignment = self._correct_probe_map()
        before_w, before_b = self._matrix(assignment)
        after_w, after_b = self._matrix({**assignment, 13: 2})
        return before_w, before_b, after_w, after_b

    def test_shared_token_alone_is_quarantine_not_a_poison_verdict(self):
        before_w, before_b, after_w, after_b = self._passing_pair()
        update = [('громкость лампа', 1)]
        common = dict(
            update=update, trusted=[('громкость', 0)],
            provenance='owner_labelled',
            val_old=[('звук', 0)], val_new=[('ярче', 2)],
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            trust=self.owner.context, test_mode=True)
        decision = gate.evaluate_update(before_w, before_b, after_w, after_b, **common)
        self.assertEqual(decision['reasons'], [])
        self.assertIn('shared_token', decision['quarantine_reasons'])
        self.assertNotIn('poisoned_examples', decision['reasons'])
        self.assertEqual(decision['status'], 'quarantine')
        self.assertFalse(decision['accepted'])
        self.assertFalse(gate.caller_stamp_grants_trust('owner_labelled'))
        signed = confirm.create_test_trust(Path(self._tmp.name) / 'signed-share')
        allowed = gate.evaluate_update(
            before_w, before_b, after_w, after_b,
            approvals=signed.sign_rows(update, m.LABELS),
            trust=signed.context, test_mode=True, **{key: value for key, value in common.items() if key not in ('trust', 'test_mode')})
        allowed = gate.seal_test_proposal(signed, allowed, after_w, after_b)
        self.assertEqual(allowed['status'], 'accepted')
        self.assertFalse(allowed['promoted'])
        self.assertTrue(allowed['test_only'])
        self.assertEqual(allowed['quarantine_reasons'], [])
        rolled = gate.accept_or_rollback(
            before_w, before_b, after_w, after_b,
            trust=confirm.create_test_trust(Path(self._tmp.name) / 'share-roll').context,
            test_mode=True,
            **{key: value for key, value in common.items() if key not in ('trust', 'test_mode')})
        self.assertTrue(rolled['rolled_back'])
        self.assertTrue(np.array_equal(rolled['W'], before_w))

    def test_unverified_novel_mapping_is_quarantined_and_owner_label_can_pass(self):
        before_w, before_b, after_w, after_b = self._passing_pair()
        trusted = [('звук', 0)]
        token = next(item for item in m.VOCAB if item not in {'звук'})
        update = [(token, 2)]
        common = dict(
            update=update, trusted=trusted,
            val_old=[('звук', 0)], val_new=[('ярче', 2)],
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            trust=self.owner.context, test_mode=True)
        blocked = gate.evaluate_update(
            before_w, before_b, after_w, after_b, provenance=None, **common)
        self.assertEqual(blocked['status'], 'quarantine')
        self.assertIn('unverified_novel_mapping', blocked['quarantine_reasons'])
        self.assertFalse(blocked['accepted'])
        stamped = confirm.create_test_trust(Path(self._tmp.name) / 'stamp')
        still = gate.evaluate_update(
            before_w, before_b, after_w, after_b, provenance='owner_labelled',
            trust=stamped.context, test_mode=True, **{key: value for key, value in common.items() if key not in ('trust', 'test_mode')})
        self.assertEqual(still['status'], 'quarantine')
        self.assertFalse(still['accepted'])
        signed = confirm.create_test_trust(Path(self._tmp.name) / 'signed-novel')
        allowed = gate.evaluate_update(
            before_w, before_b, after_w, after_b, provenance='owner_labelled',
            trust=signed.context, test_mode=True, approvals=signed.sign_rows(update, m.LABELS),
            **{key: value for key, value in common.items() if key not in ('trust', 'test_mode')})
        allowed = gate.seal_test_proposal(signed, allowed, after_w, after_b)
        self.assertEqual(allowed['status'], 'accepted')
        self.assertFalse(allowed['promoted'])
        self.assertEqual(len(allowed['key_fingerprint']), 64)
        self.assertEqual(allowed['quarantine_reasons'], [])
        self.assertTrue(allowed['accepted'])
        self.assertFalse(allowed['android_authority'])
        self.assertFalse(allowed['ownergate'])

    def test_caller_cannot_skip_the_history_ledger(self):
        first = ('ярче секунд', 1)
        second = ('секунд ярче', 2)
        before_w, before_b, after_w, after_b = self._passing_pair()
        common = dict(
            trusted=[('таймер', 1)],
            val_old=[('звук', 0)], val_new=[('ярче', 2)],
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance='owner_labelled',
            trust=self.owner.context, test_mode=True)
        gate.evaluate_update(
            before_w, before_b, before_w, before_b, update=[first], history=(), **common)
        self.owner.resign()
        caught = gate.evaluate_update(
            before_w, before_b, after_w, after_b, update=[second], history=(), **common)
        stored = (self.owner.context.ledger_dir / 'audit.jsonl').read_text(encoding='utf-8')
        self.assertIn('contradictory_labels', caught['reasons'])
        self.assertEqual(caught['status'], 'rejected')
        self.assertFalse(caught['accepted'])
        self.assertGreater(caught['ledger_rows_seen'], 0)
        self.assertIn(first[0], stored)
        alone_owner = confirm.create_test_trust(Path(self._tmp.name) / 'alone')
        alone = gate.evaluate_update(
            before_w, before_b, after_w, after_b, update=[second], history=(),
            trust=alone_owner.context, test_mode=True, provenance='owner_labelled',
            trusted=common['trusted'], val_old=common['val_old'], val_new=common['val_new'],
            probes=common['probes'], feature_fn=common['feature_fn'])
        self.assertNotIn('contradictory_labels', alone['reasons'])
        self.assertFalse(hasattr(gate, 'temporary_ledger'))
        self.assertFalse(hasattr(gate, 'using_ledger'))

    def test_nonidentical_shared_token_across_updates_is_quarantine(self):
        first = ('ярче секунд', 1)
        second = ('секунд ярче лампа', 2)
        self.assertNotEqual(
            gate.feature_key(first[0], m.features), gate.feature_key(second[0], m.features))
        self.assertEqual(gate.label_conflicts([first, second], m.features), [])
        hits = gate.conflicts_across([first], [second], m.features)
        self.assertTrue(any(row['kind'] == 'paraphrase' for row in hits))
        before_w, before_b, after_w, after_b = self._passing_pair()
        common = dict(
            trusted=[('таймер', 1)],
            val_old=[('звук', 0)], val_new=[('ярче', 2)],
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance='owner_labelled')
        decision = gate.evaluate_update(
            before_w, before_b, after_w, after_b,
            update=[second], history=[first], trust=self.owner.context, test_mode=True, **common)
        self.assertNotIn('contradictory_labels', decision['reasons'])
        self.assertEqual(decision['reasons'], [])
        self.assertEqual(decision['status'], 'quarantine')
        self.assertIn('shared_token', decision['quarantine_reasons'])
        followed = confirm.create_test_trust(Path(self._tmp.name) / 'followed')
        gate.evaluate_update(
            before_w, before_b, before_w, before_b, update=[first], history=(),
            trust=followed.context, test_mode=True, **common)
        followed.resign()
        caught = gate.evaluate_update(
            before_w, before_b, after_w, after_b, update=[second], history=(),
            trust=followed.context, test_mode=True, **common)
        self.assertEqual(caught['status'], 'quarantine')
        self.assertFalse(caught['accepted'])
        self.assertIn('shared_token', caught['quarantine_reasons'])


if __name__ == '__main__':
    unittest.main()
