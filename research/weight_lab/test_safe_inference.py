import unittest
import safe_inference as s

class SafeInferenceTest(unittest.TestCase):
    def test_empty_and_unknown_rejected(self):
        for text in ('', '  ', 'привет', 'музыка'):
            with self.subTest(text=text):
                self.assertEqual(s.classify(text)['status'], 'REJECT')
    def test_negations_rejected(self):
        for text in ('не включай фонарик', 'не ставь таймер', 'отмени громкость'):
            with self.subTest(text=text):
                self.assertEqual(s.classify(text)['reason'], 'negation_or_cancel')
    def test_mixed_rejected(self):
        self.assertEqual(s.classify('фонарик таймер')['reason'], 'mixed_intent')
    def test_punctuation(self):
        self.assertEqual(s.classify('фонарик!')['intent'], 'flashlight')
    def test_known_intent_never_authorized(self):
        for text in ('громкость громче', 'будильник', 'лампа'):
            with self.subTest(text=text):
                x=s.classify(text)
                self.assertEqual(x['status'], 'CANDIDATE_ONLY')
                self.assertIs(x['authorized'], False)

if __name__ == '__main__':
    unittest.main()
