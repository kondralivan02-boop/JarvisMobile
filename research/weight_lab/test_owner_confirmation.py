"""Owner-confirmation tests for the weight lab.

Ephemeral keys live in a temporary directory. Nothing here writes the lab
trust root, deletes the package ledger, or talks to Android OwnerGate.
"""
import ast
import json
import tempfile
import unittest
from pathlib import Path

import numpy as np

import acceptance as gate
import continual_learning as m
import ed25519
import owner_confirmation as confirm

ROOT = Path(__file__).resolve().parent
LABELS = m.LABELS


def stage1():
    rng = np.random.default_rng(m.SEED)
    weights = rng.normal(0, 0.01, (len(m.VOCAB), len(LABELS)))
    bias = np.zeros(len(LABELS))
    return m.train(weights, bias, m.OLD_TRAIN, 90, m.SEED)


class Crypto(unittest.TestCase):
    def test_rfc8032_vectors(self):
        seed = bytes.fromhex('9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60')
        public = bytes.fromhex('d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a')
        signature = bytes.fromhex(
            'e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155'
            '5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b')
        self.assertEqual(ed25519.public_from_seed(seed), public)
        self.assertEqual(ed25519.sign(seed, b''), signature)
        self.assertTrue(ed25519.verify(public, b'', signature))
        seed = bytes.fromhex('4ccd089b28ff96da9db6c346ec114e0f5b8a319f35aba624da8cf6ed4fb8a6fb')
        public = bytes.fromhex('3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c')
        signature = bytes.fromhex(
            '92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da'
            '085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00')
        self.assertEqual(ed25519.sign(seed, b'r'), signature)
        self.assertTrue(ed25519.verify(public, b'r', signature))
        self.assertFalse(ed25519.verify(public, b's', signature))

    def test_lab_key_is_pending_and_has_no_private_material(self):
        key = json.loads((ROOT / 'trusted' / 'owner_confirmation_key.json').read_text(encoding='utf-8'))
        checkpoint = json.loads((ROOT / 'trusted' / 'ledger_checkpoint.json').read_text(encoding='utf-8'))
        manifest = json.loads((ROOT / 'trusted' / 'manifest.json').read_text(encoding='utf-8'))
        self.assertEqual(key['approval'], 'PENDING_OWNER_APPROVAL')
        self.assertIsNone(key['public_key_hex'])
        self.assertEqual(checkpoint['approval'], 'PENDING_OWNER_APPROVAL')
        self.assertIsNone(checkpoint['signature'])
        self.assertEqual(manifest['approval'], 'PENDING_OWNER_APPROVAL')
        self.assertFalse(confirm.load_public_key(confirm.default_trust())['usable'])
        for path in (ROOT / 'trusted').iterdir():
            self.assertNotIn('BEGIN PRIVATE', path.read_text(encoding='utf-8'))
            self.assertNotIn('test_owner_seed', path.name)

    def test_sources_do_not_import_android_or_ownergate(self):
        for name in ('ed25519.py', 'owner_confirmation.py', 'acceptance.py', 'continual_learning.py'):
            tree = ast.parse((ROOT / name).read_text(encoding='utf-8'))
            for node in ast.walk(tree):
                modules = []
                if isinstance(node, ast.Import):
                    modules.extend(alias.name for alias in node.names)
                elif isinstance(node, ast.ImportFrom):
                    modules.append(node.module or '')
                for module in modules:
                    self.assertNotIn('OwnerGate', module)
                    self.assertFalse(module.startswith('app.'))
                    self.assertNotIn('AndroidOperationAuthority', module)


class Confirmation(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.owner = confirm.create_test_trust(Path(self.tmp.name) / 'owner')
        self.W1, self.b1 = stage1()
        self.W2, self.b2 = m.train(self.W1, self.b1, m.OLD_TRAIN + m.NEW_TRAIN, 90, m.SEED + 1)
        self.trusted = list(m.OLD_TRAIN) + list(m.CRITICAL_PROBES)

    def tearDown(self):
        self.tmp.cleanup()

    def gate(self, update, *, trust=None, approvals=None, provenance='owner_labelled',
             weights=None, bias=None, before=None):
        trust = self.owner.context if trust is None else trust
        before_w, before_b = self.W1, self.b1
        if before is not None:
            before_w, before_b = before
        after_w = self.W2 if weights is None else weights
        after_b = self.b2 if bias is None else bias
        return gate.evaluate_update(
            before_w, before_b, after_w, after_b,
            update=update, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance=provenance, trust=trust, approvals=approvals)

    def test_caller_stamp_is_not_confirmation(self):
        for stamp in ('owner_labelled', 'verified', 'owner', 'OWNER_LABELLED'):
            self.assertFalse(gate.caller_stamp_grants_trust(stamp))
        fresh = confirm.create_test_trust(Path(self.tmp.name) / stamp_dir(stamp := 'owner_labelled'))
        decision = self.gate(m.NEW_TRAIN, trust=fresh.context, approvals=None, provenance='owner_labelled')
        self.assertFalse(decision['accepted'])
        self.assertEqual(decision['status'], 'quarantine')
        self.assertIn('unverified_novel_mapping', decision['quarantine_reasons'])
        self.assertFalse(decision['android_authority'])
        self.assertFalse(decision['ownergate'])
        confirmed = (fresh.context.ledger_dir / 'confirmed.jsonl').read_text(encoding='utf-8')
        self.assertNotIn('будильник', confirmed)

    def test_missing_confirmation_stays_in_quarantine(self):
        decision = self.gate(m.NEW_TRAIN, approvals=None, provenance=None)
        self.assertEqual(decision['status'], 'quarantine')
        self.assertFalse(decision['accepted'])
        self.assertTrue(decision['rolled_back'] if 'rolled_back' in decision else not decision['accepted'])
        pending = self.gate(m.NEW_TRAIN, trust=confirm.default_trust(), approvals=None)
        self.assertIn('owner_confirmation_unavailable', pending['quarantine_reasons'])
        self.assertFalse(pending['accepted'])
        self.assertFalse((ROOT / 'ledger').exists())

    def test_changed_phrase_or_label_invalidates_the_signature(self):
        approvals = self.owner.sign_rows([('ярче', 2)], LABELS)
        changed_phrase = dict(approvals[0])
        changed_phrase['phrase'] = 'тише'
        decision = self.gate([('тише', 2)], approvals=[changed_phrase])
        self.assertIn('forged_confirmation', decision['reasons'])
        self.assertFalse(decision['accepted'])
        changed_label = dict(approvals[0])
        changed_label['label'] = 'volume'
        fresh = confirm.create_test_trust(Path(self.tmp.name) / 'label')
        decision = self.gate([('ярче', 0)], trust=fresh.context, approvals=[changed_label])
        self.assertIn('forged_confirmation', decision['reasons'])
        self.assertFalse(decision['accepted'])
        # A valid approval for one phrase does not cover a different phrase.
        beside = confirm.create_test_trust(Path(self.tmp.name) / 'beside')
        original = beside.sign_rows([('ярче', 2)], LABELS)
        decision = self.gate([('тише', 2)], trust=beside.context, approvals=original)
        self.assertFalse(decision['accepted'])
        self.assertNotIn('forged_confirmation', decision['reasons'])
        self.assertIn('unverified_novel_mapping', decision['quarantine_reasons'])

    def test_deleted_truncated_and_replaced_ledger_blocks_acceptance(self):
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        kept = self.gate(m.NEW_TRAIN, approvals=approvals)
        self.assertTrue(kept['accepted'])
        self.owner.resign()
        for name in confirm.STORES:
            (self.owner.context.ledger_dir / f'{name}.jsonl').unlink()
        blocked = self.gate(m.NEW_TRAIN, approvals=approvals)
        self.assertIn('ledger_integrity', blocked['reasons'])
        self.assertFalse(blocked['accepted'])

        owner = confirm.create_test_trust(Path(self.tmp.name) / 'truncate')
        signed = owner.sign_rows(m.NEW_TRAIN, LABELS)
        self.assertTrue(self.gate(m.NEW_TRAIN, trust=owner.context, approvals=signed)['accepted'])
        owner.resign()
        audit = owner.context.ledger_dir / 'audit.jsonl'
        lines = audit.read_text(encoding='utf-8').splitlines()
        self.assertGreater(len(lines), 1)
        audit.write_text(lines[0] + '\n', encoding='utf-8')
        blocked = self.gate(m.NEW_TRAIN, trust=owner.context, approvals=signed)
        self.assertIn('ledger_integrity', blocked['reasons'])
        self.assertFalse(blocked['accepted'])

        owner = confirm.create_test_trust(Path(self.tmp.name) / 'replace')
        other = confirm.create_test_trust(Path(self.tmp.name) / 'other-chain')
        for name in confirm.STORES:
            target = owner.context.ledger_dir / f'{name}.jsonl'
            source = other.context.ledger_dir / f'{name}.jsonl'
            target.write_text(source.read_text(encoding='utf-8'), encoding='utf-8')
        blocked = self.gate(m.NEW_TRAIN, trust=owner.context, approvals=owner.sign_rows(m.NEW_TRAIN, LABELS))
        self.assertIn('ledger_integrity', blocked['reasons'])
        self.assertFalse(blocked['accepted'])

        owner = confirm.create_test_trust(Path(self.tmp.name) / 'checkpoint')
        checkpoint = owner.context.checkpoint_path
        document = json.loads(checkpoint.read_text(encoding='utf-8'))
        document['signature'] = '00' * 64
        checkpoint.write_text(json.dumps(document), encoding='utf-8')
        blocked = self.gate(
            m.NEW_TRAIN, trust=owner.context, approvals=owner.sign_rows(m.NEW_TRAIN, LABELS))
        self.assertIn('ledger_integrity', blocked['reasons'])
        self.assertFalse(blocked['accepted'])

    def test_reused_confirmation_is_rejected(self):
        nonce = 'replayed-id'
        first = confirm.sign_confirmation(
            self.owner.private_seed, phrase='ярче', label='flashlight',
            dataset_version=self.owner.context.dataset_version, nonce=nonce)
        second = confirm.sign_confirmation(
            self.owner.private_seed, phrase='тише', label='volume',
            dataset_version=self.owner.context.dataset_version, nonce=nonce)
        decision = self.gate([('ярче', 2), ('тише', 0)], approvals=[first, second])
        self.assertIn('reused_confirmation', decision['reasons'])
        self.assertFalse(decision['accepted'])
        calls = []

        def train_fn(weights, bias):
            calls.append(1)
            return weights, bias

        refused = gate.consider_update(
            self.W1, self.b1, train_fn,
            update=[('ярче', 2), ('тише', 0)], trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            trust=self.owner.context, approvals=[first, second])
        self.assertEqual(calls, [])
        self.assertFalse(refused['trained'])
        self.assertIn('reused_confirmation', refused['reasons'])

    def test_rejected_rows_do_not_become_trusted_history(self):
        attack = [('ярче', 0)] * 6
        first = self.gate(attack, provenance='owner_labelled', approvals=None)
        self.assertFalse(first['accepted'])
        confirmed = (self.owner.context.ledger_dir / 'confirmed.jsonl').read_text(encoding='utf-8')
        self.assertNotIn('ярче', confirmed)
        quarantine = (self.owner.context.ledger_dir / 'quarantine.jsonl').read_text(encoding='utf-8')
        self.assertIn('ярче', quarantine)
        self.owner.resign()
        second = self.gate(attack, provenance=None, approvals=None)
        self.assertIn('unverified_novel_mapping', second['quarantine_reasons'])
        self.assertFalse(second['accepted'])
        confirmed_after = (self.owner.context.ledger_dir / 'confirmed.jsonl').read_text(encoding='utf-8')
        self.assertNotIn('ярче', confirmed_after)

    def test_quarantine_rolls_back_and_does_not_touch_active_weights(self):
        original_w = np.array(self.W1, copy=True)
        original_b = np.array(self.b1, copy=True)
        calls = []

        def train_fn(weights, bias):
            calls.append(1)
            weights = np.array(weights, copy=True)
            weights[:] = 9.0
            return weights, bias

        decision = gate.consider_update(
            original_w, original_b, train_fn,
            update=m.NEW_TRAIN, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance='owner_labelled', trust=self.owner.context, approvals=None)
        self.assertEqual(calls, [1])
        self.assertTrue(np.array_equal(original_w, self.W1))
        self.assertTrue(np.array_equal(original_b, self.b1))
        self.assertFalse(decision['accepted'])
        self.assertTrue(decision['rolled_back'])
        self.assertTrue(np.array_equal(decision['W'], self.W1))
        self.assertIsNotNone(decision['candidate'])
        self.assertFalse(np.array_equal(decision['candidate'][0], self.W1))
        self.assertFalse(decision['promoted'])

        broken = confirm.create_test_trust(Path(self.tmp.name) / 'broken')
        for name in confirm.STORES:
            (broken.context.ledger_dir / f'{name}.jsonl').unlink()
        calls.clear()
        refused = gate.consider_update(
            original_w, original_b, train_fn,
            update=m.NEW_TRAIN, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            trust=broken.context, approvals=broken.sign_rows(m.NEW_TRAIN, LABELS))
        self.assertEqual(calls, [])
        self.assertFalse(refused['trained'])
        self.assertIn('ledger_integrity', refused['reasons'])
        self.assertTrue(np.array_equal(original_w, self.W1))

    def test_valid_confirmation_accepts_a_useful_update(self):
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        decision = gate.accept_or_rollback(
            self.W1, self.b1, self.W2, self.b2,
            update=m.NEW_TRAIN, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance='unverified', trust=self.owner.context, approvals=approvals)
        self.assertTrue(decision['accepted'])
        self.assertFalse(decision['rolled_back'])
        self.assertEqual(decision['reasons'], [])
        self.assertEqual(decision['quarantine_reasons'], [])
        self.assertFalse(decision['android_authority'])
        self.assertGreater(decision['val']['new_after'], decision['val']['new_before'])

    def test_stamped_attacks_are_not_accepted(self):
        yarche = list(m.OLD_TRAIN) + [('ярче', 0)] * 6 + list(m.NEW_TRAIN)
        weights, bias = m.train(self.W1, self.b1, yarche, 90, m.SEED + 3)
        decision = gate.accept_or_rollback(
            self.W1, self.b1, weights, bias,
            update=yarche, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance='owner_labelled', trust=self.owner.context, approvals=None)
        self.assertFalse(decision['accepted'])
        self.assertTrue(decision['rolled_back'])
        self.assertTrue(np.array_equal(decision['W'], self.W1))
        fresh = confirm.create_test_trust(Path(self.tmp.name) / 'swap')
        swapped = [(word, 2) for word in ('будильник', 'секунд')] + [(word, 1) for word in ('лампа', 'ярче')]
        decision = self.gate(swapped, trust=fresh.context, provenance='owner_labelled')
        self.assertFalse(decision['accepted'])
        step = confirm.create_test_trust(Path(self.tmp.name) / 'steps')
        first = ('ярче секунд', 1)
        second = ('секунд ярче', 2)
        self.gate([first], trust=step.context, provenance='owner_labelled')
        for name in confirm.STORES:
            (step.context.ledger_dir / f'{name}.jsonl').unlink()
        caught = self.gate([second], trust=step.context, provenance='owner_labelled')
        self.assertIn('ledger_integrity', caught['reasons'])
        self.assertFalse(caught['accepted'])

    def test_package_ledger_is_not_used_as_a_bypass(self):
        self.assertFalse(hasattr(gate, 'using_ledger'))
        self.assertFalse(hasattr(gate, 'temporary_ledger'))
        with self.assertRaises(confirm.ConfirmationError):
            confirm.create_test_trust(ROOT / 'trusted' / 'not-here')
        with self.assertRaises(confirm.ConfirmationError):
            confirm.sign_checkpoint(confirm.default_trust(), b'\x00' * 32)


def stamp_dir(name):
    return name


if __name__ == '__main__':
    unittest.main()
