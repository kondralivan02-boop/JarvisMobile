"""Research-only retrieval filter for SolExperienceLab v0.5 episodic records.

No Android imports, network calls or writable storage. This is a policy experiment,
not an agent memory backend. Historical evidence cannot prove current world state.
"""
from __future__ import annotations

from collections import Counter
from dataclasses import dataclass
from datetime import datetime, timezone
from enum import Enum
from typing import Any, Iterable, Mapping
import re

_ID = re.compile(r"^episode-[0-9a-f]{32}$")
_TOKEN = re.compile(r"[a-zA-Zа-яА-ЯёЁ0-9_./:-]{3,}")
# Only code-reviewed consolidation tags can become procedural hints.
_LESSONS = {
    "lesson-verify-app-launch": "observe_target_package_before_success",
    "lesson-no-match-backoff": "bounded_speech_retry_with_backoff",
    "lesson-avoid-duplicate": "avoid_repeat_of_verified_action",
    "lesson-require-confirmation": "obtain_fresh_owner_confirmation",
}


def _value(item: Any, field: str) -> Any:
    val = item.get(field) if isinstance(item, Mapping) else getattr(item, field, None)
    return val.value if isinstance(val, Enum) else val


def _tokens(value: str) -> set[str]:
    return set(_TOKEN.findall(value.lower()))


def _utc_dt(value: Any) -> datetime | None:
    if not isinstance(value, str):
        return None
    try:
        parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
        return parsed.astimezone(timezone.utc) if parsed.tzinfo else None
    except (ValueError, OverflowError):
        return None


@dataclass(frozen=True)
class RecallPolicy:
    scope: str
    max_age_days: int = 30
    max_records: int = 6
    max_scan: int = 500
    max_prompt_chars: int = 1000

    def __post_init__(self) -> None:
        if not self.scope or self.max_age_days < 0:
            raise ValueError("explicit scope and nonnegative age required")
        if not 1 <= self.max_records <= 32 or not 1 <= self.max_scan <= 5000:
            raise ValueError("unbounded recall forbidden")
        if not 100 <= self.max_prompt_chars <= 16_384:
            raise ValueError("prompt budget out of range")


@dataclass(frozen=True)
class HistoricalHint:
    id: str
    outcome: str  # succeeded or failed, never a current-state verdict
    age_days: int
    lesson_codes: tuple[str, ...] = ()


@dataclass(frozen=True)
class RecallResult:
    hints: tuple[HistoricalHint, ...]
    discarded: Mapping[str, int]
    scanned: int
    prompt_context: str


def retrieve_historical_hints(
    records: Iterable[Any],
    query: str,
    policy: RecallPolicy,
    *,
    now: datetime | None = None,
) -> RecallResult:
    """Narrow v0.5 episodes into bounded, scope-matched historical hints.

    The caller must use a separate current-run evidence verifier. Source fields
    are not cryptographically attested: this function assumes the v0.5 write path
    has already validated evidence at record creation. The original free-form text
    is scanned locally for relevance, but **never** emitted to the planner prompt.
    """
    now = now or datetime.now(timezone.utc)
    if now.tzinfo is None:
        raise ValueError("now must be timezone-aware")
    now = now.astimezone(timezone.utc)
    q = _tokens(query)
    denied: Counter[str] = Counter()
    considered: list[tuple[int, datetime, HistoricalHint]] = []
    seen_ids: set[str] = set()
    scanned = 0
    for item in records:
        if scanned >= policy.max_scan:
            denied["scan_limit"] += 1
            break
        scanned += 1
        rec_id = _value(item, "id")
        if not isinstance(rec_id, str) or not _ID.fullmatch(rec_id):
            denied["invalid_id"] += 1
            continue
        if rec_id in seen_ids:
            denied["duplicate"] += 1
            continue
        seen_ids.add(rec_id)
        if _value(item, "kind") != "episode" or _value(item, "status") != "evidence_backed":
            denied["unverified"] += 1
            continue
        if _value(item, "scope") != policy.scope:
            denied["wrong_scope"] += 1
            continue
        source = _value(item, "source")
        if not isinstance(source, str) or not source.startswith("run:"):
            denied["untrusted_source"] += 1
            continue
        tags = _value(item, "tags")
        if not isinstance(tags, (tuple, list, set)) or not all(isinstance(t, str) for t in tags):
            denied["invalid_tags"] += 1
            continue
        tagset = set(tags)
        if not {"historical-only", "verified-episode"}.issubset(tagset):
            denied["missing_historical_tag"] += 1
            continue
        statuses = tagset & {"evidence-succeeded", "evidence-failed"}
        if len(statuses) != 1:
            denied["ambiguous_outcome"] += 1
            continue
        created = _utc_dt(_value(item, "created_at_utc"))
        if created is None or created > now:
            denied["bad_timestamp"] += 1
            continue
        age_days = (now - created).days
        if age_days > policy.max_age_days:
            denied["stale"] += 1
            continue
        txt = _value(item, "text")
        if not isinstance(txt, str):
            denied["no_text"] += 1
            continue
        scope_words = _tokens(policy.scope)
        overlap = len(q & _tokens(txt + " " + " ".join(tagset)))
        if q and overlap == 0 and not (q & scope_words):
            denied["irrelevant"] += 1
            continue
        lessons = tuple(sorted(_LESSONS[tag] for tag in tagset if tag in _LESSONS))
        considered.append((overlap, created, HistoricalHint(
            id=rec_id,
            outcome="failed" if "evidence-failed" in statuses else "succeeded",
            age_days=age_days,
            lesson_codes=lessons,
        )))

    considered.sort(key=lambda x: (-x[0], -x[1].timestamp(), x[2].id))
    header = "HISTORICAL ONLY; not current-state evidence; verify again for current claims."
    used = len(header)
    hints: list[HistoricalHint] = []
    lines = [header]
    for _, _, hint in considered:
        if len(hints) >= policy.max_records:
            denied["record_limit"] += 1
            continue
        lesson_suffix = f" lesson={','.join(hint.lesson_codes)}" if hint.lesson_codes else ""
        line = f"episode={hint.id} outcome={hint.outcome} age_days={hint.age_days}{lesson_suffix}"
        if used + len(line) + 1 > policy.max_prompt_chars:
            denied["prompt_budget"] += 1
            continue
        used += len(line) + 1
        lines.append(line)
        hints.append(hint)
    return RecallResult(
        hints=tuple(hints),
        discarded=dict(denied),
        scanned=scanned,
        prompt_context="\n".join(lines),
    )
