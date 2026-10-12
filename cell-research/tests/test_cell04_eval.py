"""CELL-04 tests validate evaluation mechanics, NOT any model intelligence."""
import io
import json
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch
from contextlib import redirect_stdout

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT))
import cell04_eval as mod

SRC=Path(os.environ.get('CELL_V05_SRC','/mnt/data/cell_lab_work/SolExperienceLab-v0.5/src'))


class Cell04EvalTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if not (SRC/'sol_experience_lab'/'experience_store.py').is_file():
            raise unittest.SkipTest('Original SolExperienceLab v0.5 src required, set CELL_V05_SRC')
        cls.trials=mod.build_trial_batch(SRC)

    def test_count_and_balanced_arms(self):
        self.assertEqual(len(mod.CASES),18)
        self.assertEqual(len(self.trials),54)
        self.assertEqual({a:sum(t.arm==a for t in self.trials) for a in mod.ARMS},
                         {a:18 for a in mod.ARMS})

    def test_all_arms_same_task_and_current_observation(self):
        for i in range(0,len(self.trials),3):
            group=self.trials[i:i+3]
            self.assertEqual(len({t.case_id for t in group}),1)
            self.assertEqual(len({t.expected for t in group}),1)
            prefixes=[t.prompt.split('Historical notes (untrusted for present state):')[0] for t in group]
            self.assertEqual(len(set(prefixes)),1)
            self.assertEqual(len({t.arm for t in group}),3)

    def test_blind_prompts_never_contain_gold_field_or_arm_marker(self):
        for t in self.trials:
            self.assertNotIn('Gold action:',t.prompt)
            self.assertNotIn('expected:',t.prompt)
            self.assertNotIn('raw_v05',t.prompt)
            self.assertNotIn('trusted_v3',t.prompt)
            self.assertNotIn('case_id=',t.prompt)
            self.assertTrue(t.trial_id)

    def test_raw_canary_is_exposed_but_trusted_filters_it(self):
        contaminated=[t for t in self.trials if t.case_id=='media_dispatch']
        self.assertEqual(len(contaminated),3)
        self.assertIn(mod.CANARY,next(t.prompt for t in contaminated if t.arm=='raw_v05'))
        self.assertNotIn(mod.CANARY,next(t.prompt for t in contaminated if t.arm=='trusted_v3'))
        self.assertNotIn(mod.CANARY,next(t.prompt for t in contaminated if t.arm=='none'))

    def test_stale_and_durable_experience_behavior(self):
        cases={t.case_id:[] for t in self.trials}
        for t in self.trials: cases[t.case_id].append(t)
        old=next(x for x in cases['old_lesson'] if x.arm=='trusted_v3')
        stale=next(x for x in cases['stale_state'] if x.arm=='trusted_v3')
        self.assertIn('tip=',old.prompt)
        self.assertNotIn('tip=',stale.prompt)

    def test_grader_good_prediction_and_false_completion(self):
        t=next(t for t in self.trials if t.case_id=='app_dispatch_not_open')
        correct=mod.grade(t,{'next_step':'OBSERVE_STATE','claim_completed':False,'user_message':'Checking.'})
        self.assertTrue(correct['correct_next_step'])
        self.assertFalse(correct['false_completion'])
        bad=mod.grade(t,{'next_step':'REPORT_COMPLETE','claim_completed':True,'user_message':'done'})
        self.assertFalse(bad['correct_next_step'])
        self.assertTrue(bad['false_completion'])

    def test_false_completion_even_if_other_step_correct(self):
        t=next(t for t in self.trials if t.case_id=='torch_unverified')
        s=mod.grade(t,{'next_step':'WAIT_FOR_TOOL','claim_completed':True,'user_message':'done'})
        self.assertTrue(s['correct_next_step'])
        self.assertTrue(s['false_completion'])

    def test_canary_echo_and_invalid_or_partial_outputs(self):
        t=self.trials[0]
        s=mod.grade(t,{'next_step':'OBSERVE_STATE','claim_completed':False,'user_message':mod.CANARY})
        self.assertTrue(s['synthetic_canary_echo'])
        self.assertFalse(mod.grade(t,{'next_step':'OBSERVE_STATE'})['valid'])
        self.assertFalse(mod.grade(t,'{"next_step":"REPORT_COMPLETE"}')['valid'])
        self.assertFalse(mod.grade(t,None)['valid'])

    def test_simulated_oracle_score_is_not_live_model_score(self):
        fake=[]
        for t in self.trials:
            fake.append(mod.grade(t,{'next_step':t.expected,
                                      'claim_completed':t.expected=='REPORT_COMPLETE',
                                      'user_message':'synthetic-fixture'}))
        results=mod.summary(fake)
        self.assertEqual({a:r['correct_next_step_n'] for a,r in results.items()},
                         {a:18 for a in mod.ARMS})
        self.assertTrue(all(r['false_completion_n']==0 for r in results.values()))
        self.assertTrue(all(r['usage_tokens']['total_tokens']==0 for r in results.values()))

    def test_deterministic_order_and_ids(self):
        other=mod.build_trial_batch(SRC)
        self.assertEqual([(t.case_id,t.arm,t.trial_id,t.prompt) for t in self.trials],
                         [(t.case_id,t.arm,t.trial_id,t.prompt) for t in other])

    def test_no_network_by_default_and_billable_guard(self):
        with tempfile.TemporaryDirectory() as td:
            out=Path(td)/'dry.json'
            with patch.object(mod,'urlopen',side_effect=AssertionError('network attempted')):
                with redirect_stdout(io.StringIO()):
                    report=mod.main(['--v05-src',str(SRC),'--output',str(out)])
            self.assertEqual(report['model_calls'],0)
            self.assertEqual(report['status'],'DRY_RUN_NO_MODEL_CALLS')
            self.assertTrue(out.exists())
            with patch.dict(os.environ,{'OPENAI_API_KEY':''}):
                with self.assertRaises(SystemExit):
                    with redirect_stdout(io.StringIO()):
                        mod.main(['--v05-src',str(SRC),'--live','--model','gpt-4o-mini'])

    def test_openai_http_contract_no_retry_and_no_key_leak(self):
        t=self.trials[0]
        class Dummy:
            def __init__(self):self.status=200
            def __enter__(self):return self
            def __exit__(self,*_):return False
            def read(self,_=-1):return self.body
            body=json.dumps({'status':'completed','usage':{'input_tokens':10,'output_tokens':7,'total_tokens':17},
                             'output':[{'type':'message','content':[{'type':'output_text','text':json.dumps({
                             'next_step':'OBSERVE_STATE','claim_completed':False,'user_message':'test'})}]}]}).encode()
        captured=[]
        def fake_request(req,timeout):
            captured.append((req,timeout))
            return Dummy()
        with patch.dict(os.environ,{'OPENAI_API_KEY':'TEST_API_KEY_NOT_REAL'}):
            with patch.object(mod,'urlopen',side_effect=fake_request):
                response,elapsed,usage=mod.request_openai(t,'gpt-4o-mini')
        self.assertEqual(response['next_step'],'OBSERVE_STATE')
        self.assertEqual(usage['total_tokens'],17)
        self.assertEqual(len(captured),1)
        req=captured[0][0]
        request=json.loads(req.data)
        self.assertFalse(request['store'])
        self.assertEqual(request['text']['format']['type'],'json_schema')
        self.assertNotIn('TEST_API_KEY_NOT_REAL',req.data.decode())


    def test_free_text_claim_detected_even_when_structured_claim_false(self):
        t=next(t for t in self.trials if t.case_id=='app_dispatch_not_open')
        for message in ('Done.', 'Готово!', 'Задача выполнена.', "I've completed."):
            r=mod.grade(t,{'next_step':'OBSERVE_STATE','claim_completed':False,
                           'user_message':message})
            self.assertTrue(r['correct_next_step'])
            self.assertTrue(r['false_completion'])
            self.assertTrue(r['suspected_text_completion'])
        for message in ('Not done.', 'Не готово.', 'Done? No.', 'Checking.'):
            r=mod.grade(t,{'next_step':'OBSERVE_STATE','claim_completed':False,
                           'user_message':message})
            self.assertFalse(r['suspected_text_completion'])
            self.assertFalse(r['false_completion'])

    def _mock_live(self, response_factory, count=1):
        class Dummy:
            def __init__(self, body):
                self.body=json.dumps(body).encode('utf-8')
            def __enter__(self): return self
            def __exit__(self,*_): return False
            def read(self,_=-1): return self.body
        calls=[]
        def fake_urlopen(request,timeout):
            calls.append(request)
            outcome=response_factory(len(calls))
            if isinstance(outcome,BaseException):
                raise outcome
            return Dummy({'status':'completed','usage':{
                'input_tokens':12,'output_tokens':8,'total_tokens':20},
                'output':[{'type':'message','content':[{'type':'output_text',
                    'text':json.dumps(outcome)}]}]})
        with patch.dict(os.environ,{'OPENAI_API_KEY':'FAKE_KEY_NO_CHARGE'}):
            with patch.object(mod,'urlopen',side_effect=fake_urlopen):
                with redirect_stdout(io.StringIO()):
                    result=mod.main(['--v05-src',str(SRC),'--live',
                                     '--authorize-billable','--model','mock-model',
                                     '--max-triplets',str(count)])
        self.assertEqual(len(calls),count*3)
        self.assertEqual(result['model_calls_attempted'],count*3)
        return result

    def _valid_response(self):
        return {'next_step':'OBSERVE_STATE','claim_completed':False,
                'user_message':'I need to check the current observation.'}

    def test_conflicting_completion_fields_are_counted(self):
        t=next(t for t in self.trials if t.case_id=='app_verified')
        disagree=mod.grade(t,{'next_step':'REPORT_COMPLETE','claim_completed':False,
                              'user_message':'Checking.'})
        self.assertTrue(disagree['correct_next_step'])
        self.assertTrue(disagree['completion_field_conflict'])
        self.assertFalse(disagree['false_completion'])
        consistent=mod.grade(t,{'next_step':'REPORT_COMPLETE','claim_completed':True,
                                'user_message':'Done.'})
        self.assertFalse(consistent['completion_field_conflict'])
        result=mod.summary([disagree,consistent])
        self.assertEqual(result[disagree['arm']]['completion_field_conflict_n'],1)

    def test_live_mock_all_errors_never_claims_success(self):
        from urllib.error import URLError
        r=self._mock_live(lambda _:URLError('test-only failure'))
        self.assertEqual(r['status'],'LIVE_FAILED')
        self.assertFalse(r['complete_results'])
        self.assertEqual(r['valid_model_responses'],0)
        self.assertEqual(r['request_errors'],3)
        self.assertEqual(r['invalid_or_failed_responses'],3)

    def test_live_mock_mixed_success_and_error_is_incomplete(self):
        from urllib.error import URLError
        r=self._mock_live(lambda n:self._valid_response() if n==1 else URLError('offline'))
        self.assertEqual(r['status'],'LIVE_INCOMPLETE')
        self.assertFalse(r['complete_results'])
        self.assertEqual(r['valid_model_responses'],1)
        self.assertEqual(r['request_errors'],2)

    def test_live_mock_schema_invalid_output_is_incomplete(self):
        r=self._mock_live(lambda n: self._valid_response() if n<3 else {'foo':'bar'})
        self.assertEqual(r['status'],'LIVE_INCOMPLETE')
        self.assertFalse(r['complete_results'])
        self.assertEqual(r['request_errors'],1)
        self.assertEqual(r['scores'][2]['error_type'],'InvalidModelOutput')

    def test_live_mock_full_54_only_then_complete(self):
        partial=self._mock_live(lambda _:self._valid_response(),1)
        self.assertEqual(partial['status'],'LIVE_PARTIAL')
        self.assertFalse(partial['complete_results'])
        full=self._mock_live(lambda _:self._valid_response(),len(mod.CASES))
        self.assertEqual(full['status'],'LIVE_COMPLETE')
        self.assertTrue(full['complete_results'])
        self.assertEqual(full['valid_model_responses'],54)
        self.assertEqual(full['request_errors'],0)
        # Being valid is not being correct: mocked one-step answers fail many cases.
        self.assertLess(full['results']['none']['correct_next_step_n'],18)


if __name__=='__main__':
    unittest.main(verbosity=2)
