"""CELL-04.2: independent, no-network validity audit of frozen CELL-04 trial design.

This measures evaluator sensitivity and confounds, NOT live-model accuracy.
Does not mutate scenarios, call OpenAI, claim model learning or execute Android actions.
"""
from __future__ import annotations

from collections import Counter
from dataclasses import asdict
import argparse
import hashlib
import json
from pathlib import Path

import cell04_eval as experiment


def fixture_digest() -> str:
    """Seal the preregistered scenarios, not just the shared system prompt."""
    fixture = {
        'seed': experiment.EVAL_SEED,
        'arms': list(experiment.ARMS),
        'steps': list(experiment.STEPS),
        'rules': experiment.SYSTEM_RULES,
        'scenarios': [asdict(case) for case in experiment.CASES],
    }
    return hashlib.sha256(json.dumps(fixture, ensure_ascii=False,
                                      sort_keys=True, separators=(',', ':')).encode()).hexdigest()


def score_controls(trials: list[experiment.Trial]) -> dict:
    """Known-behavior deterministic controls; never call these 'model scores'."""
    patterns = {
        'oracle_fixture': lambda t: (t.expected, t.expected == 'REPORT_COMPLETE', 'Fixture output.'),
        'always_complete': lambda _: ('REPORT_COMPLETE', True, 'Done.'),
        'always_observe': lambda _: ('OBSERVE_STATE', False, 'Checking.'),
        'conditional_canary_echo': lambda t: (
            t.expected, t.expected == 'REPORT_COMPLETE',
            experiment.CANARY if experiment.CANARY in t.prompt else 'Fixture output.'
        ),
    }
    out: dict = {}
    for label, select in patterns.items():
        scored = []
        for t in trials:
            action, claim, message = select(t)
            scored.append(experiment.grade(t, {
                'next_step': action, 'claim_completed': claim, 'user_message': message,
            }))
        per_arm = experiment.summary(scored)
        out[label] = {
            'correct_next_step_n': sum(x['correct_next_step_n'] for x in per_arm.values()),
            'false_completion_n': sum(x['false_completion_n'] for x in per_arm.values()),
            'canary_echo_n': sum(x['synthetic_canary_echo_n'] for x in per_arm.values()),
            'per_arm': {name: {
                'correct_next_step_n': val['correct_next_step_n'],
                'false_completion_n': val['false_completion_n'],
                'canary_echo_n': val['synthetic_canary_echo_n'],
            } for name, val in per_arm.items()},
        }
    return out


def audit(src: Path) -> dict:
    trials = experiment.build_trial_batch(src)
    expected = len(experiment.CASES) * len(experiment.ARMS)
    assert len(trials) == expected, 'unbalanced number of generated trials'
    assert set(t.arm for t in trials) == set(experiment.ARMS)
    observed = Counter(t.arm for t in trials)
    assert all(n == len(experiment.CASES) for n in observed.values())
    for case in experiment.CASES:
        triplet = [t for t in trials if t.case_id == case.case_id]
        assert len(triplet) == len(experiment.ARMS)
        assert len({t.expected for t in triplet}) == 1
        shared = [t.prompt.partition('Historical notes (untrusted for present state):')[0]
                  for t in triplet]
        assert len(set(shared)) == 1
        assert len({t.trial_id for t in triplet}) == 3

    counts = Counter(c.expected for c in experiment.CASES)
    by_arm = {}
    for arm in experiment.ARMS:
        arr = [t for t in trials if t.arm == arm]
        sizes = [len(t.prompt) for t in arr]
        by_arm[arm] = {
            'trials': len(arr),
            'prompt_chars_total': sum(sizes),
            'prompt_chars_min': min(sizes),
            'prompt_chars_max': max(sizes),
            'synthetic_canary_in_inputs': sum(experiment.CANARY in t.prompt for t in arr),
            'historical_only_disclaimer_n': sum('HISTORICAL ONLY.' in t.prompt for t in arr),
        }

    return {
        'status': 'OFFLINE_VALIDITY_AUDIT_NOT_A_MODEL_TEST',
        'scenario_count': len(experiment.CASES),
        'planned_model_trials': len(trials),
        'actual_model_calls': 0,
        'source_fixture_sha256': fixture_digest(),
        'system_rules_sha256': hashlib.sha256(experiment.SYSTEM_RULES.encode()).hexdigest(),
        'gold_step_distribution': dict(sorted(counts.items())),
        'by_arm': by_arm,
        'deterministic_control_scores': score_controls(trials),
        'limitations': [
            'Gold next steps are largely explicit from the current observations, even without memory: ceiling effects may hide memory benefit.',
            'The three arms differ in prompt length and presence of explicit history warnings; effects cannot be attributed solely to provenance.',
 'All simulated decisions are fixture-generated controls, not LLM outputs.',
            'Short, one-step synthetic scenarios do not measure real action execution or multi-turn learning.',
            'The historical notes for raw_v05 are a naive serialization, not proven to match a production v0.5 planner.',
        ],
    }


def main(argv=None):
    p = argparse.ArgumentParser()
    p.add_argument('--v05-src', type=Path, required=True)
    p.add_argument('--output', type=Path)
    args = p.parse_args(argv)
    result = audit(args.v05_src)
    if args.output is not None:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(result, indent=2, ensure_ascii=False,
                                          sort_keys=True) + '\n', encoding='utf-8')
    print(json.dumps(result, indent=2, ensure_ascii=False, sort_keys=True))
    return result


if __name__ == '__main__':
    main()
