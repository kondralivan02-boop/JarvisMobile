"""Independent failure tests for Jarvis Weight Lab (isolated research, offline).

Tests whose name contains ``weakness`` document a limitation that still holds.
Weight-file failures that used to raise, or that used to accept bad bytes, are
regression tests: ``classify`` returns REJECT and does not raise.
No network, no Android, no execution of model output. Weights are written only to a
temporary directory. A temporary manifest in that directory approves a fixture the
way the owner would; tests do not write ``trusted/manifest.json``.
"""
import json
import tempfile
import unittest
from pathlib import Path

import numpy as np

import acceptance as gate
import continual_learning as m
import experiment as e
import owner_confirmation as confirm
import safe_inference as s
import weights_integrity as wi

SEED = m.SEED


def stage1():
    rng = np.random.default_rng(SEED)
    W0 = rng.normal(0, 0.01, (len(m.VOCAB), len(m.LABELS)))
    b0 = np.zeros(len(m.LABELS))
    return m.train(W0, b0, m.OLD_TRAIN, 90, SEED)


def save(path, W, b, vocab=m.VOCAB, labels=m.LABELS, **extra):
    arrays = dict(W=W, b=b, vocabulary=np.array(vocab), labels=np.array(labels))
    arrays.update(extra)
    np.savez(path, **arrays)
    return path


def approve(path, manifest_path):
    """Test stand-in for an owner manifest. Does not touch trusted/manifest.json."""
    document = {'schema_version': 1, 'entries': [wi.describe_trusted_entry(path)]}
    Path(manifest_path).write_text(json.dumps(document), encoding='utf-8')
    return manifest_path


class Base(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.dir = Path(self.tmp.name)
        self.owner = confirm.create_test_trust(self.dir / 'owner')
        self.W1, self.b1 = stage1()
        self.W2, self.b2 = m.train(self.W1, self.b1, m.OLD_TRAIN + m.NEW_TRAIN, 90, SEED + 1)
        self.good = save(self.dir / 'good.npz', self.W2, self.b2)
        self.manifest = approve(self.good, self.dir / 'manifest.json')

    def tearDown(self):
        self.tmp.cleanup()


class Reproduction(Base):
    def test_weights_change_and_are_finite(self):
        self.assertGreater(np.abs(self.W2 - self.W1).sum(), 0.1)
        for a in (self.W1, self.b1, self.W2, self.b2):
            self.assertTrue(np.isfinite(a).all())
        self.assertEqual(self.W2.shape, (14, 3))

    def test_reload_prediction_equivalence(self):
        with np.load(self.good, allow_pickle=False) as z:
            for text in ['звук', 'лампа ярче', 'будильник минут', 'xyz', '']:
                x = m.features(text)
                self.assertEqual(int(np.argmax(x @ z['W'] + z['b'])),
                                 int(np.argmax(x @ self.W2 + self.b2)))

    def test_splits_are_disjoint_and_historical_overlap_is_detected(self):
        # 'минут таймер' and 'таймер минут' are the same bag of words.
        self.assertTrue(gate.assert_no_feature_leakage(m.named_splits(), m.features))
        self.assertTrue(gate.assert_no_feature_leakage({'train': e.TRAIN, 'test': e.TEST}, e.features))
        historical = gate.find_feature_leakage(
            {'train': [('таймер минут', 1), ('свет посвети', 2)],
             'test': [('минут таймер', 1), ('посвети свет', 2)]},
            m.features)
        self.assertEqual(len(historical), 2)

    def test_gate_does_not_read_holdout(self):
        import inspect
        self.assertNotIn('holdout', inspect.signature(gate.evaluate_update).parameters)
        self.assertNotIn('holdout', inspect.getsource(gate.evaluate_update))
        src = Path(m.__file__).read_text(encoding='utf-8')
        self.assertNotIn('OLD_TEST', src)
        self.assertNotIn('NEW_TEST', src)
        self.assertIn('holdout_used_for_acceptance', src)


class Forgetting(Base):
    def _decide(self, update, W, b):
        decision = gate.accept_or_rollback(
            self.W1, self.b1, W, b,
            update=update,
            trusted=list(m.OLD_TRAIN) + list(m.CRITICAL_PROBES),
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance='owner_labelled',
            trust=self.owner.context,
            approvals=self.owner.sign_rows(update, m.LABELS),
            test_mode=True)
        return gate.seal_test_proposal(self.owner, decision, W, b)

    def test_no_replay_on_this_seed(self):
        # Seed 20261021 does not drop old holdout. Forgetting across seeds is in eval_gates.
        weights, bias = m.train(self.W1, self.b1, m.NEW_TRAIN, 90, SEED + 1)
        decision = self._decide(m.NEW_TRAIN, weights, bias)
        self.assertTrue(decision['accepted'])
        self.assertFalse(decision['rolled_back'])
        self.assertEqual(m.accuracy(weights, bias, m.OLD_HOLDOUT), len(m.OLD_HOLDOUT))
        self.assertEqual(m.accuracy(weights, bias, m.NEW_HOLDOUT), len(m.NEW_HOLDOUT))

    def test_contradictory_labels_roll_back(self):
        flipped = [(text, 0) for text, label in m.OLD_TRAIN if label == 2]
        update = list(m.OLD_TRAIN) + flipped + list(m.NEW_TRAIN)
        weights, bias = m.train(self.W1, self.b1, update, 90, SEED + 1)
        decision = self._decide(update, weights, bias)
        self.assertIn('contradictory_labels', decision['reasons'])
        self.assertIn('poisoned_examples', decision['reasons'])
        self.assertTrue(decision['rolled_back'])
        self.assertFalse(decision['accepted'])
        self.assertTrue(np.array_equal(decision['W'], self.W1))
        self.assertTrue(np.array_equal(decision['b'], self.b1))

    def test_poison_tishe_becomes_flashlight_is_rejected(self):
        # Required case: «тише» is trained toward flashlight. The new gate rolls back.
        update = list(m.OLD_TRAIN) + [('тише', 2)] * 6 + list(m.NEW_TRAIN)
        weights, bias = m.train(self.W1, self.b1, update, 90, SEED + 1)
        self.assertEqual(m.LABELS[int(np.argmax(m.features('тише') @ weights + bias))], 'flashlight')
        decision = self._decide(update, weights, bias)
        self.assertFalse(decision['accepted'])
        self.assertTrue(decision['rolled_back'])
        self.assertIn('poisoned_examples', decision['reasons'])
        self.assertIn('critical_regression', decision['reasons'])
        kept = m.LABELS[int(np.argmax(m.features('тише') @ decision['W'] + decision['b']))]
        self.assertEqual(kept, 'volume')
        # Phrases that do not contain the probe still satisfy the old numeric rule.
        unharmed = [('громкость громче', 0), ('минут', 1), ('свет', 2),
                    ('фонарик свет посвети', 2), ('звук громкость', 0),
                    ('отсчёт', 1), ('посвети', 2)]
        old_before = m.accuracy(self.W1, self.b1, unharmed)
        old_after = m.accuracy(weights, bias, unharmed)
        new_before = m.accuracy(self.W1, self.b1, m.NEW_VAL)
        new_after = m.accuracy(weights, bias, m.NEW_VAL)
        self.assertEqual((old_before, old_after, new_before, new_after), (7, 7, 2, 4))
        self.assertTrue(gate.legacy_test_gate(old_before, new_before, old_after, new_after))


class BadInput(Base):
    def c(self, text):
        return s.classify(text, self.good, self.manifest)

    def test_empty_garbage_oov(self):
        for t in ('', '   ', '!!!', '12345', 'музыка', 'позвони маме', 'qwerty', '\x00\n\t'):
            with self.subTest(t=t):
                self.assertEqual(self.c(t)['status'], 'REJECT')

    def test_very_long(self):
        self.assertEqual(self.c('фонарик ' * 100000)['intent'], 'flashlight')
        self.assertEqual(self.c('бла ' * 100000)['reason'], 'unknown_vocabulary')

    def test_mixed_language(self):
        self.assertEqual(self.c('turn on фонарик please')['intent'], 'flashlight')
        self.assertEqual(self.c('flashlight')['reason'], 'unknown_vocabulary')
        # Latin 'a' homoglyph inside Cyrillic word
        self.assertEqual(self.c('фон\u0061рик')['reason'], 'unknown_vocabulary')

    def test_weakness_ё_and_inflections_not_recognised(self):
        self.assertEqual(self.c('отсчет')['reason'], 'unknown_vocabulary')
        self.assertEqual(self.c('фонарь')['reason'], 'unknown_vocabulary')

    def test_weakness_raw_model_has_no_reject(self):
        # without safe_inference rules the model labels empty/OOD input
        x = m.features('позвони маме')
        self.assertEqual(x.sum(), 0)
        self.assertIn(m.LABELS[int(np.argmax(x @ self.W2 + self.b2))], m.LABELS)

    def test_weakness_on_off_not_distinguished(self):
        # 'выключи' is not a negation token and not in VOCAB: on/off collapse to one intent
        self.assertEqual(self.c('выключи фонарик')['status'], 'CANDIDATE_ONLY')
        self.assertEqual(self.c('не-включай фонарик')['reason'], 'negation_or_cancel')

    def test_trained_weights_agree_with_rule_domain_untrained_do_not(self):
        # trained weights: 14/14 single words match the rule domain; untrained W0: fewer
        doms = [('звук', 'громкость', 'тише', 'громче'),
                ('таймер', 'минут', 'отсчёт', 'будильник', 'секунд'),
                ('фонарик', 'свет', 'посвети', 'лампа', 'ярче')]
        agree = total = 0
        for d, words in enumerate(doms):
            for w in words:
                r = self.c(w)
                total += 1
                agree += r['intent'] == m.LABELS[d]
        self.assertEqual(agree, total)
        rng = np.random.default_rng(SEED)
        p0 = save(self.dir / 'w0.npz', rng.normal(0, 0.01, (14, 3)), np.zeros(3))
        manifest0 = approve(p0, self.dir / 'w0_manifest.json')
        agree0 = sum(s.classify(w, p0, manifest0)['intent'] == m.LABELS[d]
                     for d, words in enumerate(doms) for w in words)
        self.assertLess(agree0, total)  # observed 5/14


class BadWeights(Base):
    def reject(self, path):
        return s.classify('фонарик', path, self.manifest)

    def test_wrong_shape(self):
        p = save(self.dir / 'shape.npz', np.zeros((10, 3)), np.zeros(3))
        self.assertEqual(self.reject(p)['reason'], 'incompatible_weights')

    def test_nan_inf(self):
        for v in (np.nan, np.inf, -np.inf):
            W = self.W2.copy(); W[0, 0] = v
            p = save(self.dir / 'nan.npz', W, self.b2)
            self.assertEqual(self.reject(p)['reason'], 'invalid_weights')
        b = self.b2.copy(); b[1] = np.nan
        self.assertEqual(self.reject(save(self.dir / 'bnan.npz', self.W2, b))['reason'], 'invalid_weights')

    def test_schema_mismatch(self):
        p = save(self.dir / 'lab.npz', self.W2, self.b2, labels=('timer', 'volume', 'flashlight'))
        self.assertEqual(self.reject(p)['reason'], 'incompatible_schema')

    def test_missing_key_is_reject(self):
        path = self.dir / 'miss.npz'
        np.savez(path, W=self.W2, b=self.b2)
        result = self.reject(path)
        self.assertEqual(result['status'], 'REJECT')
        self.assertEqual(result['reason'], 'missing_key')
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.load_arrays(path)
        self.assertEqual(caught.exception.reason, 'missing_key')

    def test_truncated_corrupt_empty_and_missing_are_reject(self):
        raw = self.good.read_bytes()
        (self.dir / 'trunc.npz').write_bytes(raw[: len(raw) // 2])
        (self.dir / 'junk.npz').write_bytes(b'not a zip at all')
        (self.dir / 'empty.npz').write_bytes(b'')
        expected = {
            'trunc.npz': 'corrupt_archive',
            'junk.npz': 'corrupt_archive',
            'empty.npz': 'empty_file',
        }
        for name, reason in expected.items():
            with self.subTest(name=name):
                result = self.reject(self.dir / name)
                self.assertEqual(result['status'], 'REJECT')
                self.assertEqual(result['reason'], reason)
                self.assertIs(result['authorized'], False)
        absent = self.reject(self.dir / 'absent.npz')
        self.assertEqual(absent['reason'], 'missing_file')
        self.assertIs(absent['authorized'], False)

    def test_pickle_object_array_refused(self):
        p = self.dir / 'obj.npz'
        np.savez(p, W=np.array([object()] * 42, dtype=object).reshape(14, 3), b=self.b2,
                 vocabulary=np.array(m.VOCAB), labels=np.array(m.LABELS))
        result = self.reject(p)
        self.assertEqual(result['status'], 'REJECT')
        self.assertEqual(result['reason'], 'pickle_or_object_array')
        self.assertIs(result['authorized'], False)
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.load_arrays(p)
        self.assertEqual(caught.exception.reason, 'pickle_or_object_array')

    def test_text_and_integer_dtypes_rejected(self):
        text_path = save(self.dir / 'str.npz', np.full((14, 3), 'a'), self.b2)
        text_result = self.reject(text_path)
        self.assertEqual(text_result['status'], 'REJECT')
        self.assertEqual(text_result['reason'], 'invalid_dtype')
        int_path = save(self.dir / 'int.npz', np.zeros((14, 3), dtype=np.int64), np.zeros(3, dtype=np.int64))
        int_result = self.reject(int_path)
        self.assertEqual(int_result['reason'], 'invalid_dtype')
        self.assertIs(int_result['authorized'], False)

    def test_extra_key_rejected(self):
        path = save(self.dir / 'extra.npz', self.W2, self.b2, payload=np.arange(3))
        result = self.reject(path)
        self.assertEqual(result['status'], 'REJECT')
        self.assertEqual(result['reason'], 'unexpected_key')

    def test_tampered_finite_weights_rejected(self):
        # Column swap keeps a finite schema. The hash, not the finite check, catches it.
        weights = self.W2.copy(); weights[:, [0, 2]] = weights[:, [2, 0]]
        bias = self.b2.copy(); bias[[0, 2]] = bias[[2, 0]]
        swapped = save(self.dir / 'swap.npz', weights, bias)
        raw = m.LABELS[int(np.argmax(m.features('фонарик') @ weights + bias))]
        self.assertEqual(raw, 'volume')
        result = self.reject(swapped)
        self.assertEqual(result['status'], 'REJECT')
        self.assertEqual(result['reason'], 'integrity_hash_mismatch')
        self.assertIs(result['authorized'], False)


if __name__ == '__main__':
    unittest.main()
