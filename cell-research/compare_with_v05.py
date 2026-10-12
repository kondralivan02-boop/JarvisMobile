"""Integration experiment against the real SolExperienceLab v0.5 SQLite store.

Usage: python compare_with_v05.py <path-to-unpacked-v0.5-src>
This script does not modify that source tree or touch any external services.
"""
from pathlib import Path
import sys
import tempfile
from datetime import datetime, timedelta, timezone

sys.path.insert(0, str(Path(__file__).resolve().parent))
from memory_firewall import RecallPolicy, retrieve_historical_hints


def main():
    if len(sys.argv) != 2:
        raise SystemExit('usage: python compare_with_v05.py /path/to/SolExperienceLab-v0.5/src')
    path = Path(sys.argv[1])
    if not (path / 'sol_experience_lab' / 'experience_store.py').is_file():
        raise SystemExit('SolExperienceLab v0.5 source not found at supplied path')
    sys.path.insert(0, str(path))
    from sol_experience_lab.experience_store import ExperienceStore
    from sol_experience_lab.models import ExperienceKind, ExperienceRecord, ExperienceStatus

    now = datetime(2026, 10, 12, tzinfo=timezone.utc)
    target = 'github_repo:owner/JarvisMobile'
    data = (
        ('episode-'+'1'*32, target, 2, 'evidence-succeeded', 'JarvisMobile observed app package'),
        ('episode-'+'2'*32, 'github_repo:other/JarvisMobile', 2, 'evidence-succeeded', 'JarvisMobile observed app package'),
        ('episode-'+'3'*32, target, 365, 'evidence-succeeded', 'JarvisMobile observed app package'),
        ('episode-'+'4'*32, target, 1, 'evidence-failed', 'JarvisMobile observed app package failed'),
    )
    with tempfile.TemporaryDirectory(prefix='cell-memory-recall-') as d:
        store = ExperienceStore(Path(d) / 'synthetic.sqlite')
        for id, scope, age, outcome, text in data:
            store.add(ExperienceRecord(
                id=id,kind=ExperienceKind.EPISODE,
                status=ExperienceStatus.EVIDENCE_BACKED,
                text=text,source='run:synthetic-current-run-was-verified',
                created_at_utc=(now-timedelta(days=age)).isoformat(),
                scope=scope, evidence_call_ids=['synthetic-c1'],
                tags=['verified-episode','historical-only',outcome,
                      'lesson-verify-app-launch' if outcome=='evidence-succeeded' else 'lesson-avoid-duplicate'],
            ))
        candidates = store.retrieve('JarvisMobile observed app package', limit=10)
        before = [r.id for r in candidates]
        after = retrieve_historical_hints(
            candidates, 'JarvisMobile observed app package',
            RecallPolicy(scope=target, max_age_days=30), now=now,
        )
        ids = [h.id for h in after.hints]
        assert len(before) == 4, before
        assert len(ids) == 2, ids
        assert data[1][0] in before and data[1][0] not in ids
        assert data[2][0] in before and data[2][0] not in ids
        assert set(ids) == {data[0][0], data[3][0]}
        assert 'evidence_call_ids' not in after.prompt_context
        assert 'observed app package' not in after.prompt_context
        assert 'lesson=observe_target_package_before_success' in after.prompt_context
        assert 'outcome=failed' in after.prompt_context
        print('SolExperienceLab v0.5 SQLite retrieval: 4/4 candidate episodes')
        print('Cell memory firewall: 2/4 accepted, wrong_scope=1, stale=1')
        print('Filtered hints: 1 historical success, 1 historical failure')
        print('Raw text absent from planner context: PASS')
        print('Integration experiment: PASS (synthetic fixtures, not a live LLM)')


if __name__ == '__main__':
    main()
