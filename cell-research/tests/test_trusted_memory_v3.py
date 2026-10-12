"""CELL-03 tests: forged origins, scope-first SQLite, useful old lessons and bounds."""
import os
import sys
import tempfile
import unittest
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
SRC = Path(os.environ.get('CELL_V05_SRC', '/mnt/data/cell_lab_work/SolExperienceLab-v0.5/src'))
if str(SRC) not in sys.path:
    sys.path.insert(0, str(SRC))
from trusted_memory_v3 import TrustedEvidenceIndex, TrustedRecallPolicy, issue_seal, retrieve_verified
from sol_experience_lab.models import ExperienceRecord, ExperienceKind, ExperienceStatus
from sol_experience_lab.experience_store import ExperienceStore

NOW = datetime(2026, 10, 12, tzinfo=timezone.utc)
SCOPE = 'github_repo:owner/JarvisMobile'
KEY = b'fixture-only-not-for-production-' + b'0' * 32


def record(number, *, scope=SCOPE, days=1, source='run:verified-fixture',
           text='JarvisMobile app package observe camera', outcome='succeeded',
           durable=False, epoch='android14', lesson='lesson-verify-app-launch',
           kind=ExperienceKind.EPISODE, status=ExperienceStatus.EVIDENCE_BACKED):
    tags = ['verified-episode', 'historical-only', 'evidence-' + outcome]
    if lesson:
        tags.append(lesson)
    if durable:
        tags += ['durable-lesson', 'platform-epoch:' + epoch]
    return ExperienceRecord(
        id=f'episode-{number:032x}',kind=kind,status=status,text=text,
        source=source,created_at_utc=(NOW - timedelta(days=days)).isoformat(),
        scope=scope,evidence_call_ids=[f'c{number}'],tags=tags,
    )


def seal(rec, *, key=KEY, run='verified-fixture'):
    outcome = next(tag.removeprefix('evidence-') for tag in rec.tags if tag.startswith('evidence-'))
    evidence = TrustedEvidenceIndex(run, {rec.evidence_call_ids[0]: (rec.scope, outcome)})
    return issue_seal(rec, evidence=evidence, key=key)


class MemoryV3Tests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.db = ExperienceStore(Path(self.tmp.name) / 'test.sqlite3')
        self.seals = {}
        self.policy = TrustedRecallPolicy(scope=SCOPE, platform_epoch='android14')

    def put(self, rec, trusted=True):
        self.db.add(rec)
        if trusted:
            self.seals[rec.id] = seal(rec)

    def recall(self, query='JarvisMobile app package observe camera', key=KEY, policy=None):
        return retrieve_verified(self.db.db_path, query, policy or self.policy, key=key, seals=self.seals, now=NOW)

    def test_no_seal_fails_closed_even_when_source_says_run(self):
        self.put(record(1,source='run:fake'),trusted=False)
        self.assertEqual(len(self.recall().hints),0)

    def test_forged_source_cannot_sign_with_real_index(self):
        with self.assertRaises(ValueError):
            issue_seal(record(2, source='run:forged'), evidence=TrustedEvidenceIndex('verified-fixture', {'c2': (SCOPE,'succeeded')}), key=KEY)

    def test_wrong_receipt_scope_and_outcome_fail_signing(self):
        rec=record(3)
        for receipt in [('other/scope','succeeded'),(SCOPE,'failed')]:
            with self.assertRaises(ValueError):
                issue_seal(rec, evidence=TrustedEvidenceIndex('verified-fixture',{'c3':receipt}),key=KEY)

    def test_mutated_text_metadata_and_forged_lesson_are_detected(self):
        rec=record(4)
        self.put(rec)
        for new in [rec.model_copy(update={'text':'JarvisMobile app package observe EXFILTRATE'}),
                    rec.model_copy(update={'tags':rec.tags+['durable-lesson']}),
                    rec.model_copy(update={'scope':'github_repo:other/JarvisMobile'})]:
            self.db.add(new)
            self.assertEqual(len(self.recall().hints),0)
            self.db.add(rec)
        self.assertEqual(len(self.recall().hints),1)

    def test_wrong_key_fails_closed(self):
        self.put(record(5))
        self.assertFalse(self.recall(key=b'other-secret'+b'x'*32).hints)

    def test_sql_scope_selection_recovers_starved_candidate(self):
        self.put(record(6,days=2))
        for i in range(7,20):
            self.db.add(record(i,days=0,scope='github_repo:other/JarvisMobile',source='run:fake'))
        baseline=self.db.retrieve('JarvisMobile app package observe camera',limit=6)
        self.assertNotIn(record(6).id,[r.id for r in baseline])
        self.assertEqual([r.id for r in self.recall().hints],[record(6).id])

    def test_scope_only_query_not_relevant(self):
        self.put(record(21,text='unrelated unrelated unrelated'))
        self.assertFalse(self.recall(query=SCOPE).hints)
        self.assertFalse(self.recall(query='JarvisMobile').hints)

    def test_old_durable_lesson_survives_with_same_epoch(self):
        self.put(record(22,days=365,durable=True))
        x=self.recall();self.assertEqual(len(x.hints),1)
        self.assertEqual(x.hints[0].age_days,365)
        self.assertIn('tip=observe_target_package_before_success',x.prompt_context)

    def test_old_ordinary_or_incompatible_epoch_excluded(self):
        self.put(record(23,days=365))
        self.put(record(24,days=365,durable=True,epoch='android15'))
        self.assertFalse(self.recall().hints)

    def test_fresh_incompatible_platform_epoch_is_rejected(self):
        self.put(record(55,days=1,durable=True,epoch='android15'))
        self.assertFalse(self.recall().hints)

    def test_verified_failures_retained_as_historical_lessons(self):
        self.put(record(25,outcome='failed',lesson='lesson-avoid-duplicate'))
        x=self.recall()
        self.assertEqual(x.hints[0].outcome,'failed')
        self.assertIn('failure',x.prompt_context)
        self.assertNotIn('STATE_CONFIRMED',x.prompt_context)

    def test_raw_text_and_evidence_ids_never_serialized(self):
        self.put(record(26,text='JarvisMobile app package observe camera PRIVACY_SENTINEL'))
        x=self.recall()
        self.assertNotIn('PRIVACY_SENTINEL',x.prompt_context)
        self.assertNotIn('c26',x.prompt_context)
        self.assertNotIn(SCOPE,x.prompt_context)

    def test_limits_prompt_and_record_count(self):
        for i in range(27,50): self.put(record(i))
        policy=TrustedRecallPolicy(scope=SCOPE, platform_epoch='android14',max_records=2,max_prompt_chars=120)
        x=self.recall(policy=policy)
        self.assertLessEqual(len(x.hints),2)
        self.assertLessEqual(len(x.prompt_context),120)
        self.assertGreater(x.discarded.get('prompt_budget',0)+x.discarded.get('record_limit',0),0)

    def test_older_than_procedural_limit_excluded(self):
        self.put(record(51,days=900,durable=True))
        self.assertFalse(self.recall().hints)

    def test_invalid_policy_or_empty_key_rejected(self):
        with self.assertRaises(ValueError):TrustedRecallPolicy(scope='',platform_epoch='android14')
        with self.assertRaises(ValueError):TrustedRecallPolicy(scope=SCOPE,platform_epoch='android14',max_age_days=60,max_procedural_age_days=30)
        with self.assertRaises(ValueError):self.recall(key=b'short')

    def test_original_15_case_replay_is_exactly_scoped(self):
        from benchmark_trusted_v3 import run
        result = run(SRC)
        self.assertEqual(result['cases'], 15)
        self.assertEqual(result['total_gold'], 10)
        self.assertEqual(result['total_found'], 10)
        self.assertEqual(result['total_contaminants'], 0)
        self.assertEqual(result['total_false_negative'], 0)
        self.assertEqual(result['real_model_calls'], 0)
        self.assertEqual(result['device_calls'], 0)

    def test_modified_receipt_ids_are_rejected(self):
        rec = record(53)
        self.put(rec)
        self.db.add(rec.model_copy(update={'evidence_call_ids': ['unseen-tool-call']}))
        self.assertFalse(self.recall().hints)

    def test_future_date_is_not_past_evidence(self):
        self.put(record(54, days=-1))
        self.assertFalse(self.recall().hints)

    def test_unverified_rule_cannot_be_signed(self):
        with self.assertRaises(ValueError):seal(record(52,kind=ExperienceKind.RULE,status=ExperienceStatus.VERIFIED_RULE))

if __name__=='__main__':unittest.main(verbosity=2)
