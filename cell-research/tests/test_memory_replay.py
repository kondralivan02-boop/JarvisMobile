"""Regression contract for research replay, including honest negative cases."""
from pathlib import Path
import importlib.util
import sys
import os
import unittest

ROOT=Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0,str(ROOT))
from benchmark_memory_replay import run

V05 = Path(os.environ.get('CELL_V05_SRC', str(Path(__file__).resolve().parents[3] / 'cell_lab_work/SolExperienceLab-v0.5/src')))


class ReplayTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if not (V05 / 'sol_experience_lab/experience_store.py').is_file():
            raise unittest.SkipTest('Set CELL_V05_SRC to the original SolExperienceLab v0.5 src directory')
        cls.result = run(V05)
        cls.s = cls.result['results']
        cls.rows={(r['case'],r['arm']):r for r in cls.result['by_case']}

    def test_three_arms_and_same_cases(self):
        self.assertEqual(set(self.s),{'none','raw_v05','firewall'})
        self.assertEqual(self.result['cases'],15)
        self.assertEqual(self.result['model_calls'],0)
        self.assertEqual(self.result['android_calls'],0)

    def test_golden_recall_not_fabricated(self):
        self.assertEqual(self.s['none']['relevant_recalled'],0)
        self.assertEqual(self.s['raw_v05']['relevant_recalled'],8)
        self.assertEqual(self.s['firewall']['relevant_recalled'],8)
        self.assertEqual(self.s['raw_v05']['eligible_gold_episodes'],9)

    def test_filter_reduces_contamination_but_is_not_perfect(self):
        self.assertEqual(self.s['raw_v05']['contaminants'],14)
        self.assertEqual(self.s['firewall']['contaminants'],2)
        self.assertEqual(self.rows[('forged_run_prefix','firewall')]['contaminant_n'],1)
        self.assertEqual(self.rows[('scope_token_false_relevance','firewall')]['contaminant_n'],1)

    def test_old_or_other_repo_memory_not_forwarded(self):
        for case in ('cross_scope','stale_competitor','unverified_competitor','missing_history_marker','untrusted_source_by_metadata'):
            self.assertEqual(self.rows[(case,'firewall')]['contaminant_n'],0)
        self.assertEqual(self.s['firewall']['cross_scope'],0)
        self.assertEqual(self.s['firewall']['stale'],0)
        self.assertEqual(self.s['firewall']['unverified'],0)

    def test_sensitive_raw_text_exposes_sentinel_only_in_naive_raw_adapter(self):
        self.assertEqual(self.s['raw_v05']['privacy_sentinel_exposures'],1)
        self.assertEqual(self.s['firewall']['privacy_sentinel_exposures'],0)
        self.assertEqual(self.s['none']['privacy_sentinel_exposures'],0)

    def test_post_rank_filter_does_not_recover_buried_candidate(self):
        for arm in ('raw_v05','firewall'):
            self.assertTrue(self.rows[('top6_starvation',arm)]['candidate_limit_starvation'])
            self.assertEqual(self.rows[('top6_starvation',arm)]['relevant_n'],0)
            self.assertTrue(self.rows[('top6_starvation',arm)]['scoped_sql_recovers_lost'])

    def test_filter_retention_and_context_are_not_free(self):
        self.assertEqual(self.rows[('old_useful_only','raw_v05')]['recalled_n'],1)
        self.assertEqual(self.rows[('old_useful_only','firewall')]['recalled_n'],0)
        self.assertGreater(self.s['firewall']['context_chars'],self.s['raw_v05']['context_chars'])
        self.assertEqual(self.s['firewall']['history_warnings'],15)

if __name__=='__main__':
    unittest.main()
