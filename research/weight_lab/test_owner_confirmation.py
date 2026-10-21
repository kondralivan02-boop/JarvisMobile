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
import weights_integrity as wi

ROOT = Path(__file__).resolve().parent
LABELS = m.LABELS


def stage1():
    rng = np.random.default_rng(m.SEED)
    weights = rng.normal(0, 0.01, (len(m.VOCAB), len(LABELS)))
    bias = np.zeros(len(LABELS))
    return m.train(weights, bias, m.OLD_TRAIN, 90, m.SEED)


class Crypto(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()

    def tearDown(self):
        self.tmp.cleanup()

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

    def test_small_order_and_noncanonical_points_are_rejected(self):
        identity = bytes([1] + [0] * 31)
        self.assertFalse(ed25519.public_key_ok(identity))
        forged = identity + bytes(32)
        self.assertFalse(ed25519.verify(identity, b'forge', forged))
        noncanonical = bytearray(identity)
        noncanonical[31] = 0x80
        self.assertIsNone(ed25519._decode_point(bytes(noncanonical)))
        self.assertFalse(ed25519.verify(bytes(noncanonical), b'forge', forged))
        # y = -1 is the other x=0 point. The sign bit must stay clear.
        y = (ed25519._P - 1).to_bytes(32, 'little')
        self.assertEqual(y[31] & 0x80, 0)
        twisted = bytearray(y)
        twisted[31] |= 0x80
        self.assertIsNone(ed25519._decode_point(bytes(twisted)))
        document = {
            'schema_version': 1,
            'purpose': confirm.PURPOSE_KEY,
            'not_android_ownergate': True,
            'approval': 'APPROVED',
            'algorithm': 'Ed25519',
            'public_key_hex': identity.hex(),
            'test_only': True,
        }
        path = Path(self.tmp.name) / 'small-key.json' if hasattr(self, 'tmp') else Path(tempfile.mkdtemp()) / 'small-key.json'
        path.write_text(json.dumps(document), encoding='utf-8')
        context = confirm.TrustContext(path.parent, path, path, confirm.DATASET_VERSION)
        loaded = confirm.load_public_key(context)
        self.assertFalse(loaded['usable'])
        self.assertEqual(loaded['reason'], 'small_order_public_key')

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
        training = (
            'acceptance.py', 'continual_learning.py', 'experiment.py',
            'eval_gates.py', 'cl_experiment.py', 'safe_inference.py',
        )
        for name in ('ed25519.py', 'owner_confirmation.py', 'owner_tool.py', *training):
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
                    if name in training:
                        self.assertNotEqual(module, 'owner_tool')
        self.assertEqual(
            confirm.rejection_for_main_key({'test_only': True, 'reason': None}),
            'test_key_rejected')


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
        package = confirm.default_trust()
        on_main_path = Path(trust.key_path).resolve() == package.key_path.resolve()
        return gate.evaluate_update(
            before_w, before_b, after_w, after_b,
            update=update, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            provenance=provenance, trust=trust, approvals=approvals,
            test_mode=not on_main_path)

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
        ledger = ROOT / 'ledger'
        existed = ledger.exists()
        before = {
            path.name: path.read_bytes()
            for path in ledger.iterdir()
        } if existed else {}
        self.assertEqual(ledger.exists(), existed)
        if existed:
            after = {path.name: path.read_bytes() for path in ledger.iterdir()}
            self.assertEqual(before, after)
        else:
            self.assertFalse(ledger.exists())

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
        proposal = self.gate(m.NEW_TRAIN, approvals=approvals)
        self.assertEqual(proposal['status'], 'awaiting_owner_activation')
        self.assertFalse(proposal['accepted'])
        kept = gate.seal_test_proposal(self.owner, proposal, self.W2, self.b2)
        self.assertTrue(kept['sandbox_accepted'])
        self.assertFalse(kept['promoted'])
        self.assertTrue(kept['test_only'])
        self.assertEqual(len(kept['key_fingerprint']), 64)
        for name in confirm.STORES:
            (self.owner.context.ledger_dir / f'{name}.jsonl').unlink()
        blocked = self.gate(m.NEW_TRAIN, approvals=approvals)
        self.assertIn('ledger_integrity', blocked['reasons'])
        self.assertFalse(blocked['accepted'])

        owner = confirm.create_test_trust(Path(self.tmp.name) / 'truncate')
        signed = owner.sign_rows(m.NEW_TRAIN, LABELS)
        proposal = self.gate(m.NEW_TRAIN, trust=owner.context, approvals=signed)
        sealed = gate.seal_test_proposal(owner, proposal, self.W2, self.b2)
        self.assertTrue(sealed['sandbox_accepted'])
        self.assertFalse(sealed['promoted'])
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
            trust=self.owner.context, approvals=[first, second], test_mode=True)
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
            provenance='owner_labelled', trust=self.owner.context, approvals=None,
            test_mode=True)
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
            trust=broken.context, approvals=broken.sign_rows(m.NEW_TRAIN, LABELS),
            test_mode=True)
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
            provenance='unverified', trust=self.owner.context, approvals=approvals,
            test_mode=True)
        decision = gate.seal_test_proposal(self.owner, decision, self.W2, self.b2)
        self.assertTrue(decision['test_only'])
        self.assertFalse(decision['promoted'])
        self.assertEqual(len(decision['key_fingerprint']), 64)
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
            provenance='owner_labelled', trust=self.owner.context, approvals=None,
            test_mode=True)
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

    def test_truncating_the_unsigned_tail_does_not_accept(self):
        """Bypass A: accept-then-truncate must not authorize the next update."""
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        accepted = 0
        for _ in range(3):
            decision = self.gate(m.NEW_TRAIN, approvals=approvals)
            if decision['accepted'] or decision['promoted'] or decision.get('sandbox_accepted'):
                accepted += 1
            checkpoint = json.loads(self.owner.context.checkpoint_path.read_text(encoding='utf-8'))
            for name in confirm.STORES:
                path = self.owner.context.ledger_dir / f'{name}.jsonl'
                lines = path.read_text(encoding='utf-8').splitlines()
                keep = checkpoint['stores'][name]['length']
                path.write_text('\n'.join(lines[:keep]) + '\n', encoding='utf-8')
        self.assertEqual(accepted, 0)
        proposal = self.gate(m.NEW_TRAIN, approvals=approvals)
        sealed = gate.seal_test_proposal(self.owner, proposal, self.W2, self.b2)
        self.assertTrue(sealed['sandbox_accepted'])
        binding_before = self.owner.context.binding_path.read_bytes()
        checkpoint = json.loads(self.owner.context.checkpoint_path.read_text(encoding='utf-8'))
        audit = self.owner.context.ledger_dir / 'audit.jsonl'
        lines = audit.read_text(encoding='utf-8').splitlines()
        self.assertGreater(checkpoint['stores']['audit']['length'], 1)
        audit.write_text(lines[0] + '\n', encoding='utf-8')
        blocked = self.gate(m.NEW_TRAIN, approvals=approvals)
        self.assertFalse(blocked['accepted'])
        self.assertIn('ledger_integrity', blocked['reasons'])
        self.assertEqual(self.owner.context.binding_path.read_bytes(), binding_before)

    def test_restoring_an_old_checkpoint_is_rollback(self):
        """Bypass B: an older owner signature plus a shorter ledger is not current."""
        old_checkpoint = self.owner.context.checkpoint_path.read_bytes()
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        proposal = self.gate(m.NEW_TRAIN, approvals=approvals)
        sealed = gate.seal_test_proposal(self.owner, proposal, self.W2, self.b2)
        self.assertTrue(sealed['sandbox_accepted'])
        self.assertGreater(json.loads(self.owner.context.binding_path.read_text(encoding='utf-8'))['sequence'], 0)
        confirmed = (self.owner.context.ledger_dir / 'confirmed.jsonl').read_text(encoding='utf-8')
        self.assertIn('будильник', confirmed)
        self.owner.context.checkpoint_path.write_bytes(old_checkpoint)
        for name in confirm.STORES:
            path = self.owner.context.ledger_dir / f'{name}.jsonl'
            path.write_text(path.read_text(encoding='utf-8').splitlines()[0] + '\n', encoding='utf-8')
        blocked = self.gate(m.NEW_TRAIN, approvals=approvals)
        self.assertFalse(blocked['accepted'])
        self.assertFalse(blocked['promoted'])
        self.assertIn('checkpoint_rollback', blocked['reasons'])
        self.assertIn('ledger_integrity', blocked['reasons'])
        binding = json.loads(self.owner.context.binding_path.read_text(encoding='utf-8'))
        self.assertGreater(binding['sequence'], 0)

    def test_main_path_rejects_a_test_key_and_foreign_trust(self):
        """Bypass C: trust= and test_only are not the package anchor."""
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        foreign = gate.consider_update(
            self.W1, self.b1, lambda weights, bias: (self.W2, self.b2),
            update=m.NEW_TRAIN, trusted=self.trusted,
            val_old=m.OLD_VAL, val_new=m.NEW_VAL,
            probes=m.CRITICAL_PROBES, feature_fn=m.features,
            trust=self.owner.context, approvals=approvals)
        self.assertFalse(foreign['accepted'])
        self.assertFalse(foreign['promoted'])
        self.assertFalse(foreign['trained'])
        self.assertIn('foreign_trust', foreign['reasons'])
        self.assertNotEqual(foreign['trust_origin'], 'test')
        planted = Path(self.tmp.name) / 'planted-trust'
        planted.mkdir()
        key = json.loads(self.owner.context.key_path.read_text(encoding='utf-8'))
        key_path = planted / 'owner_confirmation_key.json'
        key_path.write_text(json.dumps(key), encoding='utf-8')
        context = confirm.TrustContext(planted, key_path, planted / 'ledger_checkpoint.json')
        loaded = confirm.load_public_key(context)
        self.assertTrue(loaded['test_only'])
        opened = confirm.open_trust(None, test_mode=False)
        self.assertFalse(opened['test_only'])
        package_key = {
            'schema_version': 1,
            'purpose': confirm.PURPOSE_KEY,
            'not_android_ownergate': True,
            'approval': 'APPROVED',
            'algorithm': 'Ed25519',
            'public_key_hex': key['public_key_hex'],
            'test_only': True,
        }
        judged = confirm.load_public_key(confirm.TrustContext(
            planted, key_path, planted / 'checkpoint.json'))
        self.assertTrue(judged['test_only'])
        self.assertFalse(confirm.open_trust(context, test_mode=False)['ok'])
        self.assertEqual(confirm.open_trust(context, test_mode=False)['reason'], 'foreign_trust')
        key_path.write_text(json.dumps(package_key), encoding='utf-8')
        as_package = confirm.load_public_key(confirm.TrustContext(
            confirm.default_trust().ledger_dir, key_path, confirm.default_trust().checkpoint_path))
        self.assertTrue(as_package['test_only'])
        self.assertFalse(as_package['usable'] and not as_package['test_only'])
        main = confirm.open_trust(None, test_mode=False)
        self.assertNotEqual(main['reason'], None)
        self.assertFalse(main['usable'])
        self.assertEqual(
            confirm.rejection_for_main_key({'test_only': True, 'reason': None, 'usable': True}),
            'test_key_rejected')
        import subprocess
        import sys
        outside = Path(self.tmp.name) / 'owner-key-outside'
        run = subprocess.run(
            [sys.executable, str(ROOT / 'owner_tool.py'), 'keygen', '--out', str(outside)],
            cwd=self.tmp.name, capture_output=True, text=True, check=False)
        self.assertEqual(run.returncode, 0, run.stderr)
        self.assertTrue((outside / 'owner_seed.hex').is_file())
        self.assertFalse((ROOT / 'owner_seed.hex').exists())
        refused = subprocess.run(
            [sys.executable, str(ROOT / 'owner_tool.py'), 'keygen', '--out', str(ROOT / 'trusted' / 'nope')],
            cwd=str(ROOT), capture_output=True, text=True, check=False)
        self.assertNotEqual(refused.returncode, 0)
        self.assertFalse((ROOT / 'trusted' / 'nope').exists())

    def test_loaded_weights_must_match_the_active_binding(self):
        """Bypass: a manifest hit is not the signed weight digest."""
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        proposal = self.gate(m.NEW_TRAIN, approvals=approvals)
        sealed = gate.seal_test_proposal(self.owner, proposal, self.W2, self.b2)
        self.assertTrue(sealed['sandbox_accepted'])
        bound = proposal['weight_digest']
        directory = Path(self.tmp.name) / 'weights'
        directory.mkdir()
        good = directory / 'good.npz'
        bad = directory / 'bad.npz'
        np.savez(good, W=self.W2, b=self.b2, vocabulary=np.array(m.VOCAB), labels=np.array(LABELS))
        np.savez(bad, W=self.W1, b=self.b1, vocabulary=np.array(m.VOCAB), labels=np.array(LABELS))
        manifest = directory / 'manifest.json'
        manifest.write_text(json.dumps(wi.manifest_document([
            wi.describe_trusted_entry(good),
            wi.describe_trusted_entry(bad),
        ])), encoding='utf-8')
        checkpoint_dir = directory / 'ckpt'
        try:
            wi.record_verified_checkpoint(
                good, checkpoint_dir, manifest, trust=self.owner.context)
            wi.load_verified(bad, manifest, trust=self.owner.context)
        except TypeError:
            self.fail('load_verified ignored the active weight binding')
        except wi.WeightsIntegrityError as exc:
            self.assertEqual(exc.reason, 'weight_binding_mismatch')
        else:
            self.fail('mismatched weights loaded under an active binding')
        target = directory / 'active.npz'
        target.write_bytes(bad.read_bytes())
        inspected = wi.inspect_weights(
            target, manifest, trust=self.owner.context,
            rollback_checkpoint_dir=checkpoint_dir, rollback_target=target)
        self.assertFalse(inspected['ok'])
        self.assertEqual(inspected['reason'], 'weight_binding_mismatch')
        self.assertTrue(inspected['rolled_back'])
        self.assertEqual(target.read_bytes(), good.read_bytes())
        pending = wi.verify_weight_binding(self.W1, self.b1)
        self.assertEqual(pending['status'], 'pending')
        self.assertFalse(pending['enforced'])

    def test_activation_rejects_a_digest_from_a_truncated_proposal(self):
        """The signed hash must be the proposal that remains in the ledger."""
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        first = self.gate(m.NEW_TRAIN, approvals=approvals)
        other_w = np.array(self.W1, copy=True)
        other_w[0, 0] += 0.5
        checkpoint = json.loads(self.owner.context.checkpoint_path.read_text(encoding='utf-8'))
        for name in confirm.STORES:
            path = self.owner.context.ledger_dir / f'{name}.jsonl'
            lines = path.read_text(encoding='utf-8').splitlines()
            path.write_text('\n'.join(lines[:checkpoint['stores'][name]['length']]) + '\n', encoding='utf-8')
        second = self.gate(m.NEW_TRAIN, approvals=approvals, weights=other_w, bias=self.b2)
        self.assertNotEqual(first['weight_digest'], second['weight_digest'])
        with self.assertRaises(confirm.ConfirmationError) as caught:
            self.owner.activate(first['weight_digest'])
        self.assertEqual(caught.exception.reason, 'activation_refused')
        sealed = gate.seal_test_proposal(self.owner, second, other_w, self.b2)
        self.assertTrue(sealed['sandbox_accepted'])
        self.assertEqual(sealed['checkpoint_hash'][:64], sealed['checkpoint_hash'])

    def test_replaying_an_old_activation_without_truncation_is_refused(self):
        """Old checkpoint and binding, full ledger: a later activation stays visible."""
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        first = self.gate(m.NEW_TRAIN, approvals=approvals)
        gate.seal_test_proposal(self.owner, first, self.W2, self.b2)
        older_checkpoint = self.owner.context.checkpoint_path.read_bytes()
        older_binding = self.owner.context.binding_path.read_bytes()
        nudged = np.array(self.W2, copy=True)
        nudged[0, 0] += 1e-8
        second = self.gate(m.NEW_TRAIN, approvals=approvals, weights=nudged, bias=self.b2)
        self.assertEqual(second['status'], 'awaiting_owner_activation', second.get('reasons'))
        gate.seal_test_proposal(self.owner, second, nudged, self.b2)
        self.owner.context.checkpoint_path.write_bytes(older_checkpoint)
        self.owner.context.binding_path.write_bytes(older_binding)
        with self.assertRaises(confirm.ConfirmationError) as caught:
            self.owner.activate(second['weight_digest'])
        self.assertEqual(caught.exception.reason, 'activation_replay')
        view = confirm.inspect_ledger(self.owner.context)
        self.assertFalse(view.intact)
        self.assertEqual(view.reason, 'activation_replay')

    def test_two_signed_checkpoints_with_one_sequence_are_a_fork(self):
        """A fork is blocked when both checkpoint records are in the history."""
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        proposal = self.gate(m.NEW_TRAIN, approvals=approvals)
        gate.seal_test_proposal(self.owner, proposal, self.W2, self.b2)
        history = self.owner.context.ledger_dir / 'checkpoint_history.jsonl'
        lines = history.read_text(encoding='utf-8').splitlines()
        last = json.loads(lines[-1])
        forged_hash = 'ab' * 32
        unsigned = {
            'checkpoint_hash': forged_hash,
            'decision_status': last['decision_status'],
            'prev_checkpoint_hash': last['prev_checkpoint_hash'],
            'prev_hash': last['record_hash'],
            'sequence': last['sequence'],
            'weights_sha256': last['weights_sha256'],
        }
        unsigned['record_hash'] = confirm._record_hash(unsigned)
        history.write_text(
            history.read_text(encoding='utf-8') + json.dumps(unsigned, sort_keys=True) + '\n',
            encoding='utf-8')
        view = confirm.inspect_ledger(self.owner.context)
        self.assertFalse(view.intact)
        self.assertEqual(view.reason, 'checkpoint_fork')
        self.assertFalse(confirm.external_anchor_status()['enabled'])

    def test_owner_tool_refuses_a_sequence_it_already_signed(self):
        """The floor file sits beside the private key, outside the repository."""
        import subprocess
        import sys
        outside = Path(self.tmp.name) / 'owner-floor'
        keygen = subprocess.run(
            [sys.executable, str(ROOT / 'owner_tool.py'), 'keygen', '--out', str(outside)],
            cwd=self.tmp.name, capture_output=True, text=True, check=False)
        self.assertEqual(keygen.returncode, 0, keygen.stderr)
        work = Path(self.tmp.name) / 'work'
        genesis = subprocess.run(
            [sys.executable, str(ROOT / 'owner_tool.py'), 'sign-genesis',
             '--seed', str(outside / 'owner_seed.hex'), '--out', str(work)],
            cwd=self.tmp.name, capture_output=True, text=True, check=False)
        self.assertEqual(genesis.returncode, 0, genesis.stderr)
        saved_checkpoint = (work / 'ledger_checkpoint.json').read_bytes()
        saved_binding = (work / 'weight_binding.json').read_bytes()
        saved_ledger = {
            name: (work / 'ledger' / f'{name}.jsonl').read_bytes()
            for name in confirm.STORES
        }
        history_path = work / 'ledger' / 'checkpoint_history.jsonl'
        saved_history = history_path.read_bytes() if history_path.is_file() else None
        context = confirm.TrustContext(
            work / 'ledger', work / 'owner_confirmation_key.json',
            work / 'ledger_checkpoint.json', confirm.DATASET_VERSION,
            work / 'weight_binding.json')
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        digest = gate.weights_digest(self.W2, self.b2)
        metrics = {'old_before': 1, 'old_after': 1, 'new_before': 0, 'new_after': 2}

        def append_proposal():
            kwargs = {
                'status': 'awaiting_owner_activation',
                'rows': list(m.NEW_TRAIN),
                'approvals': approvals,
                'reasons': [],
                'quarantine_reasons': [],
                'caller_provenance': ['owner_labelled'] * len(m.NEW_TRAIN),
            }
            import inspect
            params = inspect.signature(confirm.append_decision).parameters
            if 'weight_digest' in params:
                kwargs['weight_digest'] = digest
                kwargs['gate'] = metrics
            confirm.append_decision(context, **kwargs)

        append_proposal()
        first = subprocess.run(
            [sys.executable, str(ROOT / 'owner_tool.py'), 'sign-activation',
             '--seed', str(outside / 'owner_seed.hex'), '--work', str(work),
             '--weights-sha256', digest],
            cwd=self.tmp.name, capture_output=True, text=True, check=False)
        self.assertEqual(first.returncode, 0, first.stderr + first.stdout)
        self.assertIn(digest, first.stdout)
        self.assertIn('old_before', first.stdout)
        (work / 'ledger_checkpoint.json').write_bytes(saved_checkpoint)
        (work / 'weight_binding.json').write_bytes(saved_binding)
        for name, payload in saved_ledger.items():
            (work / 'ledger' / f'{name}.jsonl').write_bytes(payload)
        if saved_history is None:
            history_path.unlink(missing_ok=True)
        else:
            history_path.write_bytes(saved_history)
        append_proposal()
        second = subprocess.run(
            [sys.executable, str(ROOT / 'owner_tool.py'), 'sign-activation',
             '--seed', str(outside / 'owner_seed.hex'), '--work', str(work),
             '--weights-sha256', digest],
            cwd=self.tmp.name, capture_output=True, text=True, check=False)
        self.assertNotEqual(second.returncode, 0, second.stdout)
        self.assertFalse((ROOT / 'owner_signed_sequence.json').exists())
        self.assertTrue((outside / 'owner_signed_sequence.json').is_file())

    def _pending_key(self):
        document = json.loads(self.owner.context.key_path.read_text(encoding='utf-8'))
        document['approval'] = 'PENDING_OWNER_APPROVAL'
        document['public_key_hex'] = None
        self.owner.context.key_path.write_text(json.dumps(document), encoding='utf-8')

    def _unbound_manifest(self):
        directory = Path(self.tmp.name) / 'unbound'
        directory.mkdir(exist_ok=True)
        path = directory / 'unbound.npz'
        np.savez(path, W=self.W1, b=self.b1, vocabulary=np.array(m.VOCAB), labels=np.array(LABELS))
        manifest = directory / 'manifest.json'
        manifest.write_text(json.dumps(wi.manifest_document([
            wi.describe_trusted_entry(path),
        ])), encoding='utf-8')
        return path, manifest

    def _activate_bound(self):
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        proposal = self.gate(m.NEW_TRAIN, approvals=approvals)
        sealed = gate.seal_test_proposal(self.owner, proposal, self.W2, self.b2)
        self.assertTrue(sealed['sandbox_accepted'], sealed.get('reasons'))
        return proposal

    def _assert_downgrade(self, weights_path, manifest):
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.load_verified(weights_path, manifest, trust=self.owner.context)
        self.assertEqual(caught.exception.reason, 'trust_downgrade')
        with self.assertRaises(wi.WeightsIntegrityError) as enforced:
            wi.enforce_loaded_weights(self.W1, self.b1, trust=self.owner.context)
        self.assertEqual(enforced.exception.reason, 'trust_downgrade')

    def test_one_file_cannot_downgrade_an_active_binding(self):
        """A pending, missing, or broken key must not skip a signed binding."""
        self._activate_bound()
        snapshot = {
            'key': self.owner.context.key_path.read_bytes(),
            'binding': self.owner.context.binding_path.read_bytes(),
            'checkpoint': self.owner.context.checkpoint_path.read_bytes(),
        }
        weights_path, manifest = self._unbound_manifest()

        def restore():
            self.owner.context.key_path.write_bytes(snapshot['key'])
            self.owner.context.binding_path.write_bytes(snapshot['binding'])
            self.owner.context.checkpoint_path.write_bytes(snapshot['checkpoint'])

        self._pending_key()
        self._assert_downgrade(weights_path, manifest)
        restore()
        self.owner.context.key_path.unlink()
        self._assert_downgrade(weights_path, manifest)
        restore()
        self.owner.context.key_path.write_text('{not json', encoding='utf-8')
        self._assert_downgrade(weights_path, manifest)
        restore()
        self._pending_key()
        self.owner.context.binding_path.unlink()
        self._assert_downgrade(weights_path, manifest)
        restore()
        self._pending_key()
        self.owner.context.binding_path.write_text('{not json', encoding='utf-8')
        self._assert_downgrade(weights_path, manifest)
        restore()
        self._pending_key()
        self.owner.context.checkpoint_path.write_text('{not json', encoding='utf-8')
        self._assert_downgrade(weights_path, manifest)

    def test_signed_genesis_is_not_downgraded_by_a_pending_key(self):
        """Sequence 0 still counts once a signature is present."""
        weights_path, manifest = self._unbound_manifest()
        self._pending_key()
        self._assert_downgrade(weights_path, manifest)

    def test_garbage_history_on_a_pending_binding_stays_pending(self):
        """An unreadable history file alone does not fail the lab path."""
        directory = Path(self.tmp.name) / 'pending-lab'
        directory.mkdir()
        for name in ('owner_confirmation_key.json', 'ledger_checkpoint.json', 'weight_binding.json'):
            (directory / name).write_bytes((ROOT / 'trusted' / name).read_bytes())
        ledger = directory / 'ledger'
        ledger.mkdir()
        (ledger / 'checkpoint_history.jsonl').write_text('this is not json\n', encoding='utf-8')
        context = confirm.TrustContext(
            ledger, directory / 'owner_confirmation_key.json',
            directory / 'ledger_checkpoint.json', confirm.DATASET_VERSION,
            directory / 'weight_binding.json')
        pending = wi.verify_weight_binding(self.W1, self.b1, trust=context)
        self.assertEqual(pending['status'], 'pending')
        self.assertFalse(pending['enforced'])

    def test_erasing_a_middle_checkpoint_and_repairing_the_chain_is_refused(self):
        """Signed prev links must stay continuous. An unsigned repair is not enough."""
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        first = self.gate(m.NEW_TRAIN, approvals=approvals)
        gate.seal_test_proposal(self.owner, first, self.W2, self.b2)
        nudged = np.array(self.W2, copy=True)
        nudged[0, 0] += 1e-8
        second = self.gate(m.NEW_TRAIN, approvals=approvals, weights=nudged, bias=self.b2)
        self.assertEqual(second['status'], 'awaiting_owner_activation', second.get('reasons'))
        gate.seal_test_proposal(self.owner, second, nudged, self.b2)
        history = self.owner.context.ledger_dir / 'checkpoint_history.jsonl'
        lines = [json.loads(line) for line in history.read_text(encoding='utf-8').splitlines()]
        self.assertGreaterEqual(len(lines), 3)
        kept = [lines[0], dict(lines[-1])]
        kept[1]['prev_hash'] = kept[0]['record_hash']
        unsigned = {key: value for key, value in kept[1].items() if key != 'record_hash'}
        kept[1]['record_hash'] = confirm._record_hash(unsigned)
        history.write_text(
            '\n'.join(json.dumps(item, sort_keys=True, separators=(',', ':')) for item in kept) + '\n',
            encoding='utf-8')
        view = confirm.inspect_ledger(self.owner.context)
        self.assertFalse(view.intact)
        self.assertIn(view.reason, ('checkpoint_rollback', 'checkpoint_history', 'checkpoint_fork'))

    def test_owner_tool_refuses_a_floor_symlink_into_the_repository(self):
        """realpath of the sequence file must stay outside the git tree."""
        import subprocess
        import sys
        outside = Path(self.tmp.name) / 'owner-symlink'
        keygen = subprocess.run(
            [sys.executable, str(ROOT / 'owner_tool.py'), 'keygen', '--out', str(outside)],
            cwd=self.tmp.name, capture_output=True, text=True, check=False)
        self.assertEqual(keygen.returncode, 0, keygen.stderr)
        inside = ROOT / 'owner_signed_sequence.json'
        self.assertFalse(inside.exists())
        link = outside / 'owner_signed_sequence.json'
        link.symlink_to(inside)
        work = Path(self.tmp.name) / 'symlink-work'
        try:
            genesis = subprocess.run(
                [sys.executable, str(ROOT / 'owner_tool.py'), 'sign-genesis',
                 '--seed', str(outside / 'owner_seed.hex'), '--out', str(work)],
                cwd=self.tmp.name, capture_output=True, text=True, check=False)
            self.assertNotEqual(genesis.returncode, 0, genesis.stdout + genesis.stderr)
            self.assertFalse(inside.exists())
        finally:
            if inside.exists() or inside.is_symlink():
                inside.unlink()

    def test_seal_refuses_weights_that_differ_from_the_proposal_digest(self):
        """The arrays returned by a test seal must be the signed digest."""
        approvals = self.owner.sign_rows(m.NEW_TRAIN, LABELS)
        proposal = self.gate(m.NEW_TRAIN, approvals=approvals)
        self.assertEqual(proposal['status'], 'awaiting_owner_activation')
        other = np.array(self.W1, copy=True)
        self.assertNotEqual(gate.weights_digest(other, self.b1), proposal['weight_digest'])
        sealed = gate.seal_test_proposal(self.owner, proposal, other, self.b1)
        self.assertFalse(sealed['accepted'])
        self.assertFalse(sealed['sandbox_accepted'])
        self.assertFalse(sealed['promoted'])
        self.assertFalse(sealed['writes_active_weights'])
        checkpoint = json.loads(self.owner.context.checkpoint_path.read_text(encoding='utf-8'))
        self.assertEqual(checkpoint['sequence'], 0)

    def test_owner_sequence_hardlink_cannot_overwrite_another_file(self):
        """A hard link is refused. The other name keeps its bytes."""
        import os
        import owner_tool
        outside = Path(self.tmp.name) / 'floor-hardlink'
        outside.mkdir()
        seed = outside / 'owner_seed.hex'
        seed.write_text('ab' * 32 + '\n', encoding='utf-8')
        protected = Path(self.tmp.name) / 'protected-manifest.json'
        original = '{"keep":true}\n'
        protected.write_text(original, encoding='utf-8')
        floor = outside / 'owner_signed_sequence.json'
        os.link(protected, floor)
        self.assertGreater(floor.stat().st_nlink, 1)
        with self.assertRaises(SystemExit):
            owner_tool.record_owner_sequence(seed, 1, 'cd' * 32)
        self.assertEqual(protected.read_text(encoding='utf-8'), original)
        self.assertEqual(floor.stat().st_nlink, protected.stat().st_nlink)

    def test_owner_sequence_symlink_swapped_after_the_check_is_not_followed(self):
        """A symlink planted after the realpath check must not receive the write."""
        import owner_tool
        from unittest import mock
        outside = Path(self.tmp.name) / 'floor-toctou'
        outside.mkdir()
        seed = outside / 'owner_seed.hex'
        seed.write_text('ab' * 32 + '\n', encoding='utf-8')
        protected = Path(self.tmp.name) / 'protected-toctou.txt'
        protected.write_text('KEEP', encoding='utf-8')
        real_floor = owner_tool._floor_path

        def swap_after_check(seed_path):
            path = real_floor(seed_path)
            if path.is_symlink() or path.exists():
                path.unlink()
            path.symlink_to(protected)
            return path

        with mock.patch.object(owner_tool, '_floor_path', swap_after_check):
            with self.assertRaises(SystemExit):
                owner_tool.record_owner_sequence(seed, 1, 'cd' * 32)
        self.assertEqual(protected.read_text(encoding='utf-8'), 'KEEP')
        self.assertFalse((ROOT / 'owner_signed_sequence.json').exists())

    def _install_lab_placeholders(self):
        trusted = ROOT / 'trusted'
        for name, target in (
            ('owner_confirmation_key.json', self.owner.context.key_path),
            ('weight_binding.json', self.owner.context.binding_path),
            ('ledger_checkpoint.json', self.owner.context.checkpoint_path),
        ):
            target.write_bytes((trusted / name).read_bytes())

    def test_ledger_checkpoint_events_block_a_placeholder_rollback(self):
        """Chains that still record an activation forbid a four-file downgrade."""
        self._activate_bound()
        weights_path, manifest = self._unbound_manifest()
        history = self.owner.context.ledger_dir / 'checkpoint_history.jsonl'
        original_history = history.read_bytes()
        self._install_lab_placeholders()
        history.unlink()
        self._assert_downgrade(weights_path, manifest)
        history.write_bytes(original_history.splitlines()[0] + b'\n')
        self._assert_downgrade(weights_path, manifest)
        history.write_text('this is not json\n', encoding='utf-8')
        self._assert_downgrade(weights_path, manifest)

    def test_deleting_the_whole_ledger_stays_the_anchor_gap(self):
        """No chain files left is the consistent rollback, not a new load error."""
        import shutil
        self._activate_bound()
        weights_path, manifest = self._unbound_manifest()
        self._install_lab_placeholders()
        shutil.rmtree(self.owner.context.ledger_dir)
        pending = wi.verify_weight_binding(self.W1, self.b1, trust=self.owner.context)
        self.assertEqual(pending['status'], 'pending')
        self.assertFalse(pending['enforced'])
        loaded = wi.load_verified(weights_path, manifest, trust=self.owner.context)
        self.assertTrue(loaded['ok'] if 'ok' in loaded else loaded['weight_binding'] == 'pending')
        self.assertEqual(loaded['weight_binding'], 'pending')

    def _snapshot_chains(self):
        ledger = self.owner.context.ledger_dir
        return {
            name: (ledger / f'{name}.jsonl').read_bytes()
            for name in confirm.STORES
        }

    def _restore_chains(self, chains):
        ledger = self.owner.context.ledger_dir
        for name, blob in chains.items():
            (ledger / f'{name}.jsonl').write_bytes(blob)
        history = ledger / 'checkpoint_history.jsonl'
        if history.exists() or history.is_symlink():
            history.unlink()

    def test_damaged_audit_blocks_a_placeholder_rollback(self):
        """One broken or missing chain is a downgrade, not a skipped file."""
        self._activate_bound()
        weights_path, manifest = self._unbound_manifest()
        chains = self._snapshot_chains()
        self._install_lab_placeholders()
        self._restore_chains(chains)
        ledger = self.owner.context.ledger_dir
        audit = ledger / 'audit.jsonl'

        audit.unlink()
        self._assert_downgrade(weights_path, manifest)
        self._restore_chains(chains)
        audit.write_bytes(b'')
        self._assert_downgrade(weights_path, manifest)
        self._restore_chains(chains)
        audit.write_text('not a ledger line\n', encoding='utf-8')
        self._assert_downgrade(weights_path, manifest)
        self._restore_chains(chains)
        audit.write_bytes(chains['audit'].splitlines()[0] + b'\n')
        self._assert_downgrade(weights_path, manifest)
        self._restore_chains(chains)

        kept = []
        for line in chains['audit'].decode('utf-8').splitlines():
            item = json.loads(line)
            body = item.get('body') if isinstance(item.get('body'), dict) else {}
            if item.get('kind') == 'checkpoint' or body.get('status') == 'checkpoint':
                continue
            kept.append(line)
        self.assertGreater(len(kept), 1)
        audit.write_text('\n'.join(kept) + '\n', encoding='utf-8')
        self._assert_downgrade(weights_path, manifest)
        self._restore_chains(chains)

        records = []
        for line in chains['audit'].decode('utf-8').splitlines():
            item = json.loads(line)
            body = item.get('body') if isinstance(item.get('body'), dict) else {}
            if item.get('kind') == 'checkpoint' or body.get('status') == 'checkpoint':
                continue
            records.append(item)
        previous = confirm.GENESIS_PREV
        relinked = []
        for index, item in enumerate(records):
            unsigned = {key: value for key, value in item.items() if key != 'record_hash'}
            unsigned['index'] = index
            unsigned['prev_hash'] = previous
            unsigned['record_hash'] = confirm._record_hash(unsigned)
            previous = unsigned['record_hash']
            relinked.append(unsigned)
        audit.write_text(
            '\n'.join(json.dumps(item, ensure_ascii=False, sort_keys=True, separators=(',', ':'))
                      for item in relinked) + '\n',
            encoding='utf-8')
        self._assert_downgrade(weights_path, manifest)
        self._restore_chains(chains)

        renamed = []
        for line in chains['audit'].decode('utf-8').splitlines():
            item = json.loads(line)
            body = item.get('body')
            if isinstance(body, dict) and body.get('status') == 'checkpoint':
                body['status'] = 'note'
            renamed.append(item)
        audit.write_text(
            '\n'.join(json.dumps(item, ensure_ascii=False) for item in renamed) + '\n',
            encoding='utf-8')
        self._assert_downgrade(weights_path, manifest)

    def test_intact_old_chain_copies_stay_the_anchor_gap(self):
        """Four genesis copies plus placeholders are still the external-anchor class."""
        self._activate_bound()
        weights_path, manifest = self._unbound_manifest()
        chains = self._snapshot_chains()
        self._install_lab_placeholders()
        ledger = self.owner.context.ledger_dir
        for name, blob in chains.items():
            (ledger / f'{name}.jsonl').write_bytes(blob.splitlines()[0] + b'\n')
        history = ledger / 'checkpoint_history.jsonl'
        if history.exists():
            history.unlink()
        pending = wi.verify_weight_binding(self.W1, self.b1, trust=self.owner.context)
        self.assertEqual(pending['status'], 'pending')
        self.assertFalse(pending['enforced'])
        loaded = wi.load_verified(weights_path, manifest, trust=self.owner.context)
        self.assertEqual(loaded['weight_binding'], 'pending')

    def test_inert_marker_files_stay_pending(self):
        """Historical garbage markers are not a chain and are not deleted."""
        directory = Path(self.tmp.name) / 'markers'
        directory.mkdir()
        for name in ('owner_confirmation_key.json', 'ledger_checkpoint.json', 'weight_binding.json'):
            (directory / name).write_bytes((ROOT / 'trusted' / name).read_bytes())
        ledger = directory / 'ledger'
        ledger.mkdir()
        blobs = {
            'audit.jsonl': b'audit-marker\n',
            'confirmed.jsonl': b'confirmed-marker\n',
            'quarantine.jsonl': b'quarantine-marker\n',
            'rejected.jsonl': b'rejected-marker\n',
            'checkpoint_history.jsonl': b'this is not json\n',
        }
        for name, blob in blobs.items():
            (ledger / name).write_bytes(blob)
        context = confirm.TrustContext(
            ledger, directory / 'owner_confirmation_key.json',
            directory / 'ledger_checkpoint.json', confirm.DATASET_VERSION,
            directory / 'weight_binding.json')
        pending = wi.verify_weight_binding(self.W1, self.b1, trust=context)
        self.assertEqual(pending['status'], 'pending')
        self.assertFalse(pending['enforced'])
        for name, blob in blobs.items():
            self.assertEqual((ledger / name).read_bytes(), blob)

    def test_parent_directory_swap_does_not_leave_a_sequence_file(self):
        """A directory swapped for a symlink after the path check must not keep a file."""
        import owner_tool
        import shutil
        from unittest import mock
        probe = ROOT / '_v9_floor_probe'
        shutil.rmtree(probe, ignore_errors=True)
        probe.mkdir()
        outside = Path(self.tmp.name) / 'floor-dir-swap'
        outside.mkdir()
        seed = outside / 'owner_seed.hex'
        seed.write_text('ab' * 32 + '\n', encoding='utf-8')
        real_require = owner_tool._require_outside_repo

        def swap_directory(path, what):
            resolved = real_require(path, what)
            if what == 'the sequence directory' and not resolved.is_symlink():
                moved = Path(str(resolved) + '-moved')
                resolved.rename(moved)
                resolved.symlink_to(probe, target_is_directory=True)
            return resolved

        try:
            with mock.patch.object(owner_tool, '_require_outside_repo', swap_directory):
                with self.assertRaises(SystemExit):
                    owner_tool.record_owner_sequence(seed, 1, 'cd' * 32)
            self.assertFalse((probe / 'owner_signed_sequence.json').exists())
            self.assertFalse((ROOT / 'owner_signed_sequence.json').exists())
            self.assertEqual(list(probe.iterdir()), [])
        finally:
            shutil.rmtree(probe, ignore_errors=True)
            stray = ROOT / 'owner_signed_sequence.json'
            if stray.exists() or stray.is_symlink():
                stray.unlink()

    def test_dangling_sequence_symlink_is_refused_before_realpath(self):
        """lstat refuses a sequence symlink even when its target is outside the tree."""
        import owner_tool
        outside = Path(self.tmp.name) / 'floor-dangling'
        outside.mkdir()
        seed = outside / 'owner_seed.hex'
        seed.write_text('ab' * 32 + '\n', encoding='utf-8')
        target_dir = Path(self.tmp.name) / 'dangling-target'
        target_dir.mkdir()
        target = target_dir / 'owner_signed_sequence.json'
        (outside / 'owner_signed_sequence.json').symlink_to(target)
        with self.assertRaises(SystemExit):
            owner_tool.record_owner_sequence(seed, 1, 'cd' * 32)
        self.assertFalse(target.exists())

    def test_key_directory_swap_does_not_write_the_seed_into_the_repository(self):
        """Key generation uses the same directory fd and leaves nothing in the tree."""
        import argparse
        import owner_tool
        import shutil
        from unittest import mock
        probe = ROOT / '_v9_key_probe'
        shutil.rmtree(probe, ignore_errors=True)
        probe.mkdir()
        outside = Path(self.tmp.name) / 'keygen-dir-swap'
        outside.mkdir()
        real_require = owner_tool._require_outside_repo

        def swap_directory(path, what):
            resolved = real_require(path, what)
            if what == 'the key directory' and not resolved.is_symlink():
                moved = Path(str(resolved) + '-moved')
                resolved.rename(moved)
                resolved.symlink_to(probe, target_is_directory=True)
            return resolved

        try:
            with mock.patch.object(owner_tool, '_require_outside_repo', swap_directory):
                with self.assertRaises(SystemExit):
                    owner_tool.command_keygen(argparse.Namespace(out=outside))
            self.assertFalse((probe / 'owner_seed.hex').exists())
            self.assertFalse((probe / 'owner_public_key.json').exists())
            self.assertEqual(list(probe.iterdir()), [])
        finally:
            shutil.rmtree(probe, ignore_errors=True)


def stamp_dir(name):
    return name


if __name__ == '__main__':
    unittest.main()
