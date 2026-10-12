import tempfile
import unittest
from pathlib import Path

from contract_guard import ACTION, CLOUD, GRADLE, LEDGER, LOCAL_EVIDENCE, VOICE, VOICE_TRACE, audit, git_blob_sha

FIXTURE = {
    LEDGER: b"fun localResult(\nfun recordActionResult(\nval actionReceipts:",
    ACTION: b"data class SetFlashlight(\ndata class SetVolume(",
    LOCAL_EVIDENCE: b"evidence",
    VOICE_TRACE: b"voice trace",
    VOICE: b"TaskEvidenceLedger.localResult(\nTaskEvidenceLedger.localResult(",
    CLOUD: b"TaskEvidenceLedger.recordActionResult(",
    GRADLE: b'applicationIdSuffix = ".lab"\nlabOwnerDeviceSha256\nlabOwnerAccountSha256',
}

class ContractGuardTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.expected = {}
        for name, data in FIXTURE.items():
            target = self.root / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
            self.expected[name] = git_blob_sha(data)

    def tearDown(self):
        self.temp.cleanup()

    def test_matching_snapshot_only_static_pass(self):
        r = audit(self.root, self.expected)
        self.assertEqual(r['status'], 'STATIC_PIN_MATCH')
        self.assertIn('NOT Android', r['meaning'])

    def test_changed_source_blocks_even_if_textual_contract_remains(self):
        target = self.root / LEDGER
        target.write_bytes(target.read_bytes() + b'\n// unrelated change')
        self.assertIn('CHANGED_BLOB:' + LEDGER, audit(self.root, self.expected)['errors'])

    def test_missing_source_blocks(self):
        (self.root / ACTION).unlink()
        self.assertIn('UNREADABLE:' + ACTION, audit(self.root, self.expected)['errors'])

    def test_changed_voice_call_sites_block(self):
        (self.root / VOICE).write_text('TaskEvidenceLedger.localResult(')
        self.assertIn('VOICE_LOCAL_CALLSITE_DRIFT', audit(self.root, self.expected)['errors'])

    def test_existing_cell_hook_blocks(self):
        (self.root / CLOUD).write_text('TaskEvidenceLedger.recordActionResult(\nLabEvidenceReceiptPort')
        self.assertIn('CLOUD_ALREADY_HAS_CELL_HOOK', audit(self.root, self.expected)['errors'])

    def test_wrong_lab_package_or_owner_vars_block(self):
        (self.root / GRADLE).write_text('applicationIdSuffix = ".test"')
        errors = audit(self.root, self.expected)['errors']
        self.assertTrue(any(x.startswith('MISSING_LAB_CONSTRAINT') for x in errors))

if __name__ == '__main__':
    unittest.main()
