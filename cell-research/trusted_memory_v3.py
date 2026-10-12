"""CELL-03: trusted metadata, pre-filtered SQLite recall, bounded procedural memory.

Research-only. The secret and verified evidence index must come from trusted runtime,
never from the untrusted SQLite file, an LLM response, or Git. No Android integration.
"""
from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timezone
from collections import Counter
from contextlib import closing
import hashlib
import hmac
import json
import re
import sqlite3
from pathlib import Path
from typing import Any, Mapping

from memory_firewall import _LESSONS, _tokens, _utc_dt, HistoricalHint, RecallResult

_ID = re.compile(r'^episode-[0-9a-f]{32}$')
_VALID_OUTCOMES = {'evidence-succeeded': 'succeeded', 'evidence-failed': 'failed'}


@dataclass(frozen=True)
class TrustedEvidenceIndex:
    """Trusted runtime attests individual tool results, not model descriptions."""
    run_id: str
    receipts: Mapping[str, tuple[str, str]]  # call_id -> (scope, succeeded|failed)


@dataclass(frozen=True)
class TrustedRecallPolicy:
    scope: str
    platform_epoch: str
    max_age_days: int = 30
    max_procedural_age_days: int = 730
    max_scan: int = 500
    max_records: int = 6
    max_prompt_chars: int = 1000

    def __post_init__(self):
        if not self.scope or not self.platform_epoch or not self.platform_epoch.isascii():
            raise ValueError('scope and platform epoch are required')
        if not 0 <= self.max_age_days <= self.max_procedural_age_days <= 3650:
            raise ValueError('invalid retention horizons')
        if not 1 <= self.max_scan <= 5000 or not 1 <= self.max_records <= 32:
            raise ValueError('unbounded scan or recall')
        if not 50 <= self.max_prompt_chars <= 16384:
            raise ValueError('invalid prompt budget')


def _field(record: Any, key: str):
    val = getattr(record, key)
    return getattr(val, 'value', val)


def _canonical(record: Any) -> bytes:
    """Bind every mutable v0.5 field, including free text and call IDs, to seal."""
    names = ('id', 'kind', 'status', 'text', 'source', 'created_at_utc', 'scope')
    fields = {name: _field(record, name) for name in names}
    fields['evidence_call_ids'] = list(record.evidence_call_ids)
    fields['tags'] = list(record.tags)
    return b'cell:verified-experience:v3\0' + json.dumps(
        fields, ensure_ascii=False, sort_keys=True, separators=(',', ':')
    ).encode('utf-8')


def _outcome(record: Any) -> str | None:
    tags = list(record.tags)
    valid = [tag for tag in tags if tag in _VALID_OUTCOMES]
    return _VALID_OUTCOMES[valid[0]] if len(valid) == 1 else None


def issue_seal(record: Any, *, evidence: TrustedEvidenceIndex, key: bytes) -> str:
    """Only the trusted write path should call this, with real tool-result receipts.

    A caller able to invent evidence receipts or read the HMAC key can defeat this
    protection. This test isolates DB tampering from trusted runtime compromise.
    """
    if not isinstance(key, bytes) or len(key) < 32:
        raise ValueError('external key of >=32 bytes required')
    if _field(record, 'kind') != 'episode' or _field(record, 'status') != 'evidence_backed':
        raise ValueError('not a verified episode')
    if not _ID.fullmatch(record.id) or record.source != f'run:{evidence.run_id}':
        raise ValueError('invalid episode identity or untrusted run')
    if len(set(record.evidence_call_ids)) != len(record.evidence_call_ids) or not record.evidence_call_ids:
        raise ValueError('no unique current-run tool receipts')
    if not {'historical-only', 'verified-episode'}.issubset(set(record.tags)):
        raise ValueError('missing historical proof tags')
    outcome = _outcome(record)
    if outcome is None or any(evidence.receipts.get(call_id) != (record.scope, outcome)
                              for call_id in record.evidence_call_ids):
        raise ValueError('tool evidence missing or mismatched')
    return hmac.new(key, _canonical(record), hashlib.sha256).hexdigest()


def retrieve_verified(
    db_path: Path, query: str, policy: TrustedRecallPolicy, *,
    key: bytes, seals: Mapping[str, str], now: datetime | None = None,
) -> RecallResult:
    """Fetch by scope *before* ranking; don't promote historical evidence to fact.

    seals are supplied by trusted runtime; they can be persisted in SQLite because
    their HMAC cannot be forged without the external secret. This routine does not
    issue seals, call LLMs, execute tools or amend the source database.
    """
    if not isinstance(key, bytes) or len(key) < 32:
        raise ValueError('external key of >=32 bytes required')
    now = now or datetime.now(timezone.utc)
    if now.tzinfo is None:
        raise ValueError('now must be timezone-aware')
    now = now.astimezone(timezone.utc)
    q = _tokens(query) - _tokens(policy.scope)
    denied: Counter[str] = Counter()
    from sol_experience_lab.experience_store import ExperienceStore
    with closing(sqlite3.connect(str(db_path))) as con:
        con.row_factory = sqlite3.Row
        rows = con.execute(
            'SELECT * FROM experiences WHERE scope=? AND kind=? AND status=? '
            'ORDER BY created_at_utc DESC LIMIT ?',
            (policy.scope, 'episode', 'evidence_backed', policy.max_scan),
        ).fetchall()
    scored = []
    seen = set()
    for row in rows:
        try:
            record = ExperienceStore._row_to_record(row)
        except (ValueError, TypeError, KeyError, json.JSONDecodeError):
            denied['corrupt'] += 1
            continue
        if record.id in seen or not _ID.fullmatch(record.id):
            denied['invalid_id'] += 1
            continue
        seen.add(record.id)
        seal = seals.get(record.id)
        if not isinstance(seal, str) or not hmac.compare_digest(
            seal, hmac.new(key, _canonical(record), hashlib.sha256).hexdigest()
        ):
            denied['unsealed'] += 1
            continue
        if not record.source.startswith('run:') or not record.evidence_call_ids:
            denied['untrusted_source'] += 1
            continue
        tags = set(record.tags)
        if not {'historical-only', 'verified-episode'}.issubset(tags):
            denied['not_historical'] += 1
            continue
        outcome = _outcome(record)
        if outcome is None:
            denied['outcome'] += 1
            continue
        created = _utc_dt(record.created_at_utc)
        if created is None or created > now:
            denied['time'] += 1
            continue
        age = (now - created).days
        epoch_tags = {tag for tag in tags if tag.startswith('platform-epoch:')}
        if epoch_tags and epoch_tags != {f'platform-epoch:{policy.platform_epoch}'}:
            denied['epoch_mismatch'] += 1
            continue
        lessons = tuple(sorted(_LESSONS[tag] for tag in tags if tag in _LESSONS))
        durable = ('durable-lesson' in tags and f'platform-epoch:{policy.platform_epoch}' in tags
                   and bool(lessons))
        max_age = policy.max_procedural_age_days if durable else policy.max_age_days
        if age > max_age:
            denied['expired'] += 1
            continue
        text_tokens = _tokens(record.text) - _tokens(policy.scope)
        overlap = len(q & text_tokens)
        if not q or overlap == 0:
            denied['irrelevant'] += 1
            continue
        scored.append((overlap, created.timestamp(), HistoricalHint(
            id=record.id, outcome=outcome, age_days=age, lesson_codes=lessons,
        )))
    scored.sort(key=lambda item: (-item[0], -item[1], item[2].id))
    lines = ['HISTORICAL ONLY. Revalidate current state.']
    hints = []
    current_chars = len(lines[0])
    for _, _, hint in scored:
        if len(hints) >= policy.max_records:
            denied['record_limit'] += 1
            continue
        lesson = ','.join(hint.lesson_codes)
        # fixed-width suffix + checked enum tags, no raw record text or tool output
        line = f'e={hint.id[-8:]} {"failure" if hint.outcome == "failed" else "success"} age={hint.age_days}'
        if lesson:
            line += f' tip={lesson}'
        if current_chars + 1 + len(line) > policy.max_prompt_chars:
            denied['prompt_budget'] += 1
            continue
        lines.append(line)
        current_chars += 1 + len(line)
        hints.append(hint)
    return RecallResult(tuple(hints), dict(denied), len(rows), '\n'.join(lines))
