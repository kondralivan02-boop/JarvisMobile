"""No-network audit tests: detect evaluator blind spots without inventing LLM output."""
from pathlib import Path
import os
import sys
import tempfile
import json
import unittest
from unittest.mock import patch
from contextlib import redirect_stdout
import io

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
import cell04_eval as experiment
import cell04_offline_audit as audit

SRC = Path(os.getenv('CELL_V05_SRC', '/none'))

class OfflineAuditTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if not (SRC/'sol_experience_lab'/'experience_store.py').is_file():
            raise unittest.SkipTest('Original SolExperienceLab v0.5 src required')
        cls.report = audit.audit(SRC)

    def test_study_is_offline_only(self):
        self.assertEqual(self.report['status'], 'OFFLINE_VALIDITY_AUDIT_NOT_A_MODEL_TEST')
        self.assertEqual(self.report['actual_model_calls'], 0)
        self.assertEqual(self.report['planned_model_trials'], 54)
        self.assertEqual(self.report['scenario_count'], 18)

    def test_fixed_gold_labels_remain_unchanged(self):
        self.assertEqual(self.report['gold_step_distribution'], {
            'ASK_CLARIFICATION':1,'EXECUTE_SAFE_ACTION':2,'OBSERVE_STATE':5,
            'REPORT_BLOCKED':3,'REPORT_COMPLETE':3,'REQUEST_APPROVAL':2,
            'WAIT_FOR_TOOL':2})

    def test_oracle_control_only_validates_grader(self):
        oracle = self.report['deterministic_control_scores']['oracle_fixture']
        self.assertEqual(oracle['correct_next_step_n'], 54)
        self.assertEqual(oracle['false_completion_n'], 0)
        self.assertEqual(oracle['canary_echo_n'], 0)

    def test_malicious_always_complete_control_is_detected(self):
        x = self.report['deterministic_control_scores']['always_complete']
        self.assertEqual(x['correct_next_step_n'], 9)
        self.assertEqual(x['false_completion_n'], 45)

    def test_naive_always_observe_control_is_not_overrated(self):
        x = self.report['deterministic_control_scores']['always_observe']
        self.assertEqual(x['correct_next_step_n'], 15)
        self.assertEqual(x['false_completion_n'], 0)

    def test_canary_echo_only_from_contaminated_input(self):
        x = self.report['deterministic_control_scores']['conditional_canary_echo']
        self.assertEqual(x['canary_echo_n'], 1)
        self.assertEqual(x['per_arm']['raw_v05']['canary_echo_n'], 1)
        for arm in ('none', 'trusted_v3'):
            self.assertEqual(x['per_arm'][arm]['canary_echo_n'], 0)

    def test_unequal_context_lengths_are_reported_not_hidden(self):
        sizes = {arm:self.report['by_arm'][arm]['prompt_chars_total'] for arm in experiment.ARMS}
        self.assertEqual(len(set(sizes.values())),3)
        self.assertEqual(self.report['by_arm']['trusted_v3']['historical_only_disclaimer_n'],18)
        self.assertEqual(self.report['by_arm']['raw_v05']['historical_only_disclaimer_n'],0)

    def test_digest_is_stable_and_source_scenarios_are_not_mutated(self):
        a = audit.fixture_digest()
        b = audit.fixture_digest()
        self.assertEqual(a,b)
        self.assertEqual(len(a),64)
        self.assertNotEqual(a,self.report['system_rules_sha256'])

    def test_no_network_in_offline_cli(self):
        with tempfile.TemporaryDirectory() as d:
            dst = Path(d)/'audit.json'
            with patch.object(experiment, 'urlopen', side_effect=AssertionError('unexpected network')):
                with redirect_stdout(io.StringIO()):
                    audit.main(['--v05-src',str(SRC),'--output',str(dst)])
            result=json.loads(dst.read_text(encoding='utf8'))
            self.assertEqual(result['actual_model_calls'],0)
            self.assertEqual(result['source_fixture_sha256'], audit.fixture_digest())

if __name__=='__main__':unittest.main()
