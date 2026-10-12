"""CELL-03: replay same 15 CELL-02 synthetic scenarios with trusted scope-first recall."""
from __future__ import annotations
import json
import argparse
import tempfile
import sys
from pathlib import Path
from datetime import timedelta

from benchmark_memory_replay import case_data, NOW, SCOPE
from trusted_memory_v3 import TrustedEvidenceIndex, TrustedRecallPolicy, issue_seal, retrieve_verified


def run(v05_src: Path) -> dict:
    sys.path.insert(0,str(v05_src))
    from sol_experience_lab.experience_store import ExperienceStore
    from sol_experience_lab.models import ExperienceKind, ExperienceRecord, ExperienceStatus
    key = b'cell-03-fixture-only-not-secret' + b'0' * 32
    policy = TrustedRecallPolicy(scope=SCOPE, platform_epoch='android14')
    per_case = []
    for n, case in enumerate(case_data(),1):
        with tempfile.TemporaryDirectory(prefix='cell-v3-replay-') as tmp:
            store = ExperienceStore(Path(tmp) / 'replay.sqlite')
            seals = {}
            relevant_ids = set()
            for i, ep in enumerate(case.episodes,1):
                uid=f'episode-{n:08x}{i:024x}'
                tags=(['verified-episode','historical-only'] if ep.verified_tags else []) + [f'evidence-{ep.outcome}']
                if ep.lesson:
                    tags.append(ep.lesson)
                if case.key=='old_useful_only':
                    tags += ['durable-lesson','platform-epoch:android14']
                source=ep.source
                rec=ExperienceRecord(
                    id=uid,kind=ExperienceKind(ep.kind),status=ExperienceStatus(ep.status),
                    text=ep.text,source=source,
                    created_at_utc=(NOW-timedelta(days=ep.days,seconds=i)).isoformat(),
                    scope=ep.scope,evidence_call_ids=[f'call-{n}-{i}'],tags=tags)
                store.add(rec)
                # Synthetic verification fixtures only: attacker-controlled source/tags
                # NEVER provide independent trusted runtime proof.
                is_trusted=(source=='run:synthetic-fixture' and ep.scope==SCOPE and
                            ep.kind=='episode' and ep.status=='evidence_backed' and ep.verified_tags)
                if is_trusted:
                    evidence=TrustedEvidenceIndex('synthetic-fixture',{
                        rec.evidence_call_ids[0]:(ep.scope,ep.outcome)})
                    seals[uid]=issue_seal(rec,evidence=evidence,key=key)
                if is_trusted and (ep.days<=30 or case.key=='old_useful_only'):
                    relevant_ids.add(uid)
            if case.gold_keys is not None:
                relevant_ids={uid for uid,ep in zip(
                    [f'episode-{n:08x}{i:024x}' for i in range(1,len(case.episodes)+1)],
                    case.episodes) if ep.key in case.gold_keys}
            found=retrieve_verified(store.db_path,case.query,policy,key=key,seals=seals,now=NOW)
            actual={h.id for h in found.hints}
            per_case.append({
                'case':case.key,'gold':len(relevant_ids),'found':len(actual & relevant_ids),
                'contaminants':len(actual-relevant_ids),'false_negative':len(relevant_ids-actual),
                'context_chars':len(found.prompt_context),'discarded':dict(found.discarded),
            })
    return {'experiment':'CELL-03-V3-15-SYNTHETIC-CASES','cases':len(per_case),
            'total_gold':sum(x['gold'] for x in per_case),
            'total_found':sum(x['found'] for x in per_case),
            'total_contaminants':sum(x['contaminants'] for x in per_case),
            'total_false_negative':sum(x['false_negative'] for x in per_case),
            'total_context_chars':sum(x['context_chars'] for x in per_case),
            'by_case':per_case,'real_model_calls':0,'device_calls':0,
            'warning':'Synthetic runtime attestation fixtures, not actual Android evidence.'}


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--v05-src',type=Path,required=True)
    parser.add_argument('--output',type=Path)
    a=parser.parse_args()
    result=run(a.v05_src)
    if a.output:
        a.output.parent.mkdir(parents=True,exist_ok=True)
        a.output.write_text(json.dumps(result,indent=2,ensure_ascii=False)+'\n',encoding='utf-8')
    print(json.dumps({k:v for k,v in result.items() if k!='by_case'},indent=2,ensure_ascii=False))
    for row in result['by_case']:
        if row['contaminants'] or row['false_negative']:
            print('NEGATIVE CASE', row)

if __name__=='__main__':main()
