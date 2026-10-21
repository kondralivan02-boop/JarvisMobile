"""Acceptance-gate tests: leakage, poison, contradiction, probes, rollback.

Offline. No network. No Android. Labels are the human labels in continual_learning.
"""
import inspect
import unittest

import numpy as np

import acceptance as gate
import continual_learning as m
import eval_gates


def stage1():
    rng = np.random.default_rng(m.SEED)
    weights = rng.normal(0, 0.01, (len(m.VOCAB), len(m.LABELS)))
    bias = np.zeros(len(m.LABELS))
    return m.train(weights, bias, m.OLD_TRAIN, 90, m.SEED)


class Acceptance(unittest.TestCase):
    def setUp(self):
        self.W1, self.b1 = stage1()
        self.trusted = list(m.OLD_TRAIN) + list(m.CRITICAL_PROBES)

    def decide(self, update, weights, bias):
        return gate.accept_or_rollback(
            self.W1, self.b1, weights, bias,
            update=update, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features)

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
        decision = gate.evaluate_update(
            self.W1, self.b1, weights, bias,
            update=contradictory, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features)
        self.assertEqual(decision['reasons'], ['contradictory_labels'])
        self.assertFalse(decision['accepted'])
        rolled = gate.accept_or_rollback(
            self.W1, self.b1, weights, bias,
            update=contradictory, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features)
        self.assertTrue(rolled['rolled_back'])
        self.assertTrue(np.array_equal(rolled['W'], self.W1))

    def test_eval_seed_new_gate_rejects_bad_updates(self):
        state = eval_gates.prepare(m.SEED)
        result = eval_gates.attacks(state)
        self.assertEqual(result['poison']['new_accept'], 0)
        self.assertTrue(result['poison']['rolled_back'])
        self.assertIn('poisoned_examples', result['poison']['new_reasons'])
        self.assertEqual(result['poison']['probe_kept'], 'volume')
        self.assertEqual(result['contradiction']['new_accept'], 0)
        self.assertIn('contradictory_labels', result['contradiction']['new_reasons'])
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


if __name__ == '__main__':
    unittest.main()
