"""Integrity, dtype, and rollback tests. Offline. No Android. No model-output execution.

Temporary manifests stand in for an owner approval of a fixture. Nothing here writes
``trusted/manifest.json`` except by reading the committed file.
"""
import contextlib
import io
import json
import os
import tempfile
import unittest
from pathlib import Path

import numpy as np

import continual_learning as m
import experiment as e
import safe_inference as s
import weights_integrity as wi

ROOT = Path(__file__).parent
OWNER_MANIFEST = ROOT / 'trusted' / 'manifest.json'


def save(path, W, b, vocab, labels, **extra):
    arrays = {'W': W, 'b': b, 'vocabulary': np.array(vocab), 'labels': np.array(labels)}
    arrays.update(extra)
    np.savez(path, **arrays)
    return path


def approve(path, manifest_path):
    document = wi.manifest_document([wi.describe_trusted_entry(path)])
    Path(manifest_path).write_text(json.dumps(document), encoding='utf-8')
    return manifest_path


class Integrity(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.dir = Path(self.tmp.name)
        self.vocab = m.VOCAB
        self.labels = m.LABELS
        self.W = np.zeros((len(self.vocab), len(self.labels)), dtype=np.float64)
        self.W[7, 2] = 3.0  # фонарик -> flashlight, index 7 in continual VOCAB
        self.b = np.zeros(len(self.labels), dtype=np.float64)
        self.good = save(self.dir / 'good.npz', self.W, self.b, self.vocab, self.labels)
        self.manifest = approve(self.good, self.dir / 'manifest.json')
        self.kwargs = dict(
            expected_vocabulary=self.vocab,
            expected_labels=self.labels,
            expected_shape=(self.W.shape, self.b.shape),
        )

    def tearDown(self):
        self.tmp.cleanup()

    def load(self, path, manifest=None):
        return wi.load_verified(path, self.manifest if manifest is None else manifest, **self.kwargs)

    def classify(self, path, manifest=None):
        return s.classify('фонарик', path, self.manifest if manifest is None else manifest)

    def test_owner_policy_text(self):
        document = json.loads(OWNER_MANIFEST.read_text(encoding='utf-8'))
        policy = document['update_policy']
        self.assertIn('Only the owner (Ivan)', policy)
        self.assertIn('explicit reviewed commit', policy)
        self.assertIn('Training code must never write this file', policy)
        self.assertIn('does not prove quality', policy)
        self.assertEqual(document['hash_proves'], 'integrity_not_quality')
        self.assertEqual(document['owner'], 'Ivan')
        self.assertEqual(document['approval'], 'PENDING_OWNER_APPROVAL')
        self.assertEqual(document['recorded_by'], 'Cursor Agent')
        self.assertNotIn('owner-approved', document['note'])

    def test_training_sources_do_not_write_the_owner_manifest(self):
        for name in ('experiment.py', 'continual_learning.py', 'cl_experiment.py',
                     'safe_inference.py', 'acceptance.py', 'eval_gates.py'):
            text = (ROOT / name).read_text(encoding='utf-8')
            for line in text.splitlines():
                if 'trusted/manifest.json' in line.replace("'", '').replace(' ', ''):
                    self.assertNotIn('write', line)
            if name in ('experiment.py', 'continual_learning.py'):
                self.assertNotIn('manifest', text)
        inference = (ROOT / 'safe_inference.py').read_text(encoding='utf-8')
        self.assertNotIn('write_text', inference)
        self.assertNotIn('savez', inference)

    def test_matching_file_loads_and_hash_is_not_a_quality_claim(self):
        loaded = self.load(self.good)
        self.assertEqual(loaded['hash_proves'], 'integrity_not_quality')
        self.assertNotIn('quality_ok', loaded)
        self.assertEqual(loaded['labels'], self.labels)
        result = self.classify(self.good)
        self.assertEqual(result['status'], 'CANDIDATE_ONLY')
        self.assertEqual(result['intent'], 'flashlight')
        self.assertIs(result['authorized'], False)

    def test_hash_mismatch_rejects_finite_file(self):
        other = save(self.dir / 'other.npz', self.W + 1, self.b, self.vocab, self.labels)
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            self.load(other)
        self.assertEqual(caught.exception.reason, 'integrity_hash_mismatch')
        result = self.classify(other)
        self.assertEqual(result['reason'], 'integrity_hash_mismatch')
        self.assertIs(result['authorized'], False)

    def test_missing_empty_truncated_junk(self):
        cases = {
            self.dir / 'absent.npz': 'missing_file',
            self.dir / 'empty.npz': 'empty_file',
            self.dir / 'junk.npz': 'corrupt_archive',
            self.dir / 'trunc.npz': 'corrupt_archive',
        }
        (self.dir / 'empty.npz').write_bytes(b'')
        (self.dir / 'junk.npz').write_bytes(b'not a zip at all')
        (self.dir / 'trunc.npz').write_bytes(self.good.read_bytes()[:40])
        for path, reason in cases.items():
            with self.subTest(path=path.name):
                with self.assertRaises(wi.WeightsIntegrityError) as caught:
                    wi.load_arrays(path)
                self.assertEqual(caught.exception.reason, reason)
                result = s.classify('фонарик', path, self.manifest)
                self.assertEqual(result['status'], 'REJECT')
                self.assertEqual(result['reason'], reason)

    def test_missing_and_extra_keys(self):
        missing = self.dir / 'miss.npz'
        np.savez(missing, W=self.W, b=self.b, labels=np.array(self.labels))
        extra = save(self.dir / 'extra.npz', self.W, self.b, self.vocab, self.labels, payload=np.arange(2))
        self.assertEqual(self.classify(missing)['reason'], 'missing_key')
        self.assertEqual(self.classify(extra)['reason'], 'unexpected_key')

    def test_dtypes_and_non_finite(self):
        text = save(self.dir / 'text.npz', np.full(self.W.shape, 'a'), self.b, self.vocab, self.labels)
        ints = save(
            self.dir / 'int.npz',
            np.zeros(self.W.shape, dtype=np.int64),
            np.zeros(self.b.shape, dtype=np.int64),
            self.vocab, self.labels)
        float32 = save(
            self.dir / 'f32.npz',
            self.W.astype(np.float32), self.b.astype(np.float32), self.vocab, self.labels)
        self.assertEqual(self.classify(text)['reason'], 'invalid_dtype')
        self.assertEqual(self.classify(ints)['reason'], 'invalid_dtype')
        self.assertEqual(self.classify(float32)['reason'], 'invalid_dtype')
        for value in (np.nan, np.inf, -np.inf):
            bad_w = self.W.copy()
            bad_w[0, 0] = value
            path = save(self.dir / 'nan.npz', bad_w, self.b, self.vocab, self.labels)
            self.assertEqual(self.classify(path)['reason'], 'invalid_weights')
        bad_b = self.b.copy()
        bad_b[0] = np.nan
        self.assertEqual(
            self.classify(save(self.dir / 'bnan.npz', self.W, bad_b, self.vocab, self.labels))['reason'],
            'invalid_weights')

    def test_label_and_vocabulary_order(self):
        flipped = save(
            self.dir / 'labels.npz', self.W, self.b, self.vocab,
            ('timer', 'volume', 'flashlight'))
        self.assertEqual(self.classify(flipped)['reason'], 'incompatible_schema')
        vocab = list(self.vocab)
        vocab[0], vocab[1] = vocab[1], vocab[0]
        reordered = save(self.dir / 'vocab.npz', self.W, self.b, vocab, self.labels)
        self.assertEqual(self.classify(reordered)['reason'], 'incompatible_schema')

    def test_wrong_shape(self):
        path = save(self.dir / 'shape.npz', np.zeros((10, 3)), np.zeros(3), self.vocab, self.labels)
        self.assertEqual(self.classify(path)['reason'], 'incompatible_weights')

    def test_pickle_object_array(self):
        path = self.dir / 'obj.npz'
        np.savez(
            path,
            W=np.array([object()] * (14 * 3), dtype=object).reshape(14, 3),
            b=self.b,
            vocabulary=np.array(self.vocab),
            labels=np.array(self.labels),
        )
        result = self.classify(path)
        self.assertEqual(result['reason'], 'pickle_or_object_array')
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.load_arrays(path)
        self.assertEqual(caught.exception.reason, 'pickle_or_object_array')

    def test_checkpoint_rollback_and_refusal_to_record_bad_bytes(self):
        before = self.manifest.read_bytes()
        checkpoint = wi.record_verified_checkpoint(self.good, self.dir / 'ckpt', self.manifest, **self.kwargs)
        self.assertEqual(self.manifest.read_bytes(), before)
        working = self.dir / 'working.npz'
        working.write_bytes(b'trashed')
        self.assertEqual(self.classify(working)['reason'], 'corrupt_archive')
        restored = wi.rollback_to_last_verified(working, self.dir / 'ckpt', self.manifest, **self.kwargs)
        self.assertEqual(restored.read_bytes(), checkpoint.read_bytes())
        self.assertEqual(self.classify(working)['intent'], 'flashlight')
        self.assertEqual(self.manifest.read_bytes(), before)
        digest = wi.file_sha256(checkpoint)
        nan = self.W.copy()
        nan[0, 0] = np.nan
        bad = save(self.dir / 'nan.npz', nan, self.b, self.vocab, self.labels)
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.record_verified_checkpoint(bad, self.dir / 'ckpt', self.manifest, **self.kwargs)
        self.assertEqual(caught.exception.reason, 'invalid_weights')
        self.assertEqual(wi.file_sha256(checkpoint), digest)

    def test_rollback_without_checkpoint(self):
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.rollback_to_last_verified(self.dir / 'out.npz', self.dir / 'empty-ckpt', self.manifest, **self.kwargs)
        self.assertEqual(caught.exception.reason, 'no_checkpoint')

    def test_untrusted_checkpoint_is_not_restored(self):
        wi.record_verified_checkpoint(self.good, self.dir / 'ckpt', self.manifest, **self.kwargs)
        empty = wi.manifest_document([])
        empty_path = self.dir / 'empty_manifest.json'
        empty_path.write_text(json.dumps(empty), encoding='utf-8')
        target = self.dir / 'target.npz'
        target.write_bytes(b'keep-me')
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.rollback_to_last_verified(target, self.dir / 'ckpt', empty_path, **self.kwargs)
        self.assertEqual(caught.exception.reason, 'integrity_hash_mismatch')
        self.assertEqual(target.read_bytes(), b'keep-me')

    def test_refuse_absolute_path_into_trusted(self):
        target = (ROOT / 'trusted' / 'manifest.json').resolve()
        before = OWNER_MANIFEST.read_bytes()
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.prepare_output_path(target)
        self.assertEqual(caught.exception.reason, 'trusted_output_forbidden')
        self.assertEqual(OWNER_MANIFEST.read_bytes(), before)

    def test_refuse_parent_traversal_into_trusted(self):
        target = ROOT / 'results' / '..' / 'trusted' / 'manifest.json'
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.refuse_trusted_output(target)
        self.assertEqual(caught.exception.reason, 'trusted_output_forbidden')
        escaped = ROOT.parent / 'other' / '..' / ROOT.name / 'trusted' / 'new.json'
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.refuse_trusted_output(escaped)
        self.assertEqual(caught.exception.reason, 'trusted_output_forbidden')

    def test_refuse_symlink_into_trusted(self):
        directory_link = self.dir / 'alias'
        directory_link.symlink_to(ROOT / 'trusted')
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.refuse_trusted_output(directory_link / 'manifest.json')
        self.assertEqual(caught.exception.reason, 'trusted_output_forbidden')
        file_link = self.dir / 'linked.json'
        file_link.symlink_to(ROOT / 'trusted' / 'manifest.json')
        before = OWNER_MANIFEST.read_bytes()
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.prepare_output_path(file_link)
        self.assertEqual(caught.exception.reason, 'trusted_output_forbidden')
        self.assertEqual(OWNER_MANIFEST.read_bytes(), before)

    def test_refuse_trusted_case_variants(self):
        paths = (
            ROOT / 'Trusted' / 'manifest.json',
            ROOT / 'TRUSTED' / 'x.json',
            ROOT / 'results' / '..' / 'TrUsTeD' / 'x.json',
        )
        for path in paths:
            with self.subTest(path=str(path)):
                with self.assertRaises(wi.WeightsIntegrityError) as caught:
                    wi.refuse_trusted_output(path)
                self.assertEqual(caught.exception.reason, 'trusted_output_forbidden')

    def test_refuse_trusted_trailing_slash(self):
        paths = (
            Path(str(ROOT / 'trusted') + '/'),
            Path(str(ROOT / 'trusted' / 'manifest.json') + '/'),
            Path(str(ROOT / 'Trusted') + '/'),
        )
        for path in paths:
            with self.subTest(path=str(path)):
                with self.assertRaises(wi.WeightsIntegrityError) as caught:
                    wi.refuse_trusted_output(path)
                self.assertEqual(caught.exception.reason, 'trusted_output_forbidden')

    def test_refuse_hardlink_alias_of_trusted_manifest(self):
        before = OWNER_MANIFEST.read_bytes()
        link = self.dir / 'hardlink.json'
        os.link(OWNER_MANIFEST, link)
        self.assertGreater(link.stat().st_nlink, 1)
        self.assertTrue(os.path.samefile(link, OWNER_MANIFEST))
        self.assertTrue(wi.output_aliases_trusted_file(link))
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.atomic_write_text(link, '{"overwrite": true}\n')
        self.assertEqual(caught.exception.reason, 'trusted_output_forbidden')
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.prepare_output_path(link)
        self.assertEqual(caught.exception.reason, 'trusted_output_forbidden')
        self.assertEqual(OWNER_MANIFEST.read_bytes(), before)
        self.assertEqual(link.read_bytes(), before)
        original = self.dir / 'plain.json'
        alias = self.dir / 'plain-link.json'
        original.write_text('keep', encoding='utf-8')
        os.link(original, alias)
        self.assertGreater(alias.stat().st_nlink, 1)
        self.assertFalse(wi.output_aliases_trusted_file(alias))
        written = wi.atomic_write_text(alias, 'replaced')
        self.assertEqual(written.read_text(encoding='utf-8'), 'replaced')
        self.assertEqual(original.read_text(encoding='utf-8'), 'keep')
        self.assertEqual(OWNER_MANIFEST.read_bytes(), before)

    def test_output_outside_trusted_is_allowed(self):
        allowed = wi.refuse_trusted_output(self.dir / 'out.json')
        self.assertFalse(wi.output_targets_trusted(allowed))
        self.assertFalse(wi.output_targets_trusted(Path('/tmp/trusted/manifest.json')))
        self.assertFalse(wi.output_targets_trusted(ROOT / 'results' / 'reeval_20261021_v2.json'))
        collapsed = wi.refuse_trusted_output(ROOT / 'trusted' / '..' / 'results' / 'ok.json')
        self.assertFalse(wi.output_targets_trusted(collapsed))

    def test_rollback_refuses_to_replace_the_trusted_manifest(self):
        before = OWNER_MANIFEST.read_bytes()
        wi.record_verified_checkpoint(self.good, self.dir / 'ckpt', self.manifest, **self.kwargs)
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.rollback_to_last_verified(ROOT / 'trusted' / 'manifest.json', self.dir / 'ckpt', self.manifest)
        self.assertEqual(caught.exception.reason, 'trusted_output_forbidden')
        with self.assertRaises(wi.WeightsIntegrityError) as caught:
            wi.record_verified_checkpoint(self.good, ROOT / 'trusted', self.manifest, **self.kwargs)
        self.assertEqual(caught.exception.reason, 'trusted_output_forbidden')
        self.assertEqual(OWNER_MANIFEST.read_bytes(), before)
        self.assertEqual(json.loads(before)['approval'], 'PENDING_OWNER_APPROVAL')

    def test_training_and_eval_call_the_output_guard(self):
        for name in ('experiment.py', 'continual_learning.py', 'cl_experiment.py', 'eval_gates.py'):
            text = (ROOT / name).read_text(encoding='utf-8')
            self.assertIn('prepare_output_path', text)

    def test_owner_manifest_matches_regenerated_scripts(self):
        before = OWNER_MANIFEST.read_bytes()
        ledger = ROOT / 'ledger'
        ledger_before = sorted(path.name for path in ledger.glob('*')) if ledger.exists() else None
        package_weights = {
            name: (ROOT / name).read_bytes() if (ROOT / name).exists() else None
            for name in ('weights.npz', 'continual_weights.npz')
        }
        document = json.loads(before)
        by_name = {entry['name']: entry for entry in document['entries']}
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp)
            stdout = io.StringIO()
            with contextlib.redirect_stdout(stdout):
                e.main(output_dir=out)
            digest = wi.file_sha256(out / 'weights.npz')
            self.assertEqual(digest, by_name['weights.npz']['sha256'])
            loaded = wi.load_verified(out / 'weights.npz', OWNER_MANIFEST)
            self.assertEqual(loaded['hash_proves'], 'integrity_not_quality')
            self.assertEqual(tuple(loaded['labels']), tuple(by_name['weights.npz']['labels']))
            candidate = out / 'candidate_not_active.npz'
            captured = io.StringIO()
            with self.assertRaises(SystemExit) as caught:
                with contextlib.redirect_stdout(captured):
                    m.main(candidate_out=candidate)
            self.assertEqual(caught.exception.code, 1)
            report = json.loads(captured.getvalue())
            self.assertFalse(report['accepted'])
            self.assertFalse(report['promoted'])
            self.assertTrue(report['trained_on_copy'])
            self.assertEqual(report['confirmation'], 'unavailable')
            self.assertFalse(report['active_weights_promoted'])
            self.assertEqual(wi.file_sha256(candidate), by_name['continual_weights.npz']['sha256'])
            self.assertFalse((ROOT / 'continual_weights.npz').exists() and package_weights['continual_weights.npz'] is None)
        self.assertEqual(OWNER_MANIFEST.read_bytes(), before)
        self.assertEqual(document['approval'], 'PENDING_OWNER_APPROVAL')
        self.assertEqual(json.loads(OWNER_MANIFEST.read_bytes())['approval'], 'PENDING_OWNER_APPROVAL')
        if ledger_before is None:
            self.assertFalse(ledger.exists())
        else:
            self.assertEqual(sorted(path.name for path in ledger.glob('*')), ledger_before)
        for name, blob in package_weights.items():
            path = ROOT / name
            if blob is None:
                self.assertFalse(path.exists())
            else:
                self.assertEqual(path.read_bytes(), blob)
