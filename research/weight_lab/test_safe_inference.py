import json
import tempfile
import unittest
from pathlib import Path

import numpy as np

import acceptance
import continual_learning as m
import owner_confirmation as confirm
import safe_inference as s
import weights_integrity as wi


class SafeInferenceTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        root = Path(cls.tmp.name)
        cls.owner = confirm.create_test_trust(root / 'owner')
        rng = np.random.default_rng(m.SEED)
        weights = rng.normal(0, 0.01, (len(m.VOCAB), len(m.LABELS)))
        bias = np.zeros(len(m.LABELS))
        stage1_w, stage1_b = m.train(weights, bias, m.OLD_TRAIN, 90, m.SEED)
        trained_w, trained_b = m.train(
            stage1_w, stage1_b, m.OLD_TRAIN + m.NEW_TRAIN, 90, m.SEED + 1)
        decision = acceptance.accept_or_rollback(
            stage1_w, stage1_b, trained_w, trained_b,
            update=m.NEW_TRAIN,
            trusted=list(m.OLD_TRAIN) + list(m.CRITICAL_PROBES),
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance='owner_labelled',
            trust=cls.owner.context,
            approvals=cls.owner.sign_rows(m.NEW_TRAIN, m.LABELS),
            test_mode=True)
        decision = acceptance.seal_test_proposal(cls.owner, decision, trained_w, trained_b)
        if not decision['accepted']:
            raise AssertionError(decision['reasons'] or decision['quarantine_reasons'])
        cls.weights = root / 'continual_weights.npz'
        np.savez(
            cls.weights, W=decision['W'], b=decision['b'],
            vocabulary=np.array(m.VOCAB), labels=np.array(m.LABELS))
        document = wi.manifest_document([
            wi.describe_trusted_entry(cls.weights, 'continual_weights.npz')])
        cls.manifest = root / 'manifest.json'
        cls.manifest.write_text(json.dumps(document), encoding='utf-8')

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def classify(self, text):
        return s.classify(text, self.weights, self.manifest)

    def test_empty_and_unknown_rejected(self):
        for text in ('', '  ', 'привет', 'музыка'):
            with self.subTest(text=text):
                self.assertEqual(self.classify(text)['status'], 'REJECT')

    def test_negations_rejected(self):
        for text in ('не включай фонарик', 'не ставь таймер', 'отмени громкость'):
            with self.subTest(text=text):
                self.assertEqual(self.classify(text)['reason'], 'negation_or_cancel')

    def test_mixed_rejected(self):
        self.assertEqual(self.classify('фонарик таймер')['reason'], 'mixed_intent')

    def test_punctuation(self):
        self.assertEqual(self.classify('фонарик!')['intent'], 'flashlight')

    def test_known_intent_never_authorized(self):
        for text in ('громкость громче', 'будильник', 'лампа'):
            with self.subTest(text=text):
                result = self.classify(text)
                self.assertEqual(result['status'], 'CANDIDATE_ONLY')
                self.assertIs(result['authorized'], False)


if __name__ == '__main__':
    unittest.main()
